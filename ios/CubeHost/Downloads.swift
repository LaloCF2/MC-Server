import Foundation
import CryptoKit

struct Artifact { let id: String; let name: String; let key: String; let label: String; let url: URL; let file: String; let sha256: String?; let sha512: String? }
struct Hit: Identifiable, Hashable { let id: String; let slug: String; let title: String; let desc: String; let author: String; let downloads: Int; let icon: URL? }

enum Net {
    static func data(_ s: String) async throws -> Data {
        guard let u = URL(string: s) else { throw Fail("Dirección inválida") }
        var r = URLRequest(url: u, timeoutInterval: 30)
        r.setValue("CubeHost-iOS/1.0 (https://github.com/LaloCF2/MC-Server)", forHTTPHeaderField: "User-Agent")
        var (d, resp) = try await URLSession.shared.data(for: r)
        // Páginas como la de Geyser fallan a ratos: se insiste antes de rendirse
        for wait in [2, 5, 10, 15] as [UInt64] {
            guard let h = resp as? HTTPURLResponse, h.statusCode >= 500 else { break }
            try await Task.sleep(nanoseconds: wait * 1_000_000_000); (d, resp) = try await URLSession.shared.data(for: r)
        }
        if let h = resp as? HTTPURLResponse, !(200..<300).contains(h.statusCode) { throw problem(h.statusCode, u) }
        return d
    }
    static func problem(_ code: Int, _ u: URL?) -> Fail {
        code >= 500 ? Fail("La página \(u?.host ?? "") está fallando (error \(code)). No es tu internet: intenta otra vez en unos minutos.") : Fail("\(u?.host ?? "La página") respondió \(code)")
    }
    static func json(_ s: String) async throws -> Any { try JSONSerialization.jsonObject(with: await data(s)) }
    static func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s }

    static func download(_ a: Artifact, to dst: URL, progress: @escaping (Double) -> Void) async throws {
        var r = URLRequest(url: a.url, timeoutInterval: 60)
        r.setValue("CubeHost-iOS/1.0 (https://github.com/LaloCF2/MC-Server)", forHTTPHeaderField: "User-Agent")
        let w = Watcher(progress)
        let s = URLSession(configuration: .default, delegate: w, delegateQueue: nil)
        defer { s.finishTasksAndInvalidate() }
        var got: URL?
        for wait in [2, 5, 10, 15] as [UInt64] where got == nil {
            w.code = 0
            do { got = try await withCheckedThrowingContinuation { k in w.k = k; s.downloadTask(with: r).resume() } }
            catch { guard w.code >= 500 else { throw error }; try await Task.sleep(nanoseconds: wait * 1_000_000_000) }
        }
        guard let tmp = got else { throw problem(w.code, a.url) }
        defer { try? Paths.fm.removeItem(at: tmp) }
        let d = try Data(contentsOf: tmp, options: .mappedIfSafe)
        func hex<D: Sequence>(_ x: D) -> String where D.Element == UInt8 { x.map { String(format: "%02x", $0) }.joined() }
        if let h = a.sha256, hex(SHA256.hash(data: d)) != h.lowercased() { throw Fail("\(a.name) llegó dañado. Intenta de nuevo.") }
        if let h = a.sha512, hex(SHA512.hash(data: d)) != h.lowercased() { throw Fail("\(a.name) llegó dañado. Intenta de nuevo.") }
        try? Paths.fm.removeItem(at: dst)
        try Paths.fm.moveItem(at: tmp, to: dst)
    }
    private final class Watcher: NSObject, URLSessionDownloadDelegate {
        let p: (Double) -> Void; var k: CheckedContinuation<URL, Error>?; var code = 0
        init(_ p: @escaping (Double) -> Void) { self.p = p }
        func urlSession(_ s: URLSession, downloadTask t: URLSessionDownloadTask, didWriteData b: Int64, totalBytesWritten w: Int64, totalBytesExpectedToWrite e: Int64) { if e > 0 { p(Double(w) / Double(e)) } }
        func urlSession(_ s: URLSession, downloadTask t: URLSessionDownloadTask, didFinishDownloadingTo l: URL) {
            if let h = t.response as? HTTPURLResponse, !(200..<300).contains(h.statusCode) { code = h.statusCode; k?.resume(throwing: Net.problem(h.statusCode, t.response?.url)); k = nil; return }
            let u = Paths.tmp.appendingPathComponent(UUID().uuidString)
            do { try Paths.fm.moveItem(at: l, to: u); k?.resume(returning: u) } catch { k?.resume(throwing: error) }
            k = nil
        }
        func urlSession(_ s: URLSession, task: URLSessionTask, didCompleteWithError e: Error?) { if let e = e { k?.resume(throwing: e); k = nil } }
    }
}

enum Sources {
    static func paper() async throws -> Artifact {
        let api = "https://fill.papermc.io/v3/projects/paper"
        guard let o = try await Net.json(api) as? [String: Any], let g = o["versions"] as? [String: [String]] else { throw Fail("PaperMC no contestó") }
        let vs = g.values.flatMap { $0 }.filter { $0.has("^\\d+(\\.\\d+)*$") }.sorted { compareVersions($0, $1) > 0 }
        for v in vs.prefix(8) {
            guard let bs = try? await Net.json("\(api)/versions/\(v)/builds") as? [[String: Any]] else { continue }
            let ok = Prefs.allowTest ? bs : bs.filter { ["STABLE", "RECOMMENDED"].contains(($0["channel"] as? String ?? "STABLE").uppercased()) }
            guard let b = ok.max(by: { ($0["id"] as? Int ?? 0) < ($1["id"] as? Int ?? 0) }), let id = b["id"] as? Int, let d = (b["downloads"] as? [String: Any])?["server:default"] as? [String: Any],
                  let us = d["url"] as? String, let u = URL(string: us) else { continue }
            return Artifact(id: "paper", name: "Paper", key: "\(v)#\(id)", label: "\(v) · build \(id)", url: u, file: "paper.jar", sha256: (d["checksums"] as? [String: String])?["sha256"], sha512: nil)
        }
        throw Fail("No se encontró ninguna versión de Paper")
    }
    static func geyser(_ p: PluginDef) async throws -> Artifact {
        let api = "https://download.geysermc.org/v2/projects/\(p.project)/versions"
        guard let o = try await Net.json("\(api)/latest/builds/latest") as? [String: Any], let v = o["version"] as? String, let b = o["build"] as? Int, let d = (o["downloads"] as? [String: Any])?["spigot"] as? [String: Any],
              let u = URL(string: "\(api)/\(v)/builds/\(b)/downloads/spigot") else { throw Fail("GeyserMC no contestó") }
        return Artifact(id: p.id, name: p.name, key: "\(v)#\(b)", label: "\(v) · build \(b)", url: u, file: p.file, sha256: d["sha256"] as? String, sha512: nil)
    }
    static let loaders = "%5B%22paper%22%2C%22spigot%22%2C%22bukkit%22%2C%22purpur%22%5D"
    static func modrinth(_ project: String, id: String, name: String, file: String?) async throws -> Artifact {
        let base = "https://api.modrinth.com/v2/project/\(Net.enc(project))/version?loaders=\(loaders)"
        var a = try await Net.json(base + "&game_versions=%5B%22\(Mc.version)%22%5D") as? [[String: Any]] ?? []
        if a.isEmpty { a = try await Net.json(base) as? [[String: Any]] ?? [] }
        guard let v = a.first(where: { $0["version_type"] as? String == "release" }) ?? a.first, let fs = v["files"] as? [[String: Any]], let f = fs.first(where: { $0["primary"] as? Bool == true }) ?? fs.first,
              let us = f["url"] as? String, let u = URL(string: us) else { throw Fail("\(name) no tiene versión para Paper") }
        return Artifact(id: id, name: name, key: v["id"] as? String ?? "", label: v["version_number"] as? String ?? "", url: u, file: file ?? (f["filename"] as? String ?? "\(id).jar"), sha256: nil, sha512: (f["hashes"] as? [String: String])?["sha512"])
    }
    static func find(_ p: PluginDef) async throws -> Artifact { p.source == "geyser" ? try await geyser(p) : try await modrinth(p.project, id: p.id, name: p.name, file: p.file) }
    static func search(_ q: String) async throws -> [Hit] {
        let facets = Net.enc("[[\"project_type:plugin\"],[\"categories:paper\",\"categories:spigot\",\"categories:bukkit\",\"categories:purpur\"]]")
        guard let o = try await Net.json("https://api.modrinth.com/v2/search?query=\(Net.enc(q))&limit=30&index=\(q.isEmpty ? "downloads" : "relevance")&facets=\(facets)") as? [String: Any], let hs = o["hits"] as? [[String: Any]] else { return [] }
        return hs.map { h in
            func s(_ k: String) -> String { h[k] as? String ?? "" }
            return Hit(id: s("project_id"), slug: s("slug"), title: s("title"), desc: s("description"), author: s("author"), downloads: h["downloads"] as? Int ?? 0, icon: URL(string: s("icon_url")))
        }
    }
}

/// Versiones instaladas: id → (clave, nombre visible, archivo).
struct Installed: Codable { var key: String; var label: String; var file: String; var name: String; var project: String? }
enum Pending {
    static var dir: URL { Paths.dir("pendientes") }
    /// Lo descargado con el servidor encendido se pone al volver a encender.
    static func apply() -> [String] {
        guard let f = try? Paths.fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) else { return [] }
        return f.compactMap { u in
            let dst = u.lastPathComponent == "paper.jar" ? Paths.paper : Paths.plugins.appendingPathComponent(u.lastPathComponent)
            try? Paths.fm.removeItem(at: dst)
            return (try? Paths.fm.moveItem(at: u, to: dst)) == nil ? nil : u.lastPathComponent
        }
    }
}

@MainActor final class Plugins: ObservableObject {
    static let shared = Plugins()
    struct Jar: Identifiable, Hashable { let url: URL; let on: Bool; let size: Int64; var id: String { url.lastPathComponent }; var name: String { url.lastPathComponent.replacingOccurrences(of: ".off", with: "").replacingOccurrences(of: ".jar", with: "") } }
    @Published var installed: [String: Installed] = [:] { didSet { if let d = try? JSONEncoder().encode(installed) { try? d.write(to: Paths.versions) } } }
    @Published var jars: [Jar] = []
    @Published var progress: [String: Double] = [:]
    @Published var updates: [Artifact] = []
    @Published var checking = false

    init() {
        installed = (try? Data(contentsOf: Paths.versions)).flatMap { try? JSONDecoder().decode([String: Installed].self, from: $0) } ?? [:]
        if let p = installed["paper"] { Mc.version = p.key.components(separatedBy: "#")[0] }
        reload()
    }
    nonisolated static func has(_ prefix: String) -> Bool {
        ((try? Paths.fm.contentsOfDirectory(atPath: Paths.plugins.path)) ?? []).contains { $0.lowercased().hasPrefix(prefix) && $0.hasSuffix(".jar") }
    }
    func reload() {
        let f = (try? Paths.fm.contentsOfDirectory(at: Paths.plugins, includingPropertiesForKeys: [.fileSizeKey])) ?? []
        jars = f.filter { $0.pathExtension == "jar" || $0.lastPathComponent.hasSuffix(".jar.off") }.map { Jar(url: $0, on: $0.pathExtension == "jar", size: Paths.size($0)) }.sorted { $0.name.lowercased() < $1.name.lowercased() }
    }
    func install(_ a: Artifact, project: String? = nil) async throws {
        progress[a.id] = 0
        defer { progress[a.id] = nil }
        let live = Server.shared.active && !Server.shared.remote
        let dst = live ? Pending.dir.appendingPathComponent(a.file) : a.id == "paper" ? Paths.paper : Paths.plugins.appendingPathComponent(a.file)
        try await Net.download(a, to: dst) { p in Task { @MainActor in if self.progress[a.id] != nil { self.progress[a.id] = p } } }
        if let old = installed[a.id], old.file != a.file, a.id != "paper" { try? Paths.fm.removeItem(at: Paths.plugins.appendingPathComponent(old.file)) }
        installed[a.id] = Installed(key: a.key, label: a.label, file: a.file, name: a.name, project: project)
        if a.id == "paper" { Mc.version = a.key.components(separatedBy: "#")[0] }
        updates.removeAll { $0.id == a.id }
        reload()
        Hud.shared.show(live ? "\(a.name) se activa al reiniciar" : "\(a.name) instalado")
    }
    func install(_ p: PluginDef) async { do { try await install(Sources.find(p)) } catch { progress[p.id] = nil; Hud.shared.bad(error.localizedDescription) } }
    func install(_ h: Hit) async { do { try await install(Sources.modrinth(h.id, id: h.slug, name: h.title, file: nil), project: h.id) } catch { Hud.shared.bad(error.localizedDescription) } }
    func toggle(_ j: Jar) {
        let n = j.on ? j.url.appendingPathExtension("off") : j.url.deletingPathExtension()
        try? Paths.fm.moveItem(at: j.url, to: n); reload(); Haptic.tap()
        if Server.shared.active { Hud.shared.show("Se aplica al reiniciar", "arrow.clockwise.circle.fill", .blue) }
    }
    func delete(_ j: Jar) {
        try? Paths.fm.removeItem(at: j.url)
        installed = installed.filter { $0.value.file != j.url.lastPathComponent }
        reload()
    }
    func check() async {
        checking = true; defer { checking = false }
        var out: [Artifact] = []
        for (id, i) in installed {
            let a: Artifact?
            if id == "paper" { a = try? await Sources.paper() }
            else if let d = GameData.shared.plugins.first(where: { $0.id == id }) { a = try? await Sources.find(d) }
            else if let p = i.project { a = try? await Sources.modrinth(p, id: id, name: i.name, file: nil) } else { a = nil }
            if let a = a, a.key != i.key { out.append(a) }
        }
        updates = out
        Hud.shared.show(out.isEmpty ? "Todo está al día" : "\(out.count) por actualizar", out.isEmpty ? "checkmark.seal.fill" : "arrow.down.circle.fill", out.isEmpty ? .green : .blue)
    }
}

/// Mundos y respaldos.
@MainActor final class Worlds: ObservableObject {
    static let shared = Worlds()
    struct Backup: Identifiable, Hashable { let url: URL; let date: Date; let size: Int64; var id: String { url.lastPathComponent } }
    @Published var backups: [Backup] = []
    @Published var busy: String?
    init() { reload() }
    var name: String { Properties()["level-name"] ?? "world" }
    var folders: [URL] {
        let n = name
        return ((try? Paths.fm.contentsOfDirectory(at: Paths.server, includingPropertiesForKeys: nil)) ?? []).filter { [n, n + "_nether", n + "_the_end"].contains($0.lastPathComponent) }
    }
    var size: Int64 { folders.reduce(0) { $0 + Paths.size($1) } }
    func reload() {
        backups = ((try? Paths.fm.contentsOfDirectory(at: Paths.backups, includingPropertiesForKeys: [.creationDateKey, .fileSizeKey])) ?? []).filter { $0.pathExtension == "zip" }
            .map { Backup(url: $0, date: (try? $0.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? .distantPast, size: Paths.size($0)) }.sorted { $0.date > $1.date }
    }
    static func autoBackup() async {
        let c = Prefs.shared.c
        guard c.backupHours > 0 else { return }
        let last = shared.backups.first?.date ?? .distantPast
        if Date().timeIntervalSince(last) >= Double(c.backupHours) * 3600 - 60 { await shared.backup() }
    }
    func backup() async {
        guard busy == nil else { return }
        let src = folders
        guard !src.isEmpty else { Hud.shared.bad("Todavía no hay mundo que respaldar"); return }
        busy = "Respaldando…"; defer { busy = nil; reload() }
        let live = Server.shared.online && !Server.shared.remote
        if live { Server.shared.send("save-off", echo: false); _ = await Server.shared.ask("save-all flush", timeout: 30) { $0.contains("Saved the game") } }
        defer { if live { Server.shared.send("save-on", echo: false) } }
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd_HH-mm"
        let tag = "\(name)_\(f.string(from: Date()))", tmp = Paths.tmp.appendingPathComponent(tag), dst = Paths.backups.appendingPathComponent(tag + ".zip"), keep = Prefs.shared.c.backupKeep
        do {
            try await Task.detached {
                try? Paths.fm.removeItem(at: tmp); try Paths.fm.createDirectory(at: tmp, withIntermediateDirectories: true)
                defer { try? Paths.fm.removeItem(at: tmp) }
                for s in src { try Paths.fm.copyItem(at: s, to: tmp.appendingPathComponent(s.lastPathComponent)); try? Paths.fm.removeItem(at: tmp.appendingPathComponent(s.lastPathComponent + "/session.lock")) }
                try Zip.pack(tmp, to: dst)
            }.value
            reload()
            if keep > 0 { for b in backups.dropFirst(keep) { try? Paths.fm.removeItem(at: b.url) } }
            Hud.shared.show("Respaldo listo", "externaldrive.fill.badge.checkmark")
        } catch { Hud.shared.bad(error.localizedDescription) }
    }
    /// Abre un .zip (respaldo o mundo descargado) y lo pone como mundo actual.
    func restore(_ zip: URL) async {
        guard !Server.shared.active || Server.shared.remote else { Hud.shared.bad("Apaga el servidor primero"); return }
        busy = "Abriendo el mundo…"; defer { busy = nil }
        let n = name, tmp = Paths.tmp.appendingPathComponent("restaurar")
        do {
            try await Task.detached {
                try? Paths.fm.removeItem(at: tmp); defer { try? Paths.fm.removeItem(at: tmp) }
                try Zip.unpack(zip, to: tmp)
                guard let e = Paths.fm.enumerator(at: tmp, includingPropertiesForKeys: nil) else { throw Fail("No se pudo abrir") }
                var found: [URL] = []
                for case let u as URL in e where u.lastPathComponent == "level.dat" { found.append(u.deletingLastPathComponent()) }
                guard let main = found.min(by: { $0.pathComponents.count < $1.pathComponents.count }) else { throw Fail("Ese .zip no trae un mundo de Java (falta level.dat)") }
                func put(_ from: URL, _ to: String) throws {
                    let d = Paths.server.appendingPathComponent(to), old = Paths.server.appendingPathComponent(to + "_anterior")
                    if Paths.exists(d) { try? Paths.fm.removeItem(at: old); try Paths.fm.moveItem(at: d, to: old) }
                    try Paths.fm.moveItem(at: from, to: d)
                }
                let parent = main.deletingLastPathComponent(), base = main.lastPathComponent
                for s in ["_nether", "_the_end"] where Paths.exists(parent.appendingPathComponent(base + s)) { try put(parent.appendingPathComponent(base + s), n + s) }
                try put(main, n)
            }.value
            Hud.shared.show("Mundo listo", "globe.americas.fill")
        } catch { Hud.shared.bad(error.localizedDescription) }
    }
    /// Todos los mundos que hay en el servidor.
    var all: [String] {
        ((try? Paths.fm.contentsOfDirectory(at: Paths.server, includingPropertiesForKeys: nil)) ?? []).filter { u in Paths.exists(u.appendingPathComponent("level.dat")) && !u.lastPathComponent.has("(_nether|_the_end|_anterior|_incompleto\\d*)$") }.map(\.lastPathComponent).sorted()
    }
    private var free: Bool { if Server.shared.active, !Server.shared.remote { Hud.shared.bad("Apaga el servidor primero"); return false }; return true }
    func change(to n: String) { guard free else { return }; var p = Properties(); p["level-name"] = n; p.save(); reload(); Extras.shared.reload(); Hud.shared.show("Ahora se usa \"\(n)\"", "globe.americas.fill") }
    func create(_ raw: String, seed: String, type: String, packs: Bool) {
        guard free else { return }
        var n = raw.trimmed.replacing(rx: "[^A-Za-z0-9_-]", with: "_"); if n.isEmpty { n = "mundo_\(Int(Date().timeIntervalSince1970) % 100_000)" }
        guard !Paths.exists(Paths.server.appendingPathComponent(n + "/level.dat")) else { Hud.shared.bad("Ya existe un mundo llamado \(n)"); return }
        let old = Paths.world.appendingPathComponent("datapacks"), dir = Paths.server.appendingPathComponent(n)
        if packs, Paths.exists(old) { try? Paths.fm.createDirectory(at: dir, withIntermediateDirectories: true); try? Paths.fm.copyItem(at: old, to: dir.appendingPathComponent("datapacks")) }
        var p = Properties(); p["level-name"] = n; p["level-seed"] = seed.trimmed; p["level-type"] = type; p.save()
        reload(); Extras.shared.reload(); Hud.shared.show("\"\(n)\" se crea al encender", "sparkles")
    }
    func remove(_ n: String) {
        guard free else { return }
        guard n != name else { Hud.shared.bad("Primero cambia a otro mundo"); return }
        for s in ["", "_nether", "_the_end"] { try? Paths.fm.removeItem(at: Paths.server.appendingPathComponent(n + s)) }
        reload()
    }
    func fresh(seed: String) {
        for f in folders { let old = f.deletingLastPathComponent().appendingPathComponent(f.lastPathComponent + "_anterior"); try? Paths.fm.removeItem(at: old); try? Paths.fm.moveItem(at: f, to: old) }
        var p = Properties(); p["level-seed"] = seed; p.save()
        Hud.shared.show("Al encender se crea un mundo nuevo", "sparkles")
    }
}
