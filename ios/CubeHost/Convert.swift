import SwiftUI
import UniformTypeIdentifiers

/// Corre un programa de Java aparte del servidor (el convertidor) y entrega lo que va diciendo.
enum JavaTool {
    static func run(_ args: [String], mb: Int, in dir: URL, line: @escaping (String) -> Void) async throws -> Int32 {
        let cmd = Paths.launcher + [Paths.java.path, "\(mb + 700)", "-Xmx\(mb)M", "-Xss1M", "-XX:+UseSerialGC", "-XX:+UnlockExperimentalVMOptions", "-XX:+DisablePrimordialThreadGuardPages", "-Djava.awt.headless=true", "-Djava.io.tmpdir=\(Paths.tmp.path)", "-Dfile.encoding=UTF-8", "-Duser.language=en", "-Duser.country=US"] + args
        return try await Task.detached { () throws -> Int32 in
            var fd: [Int32] = [0, 0]
            guard pipe(&fd) == 0 else { throw Fail("No se pudo abrir el convertidor") }
            var fa: posix_spawn_file_actions_t?; posix_spawn_file_actions_init(&fa); defer { posix_spawn_file_actions_destroy(&fa) }
            posix_spawn_file_actions_adddup2(&fa, fd[1], 1); posix_spawn_file_actions_adddup2(&fa, fd[1], 2)
            posix_spawn_file_actions_addclose(&fa, fd[0]); posix_spawn_file_actions_addclose(&fa, fd[1])
            var argv: [UnsafeMutablePointer<CChar>?] = cmd.map { strdup($0) } + [nil]
            var env = ProcessInfo.processInfo.environment; env["CUBE_CWD"] = dir.path; env["HOME"] = dir.path; env["TMPDIR"] = Paths.tmp.path
            var envp: [UnsafeMutablePointer<CChar>?] = env.map { strdup("\($0.key)=\($0.value)") } + [nil]
            defer { argv.forEach { free($0) }; envp.forEach { free($0) } }
            var pid: pid_t = 0
            let r = posix_spawn(&pid, cmd[0], &fa, nil, &argv, &envp)
            close(fd[1])
            guard r == 0 else { close(fd[0]); throw Fail("iOS no dejó abrir Java: \(String(cString: strerror(r)))") }
            let h = FileHandle(fileDescriptor: fd[0], closeOnDealloc: true)
            var tail = Data()
            while true {
                let d = h.availableData
                if d.isEmpty { break }
                tail.append(d)
                while let i = tail.firstIndex(where: { $0 == 10 || $0 == 13 }) { line(String(decoding: tail[tail.startIndex..<i], as: UTF8.self)); tail.removeSubrange(tail.startIndex...i) }
            }
            if !tail.isEmpty { line(String(decoding: tail, as: UTF8.self)) }
            var st: Int32 = 0; waitpid(pid, &st, 0)
            return cube_exited(st)
        }.value
    }
}

/// Convierte mundos Java ⇄ Bedrock con Chunker. Siempre trabaja sobre una copia.
@MainActor final class Converter: ObservableObject {
    static let shared = Converter()
    enum Edition: String, CaseIterable { case java = "JAVA", bedrock = "BEDROCK"; var label: String { self == .java ? "Java" : "Bedrock" } }
    struct Meta: Codable { var format: String; var version: String; var from: String; var source: String }
    struct Result: Identifiable { let url: URL; let meta: Meta; let size: Int64; let date: Date; var id: String { url.lastPathComponent }; var java: Bool { meta.format.hasPrefix("JAVA") } }
    @Published private(set) var busy = false
    @Published private(set) var stage = ""
    @Published private(set) var progress: Double?
    @Published private(set) var log: [String] = []
    @Published private(set) var results: [Result] = []
    @Published private(set) var formats: [String] = []
    @Published var problem: String?
    nonisolated private static let meta = ".cubehost.json"
    private var dir: URL { Paths.dir("convertidor") }
    private var out: URL { Paths.dir("convertidor/salidas") }
    private var jar: URL { dir.appendingPathComponent("chunker-cli.jar") }
    var installed: Bool { Paths.exists(jar) }
    private var ram: Int { min(Prefs.shared.heap, 2048) }
    init() { reload() }

    func reload() {
        results = ((try? Paths.fm.contentsOfDirectory(at: out, includingPropertiesForKeys: [.creationDateKey])) ?? []).compactMap { u in
            guard let d = try? Data(contentsOf: u.appendingPathComponent(Self.meta)), let m = try? JSONDecoder().decode(Meta.self, from: d) else { return nil }
            return Result(url: u, meta: m, size: Paths.size(u), date: (try? u.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? .distantPast)
        }.sorted { $0.date > $1.date }
    }

    /// JAVA_1_21_11 → 1.21.11 · BEDROCK_R21_130 → 1.21.130 · BEDROCK_R26_70 → 26.70
    static func number(_ f: String) -> String {
        let rest = f.components(separatedBy: "_").dropFirst().joined(separator: "_")
        guard rest.hasPrefix("R") else { return rest.replacingOccurrences(of: "_", with: ".") }
        let p = rest.dropFirst().components(separatedBy: "_"), major = Int(p[0]) ?? 0, minor = p.count > 1 ? p[1] : "0"
        return major >= 26 ? "\(major).\(minor)" : "1.\(major).\(minor)"
    }
    static func label(_ f: String) -> String { (f.hasPrefix("JAVA") ? "Java " : "Bedrock ") + number(f) }
    func options(_ e: Edition) -> [String] { formats.filter { $0.hasPrefix(e.rawValue + "_") }.sorted { compareVersions(Self.number($0), Self.number($1)) > 0 } }
    /// La versión de Java que sí abre tu servidor. Un mundo más nuevo que el servidor no sirve.
    var forServer: String? { options(.java).first { compareVersions(Self.number($0), Mc.version) <= 0 } }

    func prepare() async {
        guard !busy, Unlock.shared.full else { return }
        busy = true; problem = nil; defer { busy = false; stage = ""; progress = nil }
        do {
            if !installed {
                stage = "Descargando el convertidor"
                let a = Artifact(id: "chunker", name: "Chunker", key: "", label: "", url: URL(string: "https://github.com/LaloCF2/MC-Server/releases/download/natives/chunker-cli.jar")!, file: "chunker-cli.jar", sha256: nil, sha512: nil)
                try await Net.download(a, to: jar) { p in Task { @MainActor in self.progress = p } }
                objectWillChange.send()
            }
            if formats.isEmpty {
                stage = "Leyendo versiones"; progress = nil
                let box = Box()
                _ = try await JavaTool.run(["-jar", jar.path, "-i", dir.path, "-o", dir.appendingPathComponent("x").path, "-f", "?"], mb: 512, in: dir) { box.add($0) }
                let rx = Rx.get("\\b(?:JAVA|BEDROCK)_R?[0-9][0-9_]*\\b"), t = box.text
                formats = Array(Set((rx?.matches(in: t, range: NSRange(t.startIndex..., in: t)) ?? []).compactMap { Range($0.range, in: t).map { String(t[$0]) } }))
                if formats.isEmpty { throw Fail("El convertidor no contestó. Cierra otras apps e intenta de nuevo.") }
            }
        } catch { problem = error.localizedDescription }
    }
    private final class Box { private let l = NSLock(); private var s = ""; func add(_ t: String) { l.lock(); s += t + "\n"; l.unlock() }; var text: String { l.lock(); defer { l.unlock() }; return s } }

    nonisolated static func root(_ base: URL) -> URL? {
        if Paths.exists(base.appendingPathComponent("level.dat")) { return base }
        guard let e = Paths.fm.enumerator(at: base, includingPropertiesForKeys: nil) else { return nil }
        for case let u as URL in e where u.lastPathComponent == "level.dat" { return u.deletingLastPathComponent() }
        return nil
    }
    private static func terrain(_ w: URL) -> Bool { ["dimensions/minecraft/overworld/region", "region", "db"].contains { Paths.size(w.appendingPathComponent($0)) > 16_384 } }

    /// [file] nil = el mundo del servidor.
    @discardableResult func convert(_ file: URL?, to format: String) async -> Bool {
        guard !busy else { return false }
        if Server.shared.active, !Server.shared.remote { problem = "Apaga el servidor para convertir: los dos juntos necesitan demasiada RAM."; return false }
        busy = true; problem = nil; log = []; stage = "Copiando el mundo"; progress = nil
        Keep.shared.on(always: true); UIApplication.shared.isIdleTimerDisabled = true
        defer { busy = false; stage = ""; progress = nil; UIApplication.shared.isIdleTimerDisabled = false; if !Server.shared.active { Keep.shared.off() }; reload() }
        let id = UUID().uuidString.prefix(6), work = Paths.tmp.appendingPathComponent("convertir-\(id)"), input = work.appendingPathComponent("entrada")
        defer { let w = work; Task.detached { try? Paths.fm.removeItem(at: w) } }
        let world = Paths.world, level = world.lastPathComponent, title = file.map { $0.deletingPathExtension().lastPathComponent } ?? level
        do {
            let src: URL = try await Task.detached {
                try Paths.fm.createDirectory(at: work, withIntermediateDirectories: true)
                if let f = file { try Zip.unpack(f, to: input) }
                else {
                    guard Paths.exists(world) else { throw Fail("Todavía no hay mundo en el servidor") }
                    try Paths.fm.copyItem(at: world, to: input)
                    for (a, b) in [("_nether/DIM-1", "DIM-1"), ("_the_end/DIM1", "DIM1")] { let u = world.deletingLastPathComponent().appendingPathComponent(level + a); if Paths.exists(u) { try? Paths.fm.copyItem(at: u, to: input.appendingPathComponent(b)) } }
                    try? Paths.fm.removeItem(at: input.appendingPathComponent("session.lock"))
                }
                guard let r = Self.root(input) else { throw Fail("El archivo no trae un mundo de Minecraft (falta level.dat)") }
                return r
            }.value
            let clean = title.replacing(rx: "[^A-Za-z0-9áéíóúñÁÉÍÓÚÑ _-]", with: ""), dst = out.appendingPathComponent("\(clean) \(Self.label(format)) \(id)")
            stage = "Convirtiendo a \(Self.label(format))"; progress = 0
            var args = ["-jar", jar.path, "-i", src.path, "-o", dst.path, "-f", format]
            if !Prefs.shared.c.convertMaps { args += ["-c", "{\"mapConversion\":false}"] }
            let code = try await JavaTool.run(args, mb: ram, in: dir) { l in
                let t = l.trimmed; if t.isEmpty { return }
                Task { @MainActor in
                    if let m = t.match("^(\\d+(?:[.,]\\d+)?)%$") { self.progress = (Double(m[1].replacingOccurrences(of: ",", with: ".")) ?? 0) / 100 }
                    else { self.log = (self.log + [t]).suffix(120).map { $0 }; if t.hasPrefix("Compacting") { self.stage = "Compactando el mundo"; self.progress = nil } }
                }
            }
            guard code == 0, Self.terrain(dst) else { try? Paths.fm.removeItem(at: dst); throw Fail(code == 0 ? "Terminó, pero no salió terreno. Revisa que sea el mundo correcto." : code == 137 ? "iOS cerró el convertidor por falta de memoria. Cierra otras apps e intenta de nuevo." : "El convertidor terminó con error (código \(code)). Mira el registro de abajo.") }
            try JSONEncoder().encode(Meta(format: format, version: Self.number(format), from: Paths.exists(src.appendingPathComponent("db")) ? "Bedrock" : "Java", source: title)).write(to: dst.appendingPathComponent(Self.meta))
            Haptic.ok(); Hud.shared.show("Mundo convertido", "checkmark.seal.fill"); Keep.shared.tell("Mundo convertido", title)
            return true
        } catch { problem = error.localizedDescription; Haptic.warn(); return false }
    }

    func export(_ r: Result) async -> URL? {
        stage = "Preparando el archivo"; defer { stage = "" }
        let u = Paths.tmp.appendingPathComponent(r.meta.source.replacingOccurrences(of: "/", with: "-") + (r.java ? ".zip" : ".mcworld"))
        do { try await Task.detached { try Zip.packContents(r.url, to: u, skip: [Self.meta]) }.value; return u } catch { problem = error.localizedDescription; return nil }
    }
    /// Lo pone como mundo del servidor. El de antes queda guardado aparte.
    func use(_ r: Result) async {
        guard !Server.shared.active || Server.shared.remote else { problem = "Apaga el servidor primero"; return }
        if compareVersions(r.meta.version, Mc.version) > 0 { problem = "Ese mundo es de Java \(r.meta.version) y tu servidor es \(Mc.version). Conviértelo otra vez con \"Igual que tu servidor\"."; return }
        stage = "Poniendo el mundo"; defer { stage = "" }
        let w = Paths.world, old = Paths.server.appendingPathComponent(w.lastPathComponent + "_anterior")
        do {
            try await Task.detached {
                if Paths.exists(w) { try? Paths.fm.removeItem(at: old); try Paths.fm.moveItem(at: w, to: old) }
                try Paths.fm.copyItem(at: r.url, to: w); try? Paths.fm.removeItem(at: w.appendingPathComponent(Self.meta))
            }.value
            Prefs.shared.c.creating.removeAll { $0 == w.lastPathComponent }
            Worlds.shared.reload(); Hud.shared.show("Listo: enciende el servidor", "globe.americas.fill")
        } catch { problem = error.localizedDescription }
    }
    func delete(_ r: Result) { try? Paths.fm.removeItem(at: r.url); reload() }
}

struct ConvertView: View {
    @ObservedObject private var c = Converter.shared
    @ObservedObject private var s = Server.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var file: URL?
    @State private var to = Converter.Edition.bedrock
    @State private var format = ""
    @State private var picking = false
    @State private var share: ShareItem?
    @State private var use: Converter.Result?
    private var target: String? { format.isEmpty ? (to == .java ? c.forServer : c.options(.bedrock).first) : format }
    var body: some View {
        List {
            Section {
                HStack(spacing: 0) {
                    side(file == nil ? "Java" : file!.pathExtension == "mcworld" ? "Bedrock" : "Mundo", file == nil ? "Tu servidor" : file!.deletingPathExtension().lastPathComponent, .green)
                    Image(systemName: "arrow.right").font(.title2.bold()).foregroundColor(.secondary)
                    side(to.label, target.map(Converter.number) ?? "…", to == .java ? .orange : .teal)
                }
                .padding(.vertical, 8)
                if c.busy || !c.stage.isEmpty {
                    VStack(alignment: .leading, spacing: 8) { HStack { Text(c.stage + "…"); Spacer(); if let p = c.progress { Text("\(Int(p * 100)) %").monospacedDigit().foregroundColor(.secondary) } else { ProgressView() } }; if let p = c.progress { ProgressView(value: p) } }
                }
                if let p = c.problem { Label(p, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundColor(.orange) }
            } footer: { Text("Siempre se trabaja sobre una copia: el mundo original no se toca.") }
            Section("Qué mundo") {
                Button { file = nil; to = .bedrock; format = "" } label: { choice("server.rack", .green, "El de tu servidor", Paths.world.lastPathComponent, file == nil) }
                Button { picking = true } label: { choice("doc.badge.plus", .blue, "Un archivo", file?.lastPathComponent ?? "Un .mcworld de Bedrock o un .zip de Java", file != nil) }
            }
            Section("Convertir a") {
                Picker("", selection: $to) { ForEach(Converter.Edition.allCases, id: \.self) { Text($0.label).tag($0) } }.pickerStyle(.segmented).onChange(of: to) { _ in format = "" }
                Picker(selection: $format) { Text(to == .java ? "Igual que tu servidor" : "La más nueva").tag(""); ForEach(c.options(to), id: \.self) { Text(Converter.number($0)).tag($0) } } label: { Row(icon: "number", color: .gray, title: "Versión") }.pickerStyle(.menu)
                Toggle(isOn: $prefs.c.convertMaps) { Row(icon: "map.fill", color: .brown, title: "Convertir también los mapas", sub: "Los que tienen los jugadores. Tarda más") }
            }
            Section {
                if c.formats.isEmpty { Big(c.busy ? c.stage + "…" : "Preparar el convertidor", "arrow.down", .accentColor, busy: c.busy) { Task { await c.prepare() } } }
                else { Big(c.busy ? "Convirtiendo…" : "Convertir", "arrow.triangle.2.circlepath", .accentColor, busy: c.busy) { if let t = target { Task { await c.convert(file, to: t) } } else { Hud.shared.bad("No hay versión compatible") } } }
            }
            .listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            if !c.results.isEmpty { Section("Mundos convertidos") { ForEach(c.results) { r in
                VStack(alignment: .leading, spacing: 10) {
                    Row(icon: "globe.americas.fill", color: r.java ? .orange : .teal, title: r.meta.source, sub: "\(r.java ? "Java" : "Bedrock") \(r.meta.version) · \(r.date.formatted(date: .abbreviated, time: .shortened))", value: bytes(r.size))
                    HStack { Button { Task { if let u = await c.export(r) { share = ShareItem(items: [u]) } } } label: { Label(r.java ? "Guardar .zip" : "Abrir en Minecraft", systemImage: "square.and.arrow.up") }; if r.java { Button { use = r } label: { Label("Usar aquí", systemImage: "server.rack") } } }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold())
                }
            }.onDelete { i in i.map { c.results[$0] }.forEach(c.delete) } } }
            if !c.log.isEmpty { Section("Registro") { Text(c.log.suffix(14).joined(separator: "\n")).font(.system(size: 10, design: .monospaced)).foregroundColor(.secondary).textSelection(.enabled) } }
        }
        .listStyle(.insetGrouped).navigationTitle("Convertidor").navigationBarTitleDisplayMode(.inline).sheet(item: $share) { Share(items: $0.items) }
        .task { if c.installed, c.formats.isEmpty { await c.prepare() } }
        .confirmationDialog("¿Usar este mundo en tu servidor? El de ahora se guarda aparte.", isPresented: Binding(get: { use != nil }, set: { if !$0 { use = nil } }), titleVisibility: .visible) { Button("Usar este mundo") { if let r = use { Task { await c.use(r) } } } }
        .fileImporter(isPresented: $picking, allowedContentTypes: [UTType(filenameExtension: "mcworld") ?? .data, .zip, .data]) { r in
            guard case .success(let u) = r else { return }
            let a = u.startAccessingSecurityScopedResource(); defer { if a { u.stopAccessingSecurityScopedResource() } }
            guard ["mcworld", "zip"].contains(u.pathExtension.lowercased()) else { Hud.shared.bad("Elige un .mcworld o un .zip"); return }
            let d = Paths.dir("tmp/entrada").appendingPathComponent(u.lastPathComponent); try? Paths.fm.removeItem(at: d)
            do { try Paths.fm.copyItem(at: u, to: d); file = d; format = ""; to = Zip.names(d).contains { $0.contains("db/") } ? .java : .bedrock } catch { Hud.shared.bad(error.localizedDescription) }
        }
    }
    private func side(_ t: String, _ s: String, _ c: Color) -> some View { VStack(spacing: 6) { Badge("globe.americas.fill", c, size: 52); Text(t).font(.headline); Text(s).font(.caption).foregroundColor(.secondary).lineLimit(1) }.frame(maxWidth: .infinity) }
    private func choice(_ i: String, _ c: Color, _ t: String, _ s: String, _ on: Bool) -> some View { HStack { Row(icon: i, color: c, title: t, sub: s); if on { Image(systemName: "checkmark").foregroundColor(.accentColor) } } }
}
