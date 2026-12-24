import SwiftUI
import UIKit

/// Un aparato que puede controlar este servidor.
struct Pair: Codable, Identifiable, Hashable { var id = Data.random(6).b64; var name: String; var key: String; var full = true; var seen: Double = 0; var device = "" }
/// Un servidor de otro aparato que se controla desde aquí.
struct FarServer: Codable, Identifiable, Hashable { var id = Data.random(6).b64; var name: String; var key: String; var full = true; var broker = "" }

private func later(_ f: @escaping @MainActor () -> Void) { DispatchQueue.main.async { f() } }

/// El iPhone que se queda en casa con el servidor: escucha órdenes aunque el servidor esté apagado.
@MainActor final class FarHost: ObservableObject {
    static let shared = FarHost()
    private final class Peer {
        let id: String, full: Bool, seal: Seal
        var via: Mqtt?, last = Date.distantPast, sent = 0, sentAt = Date.distantPast, key = "", stateAt = Date.distantPast
        /// Respuestas ya dadas: una orden repetida (o copiada por alguien) no se hace dos veces.
        var done: [String: Box] = [:], order: [String] = [], top: [String: Int] = [:]
        init(_ p: Pair) { id = p.id; full = p.full; seal = Seal(Data(b64: p.key) ?? Data()) }
    }
    @Published private(set) var relays = 0
    @Published private(set) var active = Set<String>()
    private var pipes: [Mqtt] = [], peers: [Peer] = [], loop: Task<Void, Never>?, count = 0, watching = false
    private let session = Data.random(9).b64
    static var phone: String { UIDevice.current.name }

    var listening: Bool { let c = Prefs.shared.c; return c.share && !c.pairs.isEmpty && c.mode == .local && Unlock.shared.full }

    /// Aplica lo que diga la configuración: empieza, cambia de aparatos o termina.
    func sync() {
        let c = Prefs.shared.c
        guard listening else {
            pipes.forEach { $0.stop() }; pipes = []; peers = []; loop?.cancel(); loop = nil; relays = 0; active = []; Keep.shared.off(); return
        }
        let changed = peers.map { $0.id + "\($0.full)" } != c.pairs.map { $0.id + "\($0.full)" }
        if changed { let old = peers; peers = c.pairs.map { p in old.first { $0.id == p.id && $0.full == p.full } ?? Peer(p) } }
        let topics = peers.map { $0.seal.topic + "/h" }, urls = Mqtt.all(c.broker)
        if pipes.map(\.url) != urls {
            pipes.forEach { $0.stop() }
            pipes = urls.map { Mqtt($0, topics) { m, t, d in later { FarHost.shared.receive(m, t, d) } } }
            pipes.forEach { $0.start() }
        } else if changed { pipes.forEach { $0.renew(topics) } }
        if loop == nil { loop = Task { while !Task.isCancelled { try? await Task.sleep(nanoseconds: 1_000_000_000); tick() } } }
        if !watching { watching = true; NetWatch.shared.back.append { later { FarHost.shared.pipes.forEach { $0.hurry() } } } }
        Keep.shared.on()
    }

    func pair(_ name: String, full: Bool) -> FarCode {
        let k = Data.random(32)
        Prefs.shared.c.pairs.append(Pair(name: name, key: k.b64, full: full)); Prefs.shared.c.share = true; sync()
        let c = FarCode(secret: k, name: Self.phone, full: full, broker: Prefs.shared.c.broker)
        // Solo para la prueba automática
        if let f = ProcessInfo.processInfo.environment["CUBE_CODIGO"] { try? c.text.write(toFile: f, atomically: true, encoding: .utf8) }
        return c
    }
    func code(_ p: Pair) -> FarCode { FarCode(secret: Data(b64: p.key) ?? Data(), name: Self.phone, full: p.full, broker: Prefs.shared.c.broker) }

    private func send(_ p: Peer, _ o: Box, _ via: Mqtt? = nil) {
        guard let m = via ?? p.via else { return }
        count += 1; var x = o; x["s"] = session; x["n"] = count
        m.publish(p.seal.topic + "/c", p.seal.close(host: false, x))
    }

    private func receive(_ m: Mqtt, _ topic: String, _ d: Data) {
        guard let p = peers.first(where: { $0.seal.topic + "/h" == topic }), let o = p.seal.open(host: true, d) else { return }
        let c = o["c"] as? String ?? "", op = o["op"] as? String ?? "", srv = Server.shared
        if op == "hola" {
            p.via = m; p.last = Date(); p.key = ""
            let top = srv.lines.last?.id ?? 0, l = o["l"] as? Int ?? 0
            p.sent = l > 0 && l <= top ? l : max(0, top - 250)
            send(p, ["op": "hola", "q": o["q"] as? String ?? "", "name": Self.phone, "full": p.full, "app": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "", "plat": "iPhone",
                     "plg": Plugins.shared.jars.filter(\.on).map { $0.url.deletingPathExtension().lastPathComponent.lowercased() }], m)
            if let i = Prefs.shared.c.pairs.firstIndex(where: { $0.id == p.id }) { Prefs.shared.c.pairs[i].seen = Date().timeIntervalSince1970; Prefs.shared.c.pairs[i].device = String((o["name"] as? String ?? "").prefix(40)) }
            return
        }
        guard o["s"] as? String == session else { send(p, ["op": "nuevo", "c": c], m); return }
        let n = o["n"] as? Int ?? 0, key = "\(c):\(n)"
        if let r = p.done[key] { if !r.isEmpty { send(p, r, m) }; return }
        guard n >= (p.top[c] ?? 0) - 200 else { return }
        p.top[c] = max(n, p.top[c] ?? 0); p.done[key] = [:]; p.order.append(key)
        if p.order.count > 400 { p.done[p.order.removeFirst()] = nil }
        p.via = m; p.last = Date()
        // Si se perdió un pedazo de la consola en el camino, se manda otra vez
        if let l = o["l"] as? Int, l > 0, l < p.sent, Date().timeIntervalSince(p.sentAt) > 4 { p.sent = l }
        if op == "vivo" { return }
        Task {
            var r: Box = ["op": "ok", "r": n, "c": c]
            do {
                if op == "listas" { r["data"] = Self.lists() } else {
                    guard p.full else { throw Fail("Este aparato solo tiene permiso de ver") }
                    r["out"] = try await obey(p, op, o)
                }
                r["ok"] = true
            } catch { r["ok"] = false; r["err"] = error.localizedDescription }
            p.done[key] = r; send(p, r); p.key = ""
        }
    }

    private static func lists() -> Box {
        func read(_ f: String, _ k: String) -> [[String]] {
            guard let d = try? Data(contentsOf: Paths.server.appendingPathComponent(f)), let a = try? JSONSerialization.jsonObject(with: d) as? [Box] else { return [] }
            return a.prefix(200).map { ["\($0["name"] ?? "")", "\($0[k] ?? "")"] }
        }
        return ["ops": read("ops.json", "level"), "white": read("whitelist.json", "uuid"), "ban": read("banned-players.json", "reason"), "known": Prefs.shared.c.knownPlayers,
                "wl": Properties()["white-list"] == "true", "visits": Visits.shared.all.suffix(150).map { [$0.name, Int($0.start * 1000), Int($0.out * 1000)] as [Any] }]
    }

    private func obey(_ p: Peer, _ op: String, _ o: Box) async throws -> [String] {
        let s = Server.shared, who = Prefs.shared.c.pairs.first { $0.id == p.id }?.name ?? "Otro aparato"
        switch op {
        case "enc":
            if s.active { return ["Ya estaba encendido"] }
            if let e = s.problem() { throw Fail(e) }
            s.start(); s.system("\(who) encendió el servidor a distancia")
        case "apa": s.system("\(who) apagó el servidor a distancia"); s.stop()
        case "rei": s.system("\(who) reinició el servidor a distancia"); s.restart()
        case "cmd":
            guard s.online else { throw Fail("El servidor no está en línea") }
            let ms = min(max(o["ms"] as? Double ?? 2500, 200), 30_000), quiet = min(max(o["q"] as? Double ?? 450, 60), 3000)
            return await s.listen((o["cmd"] as? String ?? "").components(separatedBy: "\n").filter { !$0.trimmed.isEmpty }.prefix(60).map { $0 }, ms / 1000, quiet / 1000, echo: o["e"] as? Bool ?? true)
        case "copia":
            guard !Worlds.shared.folders.isEmpty else { throw Fail("Todavía no hay mundo que respaldar") }
            await Worlds.shared.backup(); return ["Respaldo creado"]
        default: throw Fail("El otro CubeHost es más viejo: actualízalo")
        }
        return []
    }

    private func tick() {
        let r = pipes.filter(\.online).count; if r != relays { relays = r }
        let now = Date(), live = peers.filter { $0.via != nil && now.timeIntervalSince($0.last) < 45 }
        let ids = Set(live.map(\.id)); if ids != active { active = ids }
        guard !live.isEmpty else { return }
        let st = state(), key = ["st", "stage", "tps", "pl", "bd"].map { "\(st[$0] ?? "")" }.joined(separator: "|")
        for p in live {
            var ls: [[Any]] = [], size = 0, top = p.sent
            for l in Server.shared.lines.drop(while: { $0.id <= p.sent }) {
                let t = String(l.text.prefix(1500)); size += t.count + 20
                if size > 24_000 || ls.count >= 150 { break }
                ls.append([l.id, l.num, "\(l.level)", t]); top = l.id
            }
            if !ls.isEmpty { send(p, ["op": "log", "ls": ls]); p.sent = top; p.sentAt = now }
            if key != p.key || now.timeIntervalSince(p.stateAt) > 4 { send(p, st); p.key = key; p.stateAt = now }
        }
    }
    private func state() -> Box {
        let s = Server.shared, d = UIDevice.current, now = Date()
        d.isBatteryMonitoringEnabled = true
        return ["op": "est", "st": s.state.rawValue, "stage": s.stage, "tps": s.tps.map { $0 as Any } ?? NSNull(), "ram": Int(s.ramMB), "cpu": Int(s.cpu), "heap": Prefs.shared.heap, "tot": Phone.ramMB,
                "up": s.active ? Int(now.timeIntervalSince(s.started ?? now)) : 0, "max": s.maxPlayers, "pl": s.players.map { [$0.name, Int(now.timeIntervalSince($0.since))] as [Any] }, "bd": s.bedrock, "ver": Mc.version,
                "bat": d.batteryLevel < 0 ? -1 : Int(d.batteryLevel * 100), "chg": d.batteryState == .charging || d.batteryState == .full, "tmp": Phone.temp.0, "addr": Join.shared.places.first?.host ?? "", "port": Join.shared.places.first?.port ?? Prefs.shared.c.bedrockPort]
    }
}

/// El aparato que se lleva uno: maneja el servidor que se quedó en otro.
@MainActor final class FarLink: ObservableObject {
    static let shared = FarLink()
    enum Status { case off, looking, on, lost
        var name: String { switch self { case .off: return "Desconectado"; case .looking: return "Buscándolo…"; case .on: return "Conectado"; case .lost: return "No contesta" } }
        var color: Color { switch self { case .off: return .gray; case .looking: return .orange; case .on: return .green; case .lost: return .red } }
    }
    struct Info { var name = ""; var full = true; var heap = 0; var total = 0; var battery = -1; var charging = false; var temp = ""; var address = ""; var port = 19132; var plugins: [String] = [] }
    struct Lists { var ops: [[String]] = []; var white: [[String]] = []; var ban: [[String]] = []; var visits: [Visit] = []; var whitelist = false }
    @Published private(set) var status: Status = .off
    @Published private(set) var info = Info()
    @Published private(set) var lists = Lists()
    /// Código que llegó por QR, cámara o enlace: se pregunta antes de usarlo.
    @Published var inbox: FarCode?

    private var seal: Seal?, pipes: [Mqtt] = [], via: Mqtt?, loop: Task<Void, Never>?, watching = false
    private let me = Data.random(9).b64
    private var session = "", oldSession = "", hello = "", last = Date.distantPast, lastId = 0, lastState = 0, num = 0
    private var waits: [Int: CheckedContinuation<Box?, Never>] = [:]
    var current: FarServer? { let c = Prefs.shared.c; return c.fars.first { $0.id == c.far } }

    @discardableResult func offer(_ s: String) -> Bool { guard let f = FarCode.parse(s) else { return false }; inbox = f; return true }

    func add(_ f: FarCode) {
        if Server.shared.active, !Server.shared.far { Hud.shared.bad("Apaga primero el servidor de este iPhone"); return }
        let k = f.secret.b64
        if Prefs.shared.c.pairs.contains(where: { $0.key == k }) { Hud.shared.bad("Ese código es de este mismo iPhone: ábrelo en el otro"); return }
        if !Prefs.shared.c.fars.contains(where: { $0.key == k }) { Prefs.shared.c.fars.append(FarServer(name: f.name, key: k, full: f.full, broker: f.broker)) }
        use(Prefs.shared.c.fars.first { $0.key == k }!.id)
    }
    func forget(_ id: String) { if Prefs.shared.c.far == id { use("") }; Prefs.shared.c.fars.removeAll { $0.id == id } }

    /// Cambia entre el servidor de este iPhone ("") y el de otro aparato.
    func use(_ id: String) {
        if !id.isEmpty, Server.shared.active, !Server.shared.far { Hud.shared.bad("Apaga primero el servidor de este iPhone"); return }
        stop()
        Prefs.shared.c.far = id
        if id.isEmpty { Prefs.shared.c.mode = Unlock.shared.full ? .local : .remote } else { Prefs.shared.c.mode = .remote; Prefs.shared.c.ready = true; Router.shared.tab = 0 }
        lists = Lists(); oldSession = ""; Server.shared.blank(); FarHost.shared.sync()
        if !id.isEmpty { start() }
    }

    func start() {
        guard loop == nil, let f = current, let k = Data(b64: f.key) else { return }
        let x = Seal(k); seal = x; session = ""; last = .distantPast; lastId = 0; via = nil
        info = Info(name: f.name, full: f.full); status = .looking
        pipes = Mqtt.all(f.broker).map { Mqtt($0, [x.topic + "/c"]) { m, _, d in later { FarLink.shared.receive(m, d) } } }
        pipes.forEach { $0.start() }
        loop = Task { var t = 0; while !Task.isCancelled { tick(t); t += 1; try? await Task.sleep(nanoseconds: 1_000_000_000) } }
        if !watching { watching = true; NetWatch.shared.back.append { later { FarLink.shared.wake() } } }
    }
    private func stop() {
        pipes.forEach { $0.stop() }; pipes = []; loop?.cancel(); loop = nil; status = .off
        let w = waits; waits = [:]; w.values.forEach { $0.resume(returning: nil) }
    }
    /// La app volvió al frente o cambió la red.
    func wake() { guard Server.shared.far else { return }; start(); pipes.forEach { $0.hurry() }; if Date().timeIntervalSince(last) > 8 { session = "" } }

    private var since = 0
    private func tick(_ t: Int) {
        if !session.isEmpty, Date().timeIntervalSince(last) > 20 { session = ""; status = .lost }
        if session.isEmpty {
            since += 1
            if t % 4 == 0, let x = seal, pipes.contains(where: \.online) {
                hello = Data.random(9).b64
                let d = x.close(host: true, ["op": "hola", "c": me, "q": hello, "name": UIDevice.current.name, "l": lastId])
                pipes.forEach { $0.publish(x.topic + "/h", d) }
            }
            if since == 25, status == .looking { status = .lost }
        } else { since = 0; if t % 10 == 0 { num += 1; post(num, "vivo", [:]) } }
    }
    private func post(_ n: Int, _ op: String, _ a: Box) {
        guard let x = seal, !session.isEmpty else { return }
        var o = a; o["op"] = op; o["c"] = me; o["s"] = session; o["n"] = n; o["l"] = lastId
        via?.publish(x.topic + "/h", x.close(host: true, o))
    }

    private func receive(_ m: Mqtt, _ d: Data) {
        guard let o = seal?.open(host: false, d), let op = o["op"] as? String else { return }
        if op == "hola" {
            guard o["q"] as? String == hello, session.isEmpty, let s = o["s"] as? String else { return }
            if s != oldSession { oldSession = s; lastId = 0; Server.shared.blank() }
            lastState = 0; via = m; last = Date(); session = s
            info.name = String((o["name"] as? String ?? info.name).prefix(60)); info.full = o["full"] as? Bool ?? true; info.plugins = o["plg"] as? [String] ?? []
            if let i = Prefs.shared.c.fars.firstIndex(where: { $0.id == Prefs.shared.c.far }) { Prefs.shared.c.fars[i].name = info.name; Prefs.shared.c.fars[i].full = info.full }
            if status != .on { status = .on; Haptic.ok() }
            return
        }
        if op == "nuevo" { if o["c"] as? String == me { session = "" }; return }
        guard !session.isEmpty, o["s"] as? String == session else { return }
        last = Date()
        switch op {
        case "est":
            let n = o["n"] as? Int ?? 0; guard n > lastState else { return }; lastState = n
            info.heap = o["heap"] as? Int ?? 0; info.total = o["tot"] as? Int ?? 0; info.battery = o["bat"] as? Int ?? -1; info.charging = o["chg"] as? Bool ?? false
            info.temp = o["tmp"] as? String ?? ""; info.address = o["addr"] as? String ?? ""; info.port = o["port"] as? Int ?? 19132
            Server.shared.mirror(o)
        case "log":
            let ls = (o["ls"] as? [[Any]] ?? []).filter { $0.count > 3 && ($0[0] as? Int ?? 0) > lastId }
            guard let top = ls.last?[0] as? Int else { return }
            lastId = top; Server.shared.mirror(ls)
        case "ok": if (o["c"] as? String ?? me) == me, let r = o["r"] as? Int, let w = waits.removeValue(forKey: r) { w.resume(returning: o) }
        default: break
        }
    }

    /// Manda una orden y espera la respuesta. Si se pierde en el camino la repite; el otro lado nunca la hace dos veces.
    func ask(_ op: String, _ a: Box = [:], timeout: Double = 14) async -> Box? {
        num += 1; let n = num
        return await withCheckedContinuation { k in
            waits[n] = k
            Task {
                let end = Date().addingTimeInterval(timeout)
                while waits[n] != nil, Date() < end { post(n, op, a); for _ in 0..<35 where waits[n] != nil { try? await Task.sleep(nanoseconds: 100_000_000) } }
                waits.removeValue(forKey: n)?.resume(returning: nil)
            }
        }
    }
    /// Orden con aviso en pantalla.
    func order(_ op: String, _ done: String, _ icon: String = "checkmark.circle.fill") {
        guard status == .on else { Hud.shared.bad("\(info.name) no contesta. Revisa que tenga internet y CubeHost abierto."); return }
        Haptic.tap()
        Task {
            guard let r = await ask(op, timeout: op == "copia" ? 180 : 14) else { Hud.shared.bad("No contestó. Intenta otra vez."); return }
            if r["ok"] as? Bool == true { Hud.shared.show((r["out"] as? [String])?.first ?? done, icon) } else { Hud.shared.bad(r["err"] as? String ?? "No se pudo") }
        }
    }
    func command(_ c: [String], _ sec: Double, _ quiet: Double, echo: Bool) async -> [String] {
        guard let r = await ask("cmd", ["cmd": c.joined(separator: "\n"), "ms": sec * 1000, "q": quiet * 1000, "e": echo], timeout: sec + 8) else { Hud.shared.bad("El otro aparato no contestó"); return [] }
        if r["ok"] as? Bool != true { Hud.shared.bad(r["err"] as? String ?? "No se pudo"); return [] }
        return r["out"] as? [String] ?? []
    }
    func loadLists() async {
        guard let d = await ask("listas")?["data"] as? Box else { return }
        lists = Lists(ops: d["ops"] as? [[String]] ?? [], white: d["white"] as? [[String]] ?? [], ban: d["ban"] as? [[String]] ?? [],
                      visits: (d["visits"] as? [[Any]] ?? []).compactMap { v in v.count > 2 ? Visit(name: v[0] as? String ?? "", start: (v[1] as? Double ?? 0) / 1000, out: (v[2] as? Double ?? 0) / 1000) : nil }, whitelist: d["wl"] as? Bool ?? false)
        for n in d["known"] as? [String] ?? [] where !Prefs.shared.c.knownPlayers.contains(n) { Prefs.shared.c.knownPlayers.append(n) }
    }
}
