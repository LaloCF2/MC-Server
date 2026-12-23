import Foundation
import Network

/// Habla con un servidor que está en otro aparato (el protocolo RCON que trae Minecraft).
actor Rcon {
    private var c: NWConnection?
    private var next: Int32 = 1
    private let r: Remote
    init(_ r: Remote) { self.r = r }

    func connect() async throws {
        guard let port = NWEndpoint.Port(rawValue: UInt16(clamping: r.port)), !r.host.trimmed.isEmpty else { throw Fail("Escribe la dirección del servidor") }
        let conn = NWConnection(host: NWEndpoint.Host(r.host.trimmed), port: port, using: .tcp)
        c = conn
        try await withThrowingTaskGroup(of: Void.self) { g in
            g.addTask {
                try await withCheckedThrowingContinuation { (k: CheckedContinuation<Void, Error>) in
                    let once = Once()
                    conn.stateUpdateHandler = { s in
                        switch s {
                        case .ready: if once.first() { k.resume() }
                        case .failed(let e), .waiting(let e): if once.first() { k.resume(throwing: Fail("No se pudo conectar: \(e.localizedDescription)")) }
                        case .cancelled: if once.first() { k.resume(throwing: Fail("Sin respuesta. Revisa la IP y que estén en la misma red.")) }
                        default: break
                        }
                    }
                    conn.start(queue: .global())
                }
            }
            g.addTask { try await Task.sleep(nanoseconds: 6_000_000_000); conn.cancel(); try await Task.sleep(nanoseconds: 1_000_000_000) }
            try await g.next()
            g.cancelAll()
        }
        let id = try await send(3, r.password)
        var a = try await read()
        if a.type != 2 { a = try await read() }
        if a.id != id { close(); throw Fail("La contraseña de control no es correcta") }
    }
    func close() { c?.cancel(); c = nil }

    func run(_ cmd: String) async throws -> String {
        let id = try await send(2, cmd)
        // Minecraft corta las respuestas largas en pedazos de 4096. No se puede mandar otro paquete antes de leer
        // la respuesta: si dos llegan juntos, el servidor cierra la conexión.
        var out = ""
        while true {
            let p = try await read()
            guard p.id == id else { continue }
            out += p.body
            if p.body.utf16.count < 4096 { return out }
        }
    }

    private func send(_ type: Int32, _ body: String) async throws -> Int32 {
        guard let c = c else { throw Fail("Sin conexión") }
        let id = next; next = next == .max ? 1 : next + 1
        var d = Data()
        let b = Data(body.utf8)
        for v in [Int32(b.count + 10), id, type] { withUnsafeBytes(of: v.littleEndian) { d.append(contentsOf: $0) } }
        d.append(b); d.append(contentsOf: [0, 0])
        try await withCheckedThrowingContinuation { (k: CheckedContinuation<Void, Error>) in
            c.send(content: d, completion: .contentProcessed { e in if let e = e { k.resume(throwing: e) } else { k.resume() } })
        }
        return id
    }
    private func bytes(_ n: Int) async throws -> Data {
        guard let c = c else { throw Fail("Sin conexión") }
        return try await withCheckedThrowingContinuation { (k: CheckedContinuation<Data, Error>) in
            c.receive(minimumIncompleteLength: n, maximumLength: n) { d, _, _, e in
                if let d = d, d.count == n { k.resume(returning: d) } else { k.resume(throwing: e ?? Fail("El servidor cerró la conexión")) }
            }
        }
    }
    private func read() async throws -> (id: Int32, type: Int32, body: String) {
        func i32(_ d: Data) -> Int32 { let b = [UInt8](d); return Int32(bitPattern: UInt32(b[0]) | UInt32(b[1]) << 8 | UInt32(b[2]) << 16 | UInt32(b[3]) << 24) }
        let len = Int(i32(try await bytes(4)))
        guard len >= 10, len < 1 << 20 else { throw Fail("Respuesta rara del servidor") }
        let d = try await bytes(len)
        let s = d.startIndex
        return (i32(d[s..<s + 4]), i32(d[s + 4..<s + 8]), String(decoding: d[(s + 8)..<(d.endIndex - 2)], as: UTF8.self))
    }
}
final class Once: @unchecked Sendable {
    private var used = false; private let l = NSLock()
    func first() -> Bool { l.lock(); defer { l.unlock() }; if used { return false }; used = true; return true }
}
