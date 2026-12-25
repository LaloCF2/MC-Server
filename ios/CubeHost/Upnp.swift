import Foundation

/// Le pide al módem que deje pasar a los jugadores (UPnP), sin entrar a su configuración.
/// Todo es bloqueante: se llama desde una tarea aparte.
enum Upnp {
    struct Door: Equatable { var ip: String; var lan: String; var bedrock: Int; var java: Int }
    private struct Service { let url: URL; let type: String }
    private static let name = "CubeHost"

    static func open(_ lan: String, bedrock: Int, java: Int) throws -> Door {
        let s = try find(lan)
        let ip = (try? call(s, "GetExternalIPAddress", []))?.match("<NewExternalIPAddress>\\s*([^<\\s]+)")?[1] ?? ""
        for (p, proto) in [(bedrock, "TCP"), (bedrock, "UDP"), (java, "TCP")] { try map(s, p, proto, lan) }
        return Door(ip: ip, lan: lan, bedrock: bedrock, java: java)
    }
    static func close(_ d: Door) {
        guard let s = try? find(d.lan) else { return }
        for (p, proto) in [(d.bedrock, "TCP"), (d.bedrock, "UDP"), (d.java, "TCP")] { _ = try? call(s, "DeletePortMapping", target(p, proto)) }
    }
    /// Direcciones que no son de internet: el módem está detrás de otro (CG-NAT o doble módem).
    static func hidden(_ ip: String) -> Bool {
        let p = ip.split(separator: ".").compactMap { Int($0) }
        guard p.count == 4 else { return true }
        let (a, b, c) = (p[0], p[1], p[2])
        // Las mismas que Geyser rechaza: con una de estas Bedrock no podría entrar ni en casa
        switch a {
        case 0, 10, 127, 224...: return true
        case 172: return (16...31).contains(b)
        case 192: return b == 168 || (b == 0 && (c == 0 || c == 2)) || (b == 88 && c == 99)
        case 100: return (64...127).contains(b)
        case 169: return b == 254
        case 198: return b == 18 || b == 19 || (b == 51 && c == 100)
        case 203: return b == 0 && c == 113
        default: return false
        }
    }

    private static func target(_ p: Int, _ proto: String) -> [(String, String)] { [("NewRemoteHost", ""), ("NewExternalPort", "\(p)"), ("NewProtocol", proto)] }
    private static func map(_ s: Service, _ p: Int, _ proto: String, _ lan: String) throws {
        func ask(_ lease: Int) throws { _ = try call(s, "AddPortMapping", target(p, proto) + [("NewInternalPort", "\(p)"), ("NewInternalClient", lan), ("NewEnabled", "1"), ("NewPortMappingDescription", name), ("NewLeaseDuration", "\(lease)")]) }
        // Una hora y se renueva: si el iPhone se apaga, el módem cierra solo. Hay módems que solo aceptan "para siempre"
        do { try ask(3600) } catch let e as Fail {
            if e.text.contains("718") { _ = try? call(s, "DeletePortMapping", target(p, proto)); try ask(3600) } else { try ask(0) }
        }
    }

    // MARK: Buscar el módem

    private static func find(_ lan: String) throws -> Service {
        let fd = socket(AF_INET, SOCK_DGRAM, 0); guard fd >= 0 else { throw Fail("No se pudo buscar el módem") }
        defer { Darwin.close(fd) }
        var tv = timeval(tv_sec: 0, tv_usec: 300_000); setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))
        var me = in_addr(); inet_aton(lan, &me); setsockopt(fd, IPPROTO_IP, IP_MULTICAST_IF, &me, socklen_t(MemoryLayout<in_addr>.size))
        let base = lan.split(separator: ".").prefix(3).joined(separator: ".")
        let fake = ProcessInfo.processInfo.environment["CUBE_IGD"]
        let hosts = fake.map { [$0] } ?? ["239.255.255.250", base + ".1", base + ".254"]
        for h in hosts {
            for st in ["urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2", "upnp:rootdevice"] {
                let m = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: \(st)\r\n\r\n"
                var a = sockaddr_in(); a.sin_len = UInt8(MemoryLayout<sockaddr_in>.size); a.sin_family = sa_family_t(AF_INET); a.sin_port = in_port_t(1900).bigEndian; inet_aton(h, &a.sin_addr)
                _ = withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { p in m.withCString { sendto(fd, $0, strlen($0), 0, p, socklen_t(MemoryLayout<sockaddr_in>.size)) } } }
            }
        }
        var seen = Set<String>(), found: Fail = Fail("El módem no contestó. Puede tener apagado UPnP en su configuración.")
        let end = Date().addingTimeInterval(4)
        while Date() < end {
            var b = [UInt8](repeating: 0, count: 4096)
            let n = recv(fd, &b, b.count, 0)
            guard n > 0, let l = String(decoding: b[0..<n], as: UTF8.self).match("(?i)location:\\s*(\\S+)")?[1], seen.insert(l).inserted, let u = URL(string: l) else { continue }
            do { if let s = try service(u) { return s } } catch { found = Fail("El módem contestó, pero no se dejó leer: \(error.localizedDescription)") }
        }
        throw found
    }
    private static func service(_ u: URL) throws -> Service? {
        let x = try http(u, "GET", [:], "").1
        for type in ["urn:schemas-upnp-org:service:WANIPConnection:2", "urn:schemas-upnp-org:service:WANIPConnection:1", "urn:schemas-upnp-org:service:WANPPPConnection:1"] {
            guard let r = x.range(of: "<serviceType>\(type)</serviceType>") else { continue }
            let part = String(x[r.upperBound...]).components(separatedBy: "</service>")[0]
            guard let c = part.match("<controlURL>\\s*([^<\\s]+)")?[1] else { continue }
            let root: URL = x.match("<URLBase>\\s*([^<\\s]+)").flatMap { URL(string: $0[1]) } ?? u
            if let url = URL(string: c, relativeTo: root)?.absoluteURL { return Service(url: url, type: type) }
        }
        return nil
    }

    // MARK: Hablar con él

    private static func call(_ s: Service, _ action: String, _ args: [(String, String)]) throws -> String {
        let a = args.map { "<\($0.0)>\($0.1)</\($0.0)>" }.joined()
        let body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:\(action) xmlns:u=\"\(s.type)\">\(a)</u:\(action)></s:Body></s:Envelope>"
        let (code, x) = try http(s.url, "POST", ["Content-Type": "text/xml; charset=\"utf-8\"", "SOAPAction": "\"\(s.type)#\(action)\""], body)
        guard code == 200 else { throw Fail("El módem no quiso abrir el puerto (error \(x.match("<errorCode>\\s*(\\d+)")?[1] ?? "\(code)")\(x.match("<errorDescription>\\s*([^<]+)").map { ": " + $0[1] } ?? ""))") }
        return x
    }
    private static func http(_ u: URL, _ method: String, _ head: [String: String], _ body: String) throws -> (Int, String) {
        guard let h = u.host else { throw Fail("dirección rara") }
        let port = u.port ?? 80, fd = socket(AF_INET, SOCK_STREAM, 0); guard fd >= 0 else { throw Fail("sin red") }
        defer { Darwin.close(fd) }
        var one: Int32 = 1; setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &one, 4)
        var a = sockaddr_in(); a.sin_len = UInt8(MemoryLayout<sockaddr_in>.size); a.sin_family = sa_family_t(AF_INET); a.sin_port = in_port_t(UInt16(clamping: port)).bigEndian
        guard inet_aton(h, &a.sin_addr) == 1 else { throw Fail("dirección rara") }
        _ = fcntl(fd, F_SETFL, O_NONBLOCK)
        _ = withUnsafePointer(to: &a) { $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) } }
        func ready(_ e: Int32) -> Bool { var p = pollfd(fd: fd, events: Int16(e), revents: 0); return poll(&p, 1, 4000) > 0 }
        guard ready(POLLOUT) else { throw Fail("no contesta") }
        var path = u.path.isEmpty ? "/" : u.path; if let q = u.query { path += "?" + q }
        var t = "\(method) \(path) HTTP/1.1\r\nHost: \(h):\(port)\r\nConnection: close\r\nUser-Agent: CubeHost UPnP/1.1\r\n"
        for (k, v) in head { t += "\(k): \(v)\r\n" }
        if method == "POST" { t += "Content-Length: \(body.utf8.count)\r\n" }
        let d = [UInt8]((t + "\r\n" + body).utf8); var sent = 0
        while sent < d.count { guard ready(POLLOUT) else { throw Fail("no contesta") }; let n = d.withUnsafeBytes { send(fd, $0.baseAddress! + sent, d.count - sent, 0) }; if n > 0 { sent += n } else if errno != EAGAIN { throw Fail("se cortó") } }
        var out = Data(), b = [UInt8](repeating: 0, count: 8192)
        while out.count < 600_000, ready(POLLIN) {
            let n = recv(fd, &b, b.count, 0); if n > 0 { out.append(contentsOf: b[0..<n]) } else if n == 0 || errno != EAGAIN { break }
            // Hay módems que no cuelgan: se corta al llegar lo que anunciaron
            if let s = String(data: out, encoding: .utf8), let i = s.range(of: "\r\n\r\n"), let l = s.match("(?i)content-length:\\s*(\\d+)").flatMap({ Int($0[1]) }), s[i.upperBound...].utf8.count >= l { break }
        }
        let s = String(decoding: out, as: UTF8.self)
        guard let code = s.match("^HTTP/\\d\\.\\d (\\d+)").flatMap({ Int($0[1]) }), let i = s.range(of: "\r\n\r\n") else { throw Fail("respuesta rara") }
        var x = String(s[i.upperBound...])
        if s[..<i.lowerBound].lowercased().contains("transfer-encoding: chunked") {
            var r = "", rest = Substring(x)
            while let e = rest.range(of: "\r\n"), let n = Int(rest[..<e.lowerBound].split(separator: ";").first ?? "", radix: 16), n > 0 { let c = rest[e.upperBound...].utf8.prefix(n); r += String(c) ?? ""; rest = rest[e.upperBound...]; rest = Substring(rest.utf8.dropFirst(n + 2)) }
            x = r
        }
        return (code, x)
    }
}
