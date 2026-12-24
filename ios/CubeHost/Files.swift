import Foundation
import Compression

/// server.properties sin perder comentarios ni orden.
struct Properties {
    private var lines: [(key: String?, text: String)] = []
    let url: URL
    init(_ url: URL = Paths.props) {
        self.url = url
        let s = (try? String(contentsOf: url, encoding: .utf8)) ?? ""
        for raw in s.components(separatedBy: "\n") {
            let t = raw.trimmingCharacters(in: .whitespaces)
            if t.isEmpty || t.hasPrefix("#") || t.hasPrefix("!") { lines.append((nil, raw)); continue }
            guard let i = t.firstIndex(of: "=") else { lines.append((t, "")); continue }
            lines.append((String(t[..<i]).trimmingCharacters(in: .whitespaces), Self.unescape(String(t[t.index(after: i)...]))))
        }
        while let l = lines.last, l.key == nil, l.text.isEmpty { lines.removeLast() }
    }
    var exists: Bool { Paths.exists(url) }
    var all: [(String, String)] { lines.compactMap { l in l.key.map { ($0, l.text) } } }
    subscript(k: String) -> String? {
        get { lines.last { $0.key == k }?.text }
        set {
            if let i = lines.lastIndex(where: { $0.key == k }) { lines[i].text = newValue ?? "" } else { lines.append((k, newValue ?? "")) }
        }
    }
    func save() {
        let s = lines.map { $0.key == nil ? $0.text : "\($0.key!)=\(Self.escape($0.text))" }.joined(separator: "\n") + "\n"
        try? s.write(to: url, atomically: true, encoding: .utf8)
    }
    static func unescape(_ s: String) -> String {
        var out = "", i = s.startIndex
        while i < s.endIndex {
            if s[i] == "\\", let n = s.index(i, offsetBy: 1, limitedBy: s.endIndex), n < s.endIndex {
                if s[n] == "u", let e = s.index(n, offsetBy: 5, limitedBy: s.endIndex), let v = UInt32(s[s.index(after: n)..<e], radix: 16) {
                    out.unicodeScalars.append(Unicode.Scalar(v) ?? " "); i = e; continue
                }
                out.append(s[n] == "n" ? "\n" : s[n] == "t" ? "\t" : s[n]); i = s.index(after: n)
            } else { out.append(s[i]); i = s.index(after: i) }
        }
        return out
    }
    static func escape(_ s: String) -> String {
        s.utf16.map { u -> String in
            if u == 92 { return "\\\\" }
            if u == 10 { return "\\n" }
            return u > 0x7e || u < 0x20 ? String(format: "\\u%04x", u) : String(UnicodeScalar(UInt8(u)))
        }.joined()
    }
    static func defaults(motd: String, players: Int, view: Int, sim: Int) {
        var p = Properties()
        guard !p.exists else { return }
        for (k, v) in [("motd", motd), ("server-port", "25565"), ("max-players", "\(players)"), ("view-distance", "\(min(view, 8))"), ("simulation-distance", "\(sim)"), ("online-mode", "true"),
                       ("enforce-secure-profile", "false"), ("spawn-protection", "0"), ("white-list", "false"), ("difficulty", "normal"), ("pause-when-empty-seconds", "-1")] { p[k] = v }
        p.save()
    }
}

/// Cambia valores en YAML sencillos sin perder comentarios. La ruta va con puntos: "bedrock.port".
enum Yaml {
    private static let rx = "^(\\s*)([A-Za-z0-9_\\-]+):(\\s*)(.*)$"
    private static func walk(_ f: URL, _ body: (inout [String], Int, String, [String]) -> Bool) -> Bool {
        guard var lines = (try? String(contentsOf: f, encoding: .utf8))?.components(separatedBy: "\n") else { return false }
        var stack: [(Int, String)] = [], changed = false
        for i in lines.indices {
            let l = lines[i], t = l.trimmed
            if t.isEmpty || t.hasPrefix("#") || t.hasPrefix("-") { continue }
            guard let m = l.match(rx) else { continue }
            let ind = m[1].count
            while let s = stack.last, s.0 >= ind { stack.removeLast() }
            if body(&lines, i, (stack.map { $0.1 } + [m[2]]).joined(separator: "."), m) { changed = true }
            if m[4].trimmed.isEmpty || m[4].trimmed.hasPrefix("#") { stack.append((ind, m[2])) }
        }
        if changed { try? lines.joined(separator: "\n").write(to: f, atomically: true, encoding: .utf8) }
        return changed
    }
    @discardableResult static func set(_ f: URL, _ path: String, _ v: String) -> Bool {
        walk(f) { l, i, p, m in
            guard p == path else { return false }
            let n = "\(m[1])\(m[2]): \(v)"
            if n == l[i] { return false }
            l[i] = n; return true
        }
    }
    /// Como set, pero si la clave no existe la agrega dentro de su sección.
    @discardableResult static func ensure(_ f: URL, _ path: String, _ v: String) -> Bool {
        if get(f, path) != nil { return set(f, path, v) }
        guard var lines = (try? String(contentsOf: f, encoding: .utf8))?.components(separatedBy: "\n") else { return false }
        let parts = path.components(separatedBy: ".")
        var depth = parts.count - 1, at = -1, indent = 0
        while depth > 0, at < 0 {
            let want = parts.prefix(depth).joined(separator: ".")
            _ = walk(f) { _, i, p, m in if p == want, at < 0, m[4].trimmed.isEmpty || m[4].trimmed.hasPrefix("#") { at = i; indent = m[1].count }; return false }
            if at < 0 { depth -= 1 }
        }
        let base = at >= 0 ? indent + 2 : 0
        let new = (depth..<parts.count).map { i in String(repeating: " ", count: base + (i - depth) * 2) + parts[i] + ":" + (i == parts.count - 1 ? " " + v : "") }
        if at >= 0 { lines.insert(contentsOf: new, at: at + 1) } else { lines += new }
        try? lines.joined(separator: "\n").write(to: f, atomically: true, encoding: .utf8)
        return true
    }
    static func get(_ f: URL, _ path: String) -> String? {
        var r: String?
        _ = walk(f) { _, _, p, m in if p == path { r = m[4].components(separatedBy: " #")[0].trimmed.trimmingCharacters(in: CharacterSet(charactersIn: "\"'")) }; return false }
        return r
    }
}

/// Comprimir y abrir .zip sin librerías externas.
enum Zip {
    /// iOS sabe comprimir carpetas al "subirlas": se aprovecha eso.
    static func pack(_ folder: URL, to dst: URL) throws {
        var err: NSError?; var inner: Error?
        NSFileCoordinator().coordinate(readingItemAt: folder, options: .forUploading, error: &err) { z in
            do { try? FileManager.default.removeItem(at: dst); try FileManager.default.copyItem(at: z, to: dst) } catch { inner = error }
        }
        if let e = err ?? inner { throw e }
    }

    /// Comprime lo que hay dentro de la carpeta, sin la carpeta (así lo piden los .mcworld y .mcpack).
    static func packContents(_ folder: URL, to dst: URL, skip: Set<String> = []) throws {
        try? FileManager.default.removeItem(at: dst)
        FileManager.default.createFile(atPath: dst.path, contents: nil)
        let h = try FileHandle(forWritingTo: dst); defer { try? h.close() }
        let base = folder.resolvingSymlinksInPath().path + "/"
        var central = Data(), count = 0, at = 0
        func p16(_ d: inout Data, _ v: Int) { d.append(UInt8(v & 255)); d.append(UInt8(v >> 8 & 255)) }
        func p32(_ d: inout Data, _ v: Int) { p16(&d, v & 65535); p16(&d, v >> 16 & 65535) }
        guard let e = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey]) else { throw Fail("No se pudo leer la carpeta") }
        for case let u as URL in e where !skip.contains(u.lastPathComponent) {
            guard (try? u.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true else { continue }
            let name = Data(u.resolvingSymlinksInPath().path.replacingOccurrences(of: base, with: "").utf8)
            let src = try FileHandle(forReadingFrom: u); defer { try? src.close() }
            var crc: UInt = crc32(0, nil, 0), size = 0, comp = 0
            func head(_ sign: Int, _ d: inout Data) { p32(&d, sign); if sign == 0x02014b50 { p16(&d, 20) }; p16(&d, 20); p16(&d, 0x0800); p16(&d, 8); p32(&d, 0x5a210000); p32(&d, Int(crc)); p32(&d, comp); p32(&d, size); p16(&d, name.count); p16(&d, 0) }
            var local = Data(); head(0x04034b50, &local); try h.write(contentsOf: local + name)
            let f = try OutputFilter(.compress, using: .zlib) { d in if let d = d { comp += d.count; try h.write(contentsOf: d) } }
            while let b = try src.read(upToCount: 1 << 18), !b.isEmpty { crc = b.withUnsafeBytes { crc32(crc, $0.bindMemory(to: UInt8.self).baseAddress, uInt(b.count)) }; size += b.count; try f.write(b) }
            try f.finalize()
            guard at + comp < 0xF0000000, count < 65000 else { throw Fail("El mundo es demasiado grande para un solo archivo") }
            local = Data(); head(0x04034b50, &local); try h.seek(toOffset: UInt64(at)); try h.write(contentsOf: local); try h.seekToEnd()
            head(0x02014b50, &central); p16(&central, 0); p16(&central, 0); p16(&central, 0); p32(&central, 0); p32(&central, at); central.append(name)
            at += local.count + name.count + comp; count += 1
        }
        var end = Data(); p32(&end, 0x06054b50); p32(&end, 0); p16(&end, count); p16(&end, count); p32(&end, central.count); p32(&end, at); p16(&end, 0)
        try h.write(contentsOf: central + end)
    }

    /// Nombres de lo que trae un .zip, sin abrirlo.
    static func names(_ zip: URL) -> [String] {
        guard let d = try? Data(contentsOf: zip, options: .alwaysMapped), d.count > 22 else { return [] }
        func u16(_ o: Int) -> Int { Int(d[o]) | Int(d[o + 1]) << 8 }
        func u32(_ o: Int) -> Int { u16(o) | u16(o + 2) << 16 }
        var e = d.count - 22
        while e > 0, e > d.count - 66000, u32(e) != 0x06054b50 { e -= 1 }
        guard u32(e) == 0x06054b50 else { return [] }
        var p = u32(e + 16), out: [String] = []
        for _ in 0..<u16(e + 10) { guard p + 46 <= d.count, u32(p) == 0x02014b50 else { break }; let n = u16(p + 28); guard p + 46 + n <= d.count else { break }; out.append(String(decoding: d[(p + 46)..<(p + 46 + n)], as: UTF8.self)); p += 46 + n + u16(p + 30) + u16(p + 32) }
        return out
    }

    static func unpack(_ zip: URL, to dst: URL) throws {
        let d = try Data(contentsOf: zip, options: .alwaysMapped)
        func u16(_ o: Int) -> Int { Int(d[o]) | Int(d[o + 1]) << 8 }
        func u32(_ o: Int) -> Int { u16(o) | u16(o + 2) << 16 }
        var e = d.count - 22
        while e >= 0, e > d.count - 66000, u32(e) != 0x06054b50 { e -= 1 }
        guard e >= 0, u32(e) == 0x06054b50 else { throw Fail("El archivo no es un .zip válido") }
        var p = u32(e + 16)
        let base = dst.standardizedFileURL.path
        for _ in 0..<u16(e + 10) {
            guard p + 46 <= d.count, u32(p) == 0x02014b50 else { throw Fail("El .zip está dañado") }
            let method = u16(p + 10), comp = u32(p + 20), size = u32(p + 24), nl = u16(p + 28), local = u32(p + 42)
            let name = String(decoding: d[(p + 46)..<(p + 46 + nl)], as: UTF8.self)
            p += 46 + nl + u16(p + 30) + u16(p + 32)
            let out = dst.appendingPathComponent(name).standardizedFileURL
            guard out.path.hasPrefix(base) else { throw Fail("El .zip trae rutas peligrosas") }
            if name.hasSuffix("/") { try FileManager.default.createDirectory(at: out, withIntermediateDirectories: true); continue }
            try FileManager.default.createDirectory(at: out.deletingLastPathComponent(), withIntermediateDirectories: true)
            let s = local + 30 + u16(local + 26) + u16(local + 28)
            guard s + comp <= d.count else { throw Fail("El .zip está incompleto") }
            FileManager.default.createFile(atPath: out.path, contents: nil)
            let h = try FileHandle(forWritingTo: out); defer { try? h.close() }
            if method == 0 { try h.write(contentsOf: d[s..<s + comp]); continue }
            guard method == 8 else { throw Fail("El .zip usa una compresión que no se puede abrir") }
            var pos = s; let end = s + comp; var wrote = 0
            let f = try InputFilter(.decompress, using: .zlib) { (n: Int) -> Data? in
                let k = min(n, end - pos); if k <= 0 { return nil }
                defer { pos += k }; return d.subdata(in: pos..<pos + k)
            }
            while let b = try f.readData(ofLength: 1 << 16), !b.isEmpty { try h.write(contentsOf: b); wrote += b.count }
            if wrote != size { throw Fail("El .zip está dañado (\(name))") }
        }
    }
}
