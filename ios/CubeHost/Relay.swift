import CryptoKit
import Foundation
import Network

/*
 Control a distancia. Los dos aparatos se conectan hacia afuera a un relevo público (MQTT), por eso funciona desde
 cualquier red y sin abrir puertos. Todo viaja cifrado de punta a punta: la clave solo está en el QR o el enlace.
 El mismo idioma lo hablan app/…/remote/Relay.kt y .github/test/control.py: si cambia uno, cambian los tres.
*/

typealias Box = [String: Any]

extension Data {
    static func random(_ n: Int) -> Data { Data((0..<n).map { _ in UInt8.random(in: 0...255) }) }
    var b64: String { base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "") }
    init?(b64 s: String) {
        var t = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while t.count % 4 != 0 { t += "=" }
        self.init(base64Encoded: t)
    }
}

/// Cifra y descifra (AES-256-GCM). Cada dirección usa su propia clave.
struct Seal {
    let topic: String
    private let toHost: SymmetricKey, toClient: SymmetricKey
    init(_ secret: Data) {
        func mac(_ t: String) -> Data { Data(HMAC<SHA256>.authenticationCode(for: Data(t.utf8), using: SymmetricKey(data: secret))) }
        topic = "cubehost/1/" + mac("tema").prefix(16).map { String(format: "%02x", $0) }.joined()
        toHost = SymmetricKey(data: mac("a-anfitrion")); toClient = SymmetricKey(data: mac("a-control"))
    }
    func close(host: Bool, _ o: Box) -> Data {
        guard let d = try? JSONSerialization.data(withJSONObject: o), let b = try? AES.GCM.seal(d, using: host ? toHost : toClient) else { return Data() }
        return b.combined ?? Data()
    }
    /// nil si no viene de un aparato emparejado o si alguien lo cambió en el camino.
    func open(host: Bool, _ d: Data) -> Box? {
        guard let b = try? AES.GCM.SealedBox(combined: d), let p = try? AES.GCM.open(b, using: host ? toHost : toClient) else { return nil }
        return (try? JSONSerialization.jsonObject(with: p)) as? Box
    }
}

/// Lo que va en el QR o en el enlace.
struct FarCode: Equatable, Identifiable {
    var secret: Data; var name: String; var full: Bool; var broker = ""
    var id: String { secret.b64 }
    var text: String {
        func q(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "" }
        return "cubehost://control?v=1&k=\(secret.b64)&n=\(q(name))&r=\(full ? "full" : "view")" + (broker.isEmpty ? "" : "&b=\(q(broker))")
    }
    static func parse(_ s: String) -> FarCode? {
        guard let m = s.match("cubehost://control\\?\\S+"), let u = URLComponents(string: m[0]) else { return nil }
        func v(_ n: String) -> String { u.queryItems?.first { $0.name == n }?.value ?? "" }
        guard let k = Data(b64: v("k")), k.count == 32 else { return nil }
        let n = String(v("n").prefix(60))
        return FarCode(secret: k, name: n.isEmpty ? "Servidor" : n, full: v("r") != "view", broker: v("b"))
    }
}

/// Conexión con un relevo. Se vuelve a conectar sola. Todo pasa en su propia cola.
final class Mqtt: @unchecked Sendable {
    /// Los dos lados usan todos a la vez: si uno falla, sigue el otro.
    static let open = ["mqtts://broker.emqx.io:8883", "mqtts://broker.hivemq.com:8883"]
    static func all(_ own: String) -> [String] { own.isEmpty ? open : [own] }

    let url: String
    private let q = DispatchQueue(label: "cubehost.relevo", qos: .userInitiated)
    private var topics: [String], c: NWConnection?, buf = Data(), run = false, wait = 2.0, born = Date(), heard = Date(), pinged = false, step = 0, turn = 0
    private var timer: DispatchSourceTimer?
    private let lock = NSLock()
    private var up = false
    var online: Bool { lock.lock(); defer { lock.unlock() }; return up }
    private func mark(_ v: Bool) { lock.lock(); up = v; lock.unlock() }
    private let onMessage: (Mqtt, String, Data) -> Void

    init(_ url: String, _ topics: [String], _ f: @escaping (Mqtt, String, Data) -> Void) { self.url = url; self.topics = topics; onMessage = f }

    func start() {
        q.async {
            guard !self.run else { return }
            self.run = true; self.connect()
            let t = DispatchSource.makeTimerSource(queue: self.q)
            t.schedule(deadline: .now() + 5, repeating: 5); t.setEventHandler { [weak self] in self?.tick() }; t.resume(); self.timer = t
        }
    }
    func stop() { q.async { self.run = false; self.timer?.cancel(); self.timer = nil; self.drop(retry: false) } }
    /// Cambió la lista de aparatos.
    func renew(_ t: [String]) { q.async { self.topics = t; self.wait = 0.2; self.drop() } }
    /// Volvió el internet o se abrió la app: no esperar a que toque reintentar.
    func hurry() { q.async { guard self.run, !self.online, Date().timeIntervalSince(self.born) > 3 else { return }; self.wait = 2; self.connect() } }
    func publish(_ topic: String, _ d: Data) { q.async { if self.online { self.packet(0x30, Self.text(topic) + d) } } }

    private func tick() {
        let quiet = Date().timeIntervalSince(heard)
        if online { if quiet > 60 { drop() } else if quiet > 40, !pinged { pinged = true; packet(0xC0, Data()) } }
        else if c != nil, Date().timeIntervalSince(born) > 20 { drop() }
    }
    private func drop(retry: Bool = true) {
        mark(false); c?.stateUpdateHandler = nil; c?.cancel(); c = nil; buf = Data()
        guard retry, run else { return }
        let w = wait, n = turn; wait = min(max(wait, 1) * 2, 60)
        q.asyncAfter(deadline: .now() + w) { if self.run, self.c == nil, self.turn == n { self.connect() } }
    }
    private func connect() {
        c?.stateUpdateHandler = nil; c?.cancel(); buf = Data(); step = 0; born = Date(); heard = Date(); pinged = false; turn += 1
        guard let u = URLComponents(string: url.contains("://") ? url : "mqtts://" + url), let h = u.host else { return }
        let tls = u.scheme != "mqtt", port = NWEndpoint.Port(rawValue: UInt16(clamping: u.port ?? (tls ? 8883 : 1883)))!
        let tcp = NWProtocolTCP.Options(); tcp.connectionTimeout = 12; tcp.noDelay = true
        let n = NWConnection(host: NWEndpoint.Host(h), port: port, using: NWParameters(tls: tls ? NWProtocolTLS.Options() : nil, tcp: tcp))
        c = n
        n.stateUpdateHandler = { [weak self, weak n] s in
            guard let self, let n, self.c === n else { return }
            switch s {
            case .ready:
                var flags: UInt8 = 2, body = Self.text("cube" + Data.random(9).b64)
                if let x = u.user { flags |= 0x80; body += Self.text(x) }
                if let x = u.password { flags |= 0x40; body += Self.text(x) }
                self.packet(0x10, Self.text("MQTT") + Data([4, flags, 0, 60]) + body); self.read(n)
            case .failed, .cancelled: self.drop()
            default: break
            }
        }
        n.start(queue: q)
    }
    private func read(_ n: NWConnection) {
        n.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] d, _, end, e in
            guard let self, self.c === n else { return }
            if let d { self.buf += d; self.heard = Date(); self.pinged = false; self.parse() }
            if end || e != nil { self.drop() } else if self.c === n { self.read(n) }
        }
    }
    private func parse() {
        while buf.count >= 2 {
            let b = [UInt8](buf.prefix(5)); var n = 0, i = 1, done = false
            while i < b.count { n |= Int(b[i] & 127) << (7 * (i - 1)); i += 1; if b[i - 1] < 128 { done = true; break } }
            if !done { if b.count == 5 { drop() }; return }
            if n > 2_000_000 { drop(); return }
            guard buf.count >= i + n else { return }
            let body = Data(buf.dropFirst(i).prefix(n)); buf = Data(buf.dropFirst(i + n)); handle(b[0], body)
        }
    }
    private func handle(_ t: UInt8, _ d: Data) {
        switch t >> 4 {
        case 2:
            guard d.count > 1, d[1] == 0 else { drop(); return }
            if topics.isEmpty { mark(true) } else { packet(0x82, topics.reduce(Data([0, 1])) { $0 + Self.text($1) + Data([0]) }) }
            wait = 2
        case 9: mark(true)
        case 3:
            guard d.count > 2 else { return }
            let n = Int(d[0]) << 8 | Int(d[1]), skip = 2 + n + (t & 6 != 0 ? 2 : 0)
            guard d.count >= skip else { return }
            onMessage(self, String(decoding: d[2..<(2 + n)], as: UTF8.self), Data(d.dropFirst(skip)))
        default: break
        }
    }
    private static func text(_ s: String) -> Data { let b = Data(s.utf8); return Data([UInt8(b.count >> 8), UInt8(b.count & 255)]) + b }
    private func packet(_ t: UInt8, _ d: Data) {
        var n = d.count, h = Data([t])
        repeat { let b = UInt8(n % 128); n /= 128; h.append(n > 0 ? b | 128 : b) } while n > 0
        c?.send(content: h + d, completion: .contentProcessed { [weak self] e in if e != nil { self?.q.async { self?.drop() } } })
    }
}

/// Avisa cuando vuelve el internet o cambia de Wi-Fi a datos.
final class NetWatch: @unchecked Sendable {
    static let shared = NetWatch()
    private let m = NWPathMonitor()
    var back: [() -> Void] = []
    init() { m.pathUpdateHandler = { p in if p.status == .satisfied { DispatchQueue.main.async { NetWatch.shared.back.forEach { $0() } } } }; m.start(queue: .global()) }
}
