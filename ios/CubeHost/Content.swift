import SwiftUI
import UniformTypeIdentifiers
import WebKit

/// Terrenos, texturas de Bedrock y lo que se baja de las webs.
@MainActor final class Extras: ObservableObject {
    static let shared = Extras()
    struct Pack: Identifiable, Hashable { let url: URL; let size: Int64; var id: String { url.path }; var name: String { url.deletingPathExtension().lastPathComponent } }
    enum Kind: String { case plugin = "Plugin", java = "Mundo de Java", bedrock = "Mundo de Bedrock", datapack = "Terreno o datapack", pack = "Texturas de Bedrock", addon = "Addon de Bedrock", image = "Imagen", other = "Archivo" }
    @Published private(set) var datapacks: [Pack] = []
    @Published private(set) var packs: [Pack] = []
    @Published var busy: String?
    init() { reload() }
    private var dataDir: URL { Paths.world.appendingPathComponent("datapacks") }
    private var packDir: URL { Paths.geyser.appendingPathComponent("packs") }

    func reload() {
        func look(_ d: URL, _ e: [String]) -> [Pack] { ((try? Paths.fm.contentsOfDirectory(at: d, includingPropertiesForKeys: nil)) ?? []).filter { e.contains($0.pathExtension.lowercased()) || $0.hasDirectoryPath && e.contains("zip") }.map { Pack(url: $0, size: Paths.size($0)) }.sorted { $0.name.lowercased() < $1.name.lowercased() } }
        datapacks = look(dataDir, ["zip"]); packs = look(packDir, ["mcpack", "zip"])
    }
    func has(_ slug: String) -> Bool { let k = slug.components(separatedBy: "-")[0].lowercased(); return datapacks.contains { $0.name.lowercased().contains(k) } }
    func delete(_ p: Pack) { try? Paths.fm.removeItem(at: p.url); reload() }
    private var later: String { Server.shared.active ? "Se aplica al reiniciar" : "Se activa al encender" }

    func search(_ q: String) async throws -> [Hit] {
        guard let o = try await Net.json("https://api.modrinth.com/v2/search?query=\(Net.enc(q))&limit=30&index=\(q.isEmpty ? "downloads" : "relevance")&facets=\(Net.enc("[[\"project_type:datapack\"]]"))") as? [String: Any], let hs = o["hits"] as? [[String: Any]] else { return [] }
        return hs.map { h in func s(_ k: String) -> String { h[k] as? String ?? "" }; return Hit(id: s("project_id"), slug: s("slug"), title: s("title"), desc: s("description"), author: s("author"), downloads: h["downloads"] as? Int ?? 0, icon: URL(string: s("icon_url"))) }
    }
    func terrain(_ slug: String, _ name: String) async {
        guard busy == nil else { return }
        busy = slug; defer { busy = nil }
        do {
            let base = "https://api.modrinth.com/v2/project/\(Net.enc(slug))/version?loaders=%5B%22datapack%22%5D"
            var a = try await Net.json(base + "&game_versions=%5B%22\(Mc.version)%22%5D") as? [[String: Any]] ?? [], exact = true
            if a.isEmpty { exact = false; a = try await Net.json(base) as? [[String: Any]] ?? [] }
            guard let v = a.first(where: { $0["version_type"] as? String == "release" }) ?? a.first, let fs = v["files"] as? [[String: Any]], let f = fs.first(where: { $0["primary"] as? Bool == true }) ?? fs.first,
                  let us = f["url"] as? String, let u = URL(string: us), let n = f["filename"] as? String else { throw Fail("\(name) no tiene versión de datapack") }
            try Paths.fm.createDirectory(at: dataDir, withIntermediateDirectories: true)
            let k = slug.components(separatedBy: "-")[0].lowercased()
            for p in datapacks where p.name.lowercased().hasPrefix(k) { try? Paths.fm.removeItem(at: p.url) }
            try await Net.download(Artifact(id: slug, name: name, key: "", label: "", url: u, file: n, sha256: nil, sha512: (f["hashes"] as? [String: String])?["sha512"]), to: dataDir.appendingPathComponent(URL(fileURLWithPath: n).lastPathComponent)) { _ in }
            reload()
            if exact { Hud.shared.show("\(name): \(later.lowercased())") } else { Hud.shared.bad("\(name) no tiene versión para \(Mc.version): puede fallar") }
        } catch { Hud.shared.bad(error.localizedDescription) }
    }

    static func kind(_ u: URL) -> Kind {
        switch u.pathExtension.lowercased() {
        case "jar": return .plugin
        case "mcworld": return .bedrock
        case "mcaddon": return .addon
        case "mcpack": return .pack
        case "png", "jpg", "jpeg": return .image
        case "zip":
            let n = Zip.names(u), level = n.contains { $0 == "level.dat" || $0.hasSuffix("/level.dat") }
            if level { return n.contains { $0.contains("db/") } ? .bedrock : .java }
            if n.contains(where: { $0.hasSuffix("pack.mcmeta") }), n.contains(where: { $0.contains("data/") }) { return .datapack }
            if n.contains(where: { $0.hasSuffix("manifest.json") }) { return .pack }
            return n.contains("plugin.yml") || n.contains("paper-plugin.yml") ? .plugin : .other
        default: return .other
        }
    }
    /// Pone cada archivo donde va y dice qué hizo.
    func install(_ u: URL) async {
        busy = "instalar"; defer { busy = nil; reload() }
        func put(_ d: URL, _ n: String) throws { try Paths.fm.createDirectory(at: d, withIntermediateDirectories: true); let t = d.appendingPathComponent(n); try? Paths.fm.removeItem(at: t); try Paths.fm.copyItem(at: u, to: t) }
        let n = u.lastPathComponent
        do {
            switch Self.kind(u) {
            case .plugin: try put(Paths.plugins, n.hasSuffix(".jar") ? n : n + ".jar"); Plugins.shared.reload(); Hud.shared.show("Plugin puesto. \(later)")
            case .datapack: try put(dataDir, n); Hud.shared.show("Terreno puesto. \(later)")
            case .pack: try put(packDir, u.deletingPathExtension().lastPathComponent + ".mcpack"); Hud.shared.show("Texturas listas. \(later)")
            case .addon: try await addon(u)
            case .java: await Worlds.shared.restore(u)
            case .bedrock:
                Hud.shared.show("Convirtiendo a Java…", "arrow.triangle.2.circlepath", .blue)
                await Converter.shared.prepare()
                guard let f = Converter.shared.forServer else { throw Fail(Converter.shared.problem ?? "El convertidor no está listo") }
                if await Converter.shared.convert(u, to: f) { Hud.shared.show("Listo. Está en Convertidor, toca \"Usar aquí\"") } else { throw Fail(Converter.shared.problem ?? "No se pudo convertir") }
            case .image, .other: try put(Paths.dir("descargas"), n); Hud.shared.show("Guardado en Archivos → descargas")
            }
        } catch { Hud.shared.bad(error.localizedDescription) }
    }
    /// De un .mcaddon solo sirven las texturas: los comportamientos no funcionan en un servidor de Java.
    private func addon(_ u: URL) async throws {
        let tmp = Paths.tmp.appendingPathComponent("addon"), dst = packDir
        let (ok, no): (Int, Int) = try await Task.detached {
            try? Paths.fm.removeItem(at: tmp); defer { try? Paths.fm.removeItem(at: tmp) }
            try Zip.unpack(u, to: tmp)
            try Paths.fm.createDirectory(at: dst, withIntermediateDirectories: true)
            // Algunos traen .mcpack por dentro
            for f in (try? Paths.fm.contentsOfDirectory(at: tmp, includingPropertiesForKeys: nil)) ?? [] where f.pathExtension == "mcpack" { try? Zip.unpack(f, to: tmp.appendingPathComponent(f.deletingPathExtension().lastPathComponent)) }
            var a = 0, b = 0
            guard let e = Paths.fm.enumerator(at: tmp, includingPropertiesForKeys: nil) else { return (0, 0) }
            for case let m as URL in e where m.lastPathComponent == "manifest.json" {
                let o = (try? JSONSerialization.jsonObject(with: Data(contentsOf: m))) as? [String: Any], r = (o?["modules"] as? [[String: Any]] ?? []).contains { $0["type"] as? String == "resources" }
                if !r { b += 1; continue }
                let f = m.deletingLastPathComponent(); try Zip.packContents(f, to: dst.appendingPathComponent(f.lastPathComponent + ".mcpack")); a += 1
            }
            return (a, b)
        }.value
        if ok > 0 { Hud.shared.show("\(ok) de texturas. \(later)") } else { throw Fail(no > 0 ? "Ese addon solo trae comportamientos: no sirven en un servidor de Java." : "Ese addon no trae nada que instalar.") }
    }

    // MARK: Semilla

    private func seedFile() -> URL { Paths.root.appendingPathComponent("semilla-\(Paths.world.lastPathComponent).txt") }
    func seed() async -> String {
        if Server.shared.online, let m = (await Server.shared.ask("seed", timeout: 3)).joined(separator: " ").match("\\[(-?\\d+)]") { try? m[1].write(to: seedFile(), atomically: true, encoding: .utf8); return m[1] }
        if let s = try? String(contentsOf: seedFile(), encoding: .utf8), !s.trimmed.isEmpty { return s.trimmed }
        return Properties()["level-seed"] ?? ""
    }
    func expand(_ s: String) async -> String {
        var u = s.trimmed; if !u.contains("://") { u = "https://" + u }
        if u.contains("{seed}") { u = u.replacingOccurrences(of: "{seed}", with: await seed()) }
        for (k, v) in [("{ip}", Phone.ip ?? "127.0.0.1"), ("{port}", Properties()["server-port"] ?? "25565"), ("{bedrockport}", "\(Prefs.shared.c.bedrockPort)"), ("{version}", Mc.version), ("{world}", Paths.world.lastPathComponent)] { u = u.replacingOccurrences(of: k, with: v) }
        return u
    }
}

struct ExtrasView: View {
    @ObservedObject private var x = Extras.shared
    @State private var tab = 0
    @State private var q = ""
    @State private var hits: [Hit] = []
    @State private var loading = false
    @State private var importing = false
    var body: some View {
        List {
            Section { Picker("", selection: $tab) { Text("Terrenos").tag(0); Text("Texturas").tag(1) }.pickerStyle(.segmented) }
            if tab == 0 { terrains } else { textures }
        }
        .listStyle(.insetGrouped).navigationTitle("Terrenos y texturas").navigationBarTitleDisplayMode(.inline).onAppear { x.reload() }
        .toolbar { if x.busy == "instalar" { ProgressView() } else { Button { importing = true } label: { Image(systemName: "plus") }.accessibilityLabel("Agregar archivo") } }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.zip, UTType(filenameExtension: "mcpack") ?? .data, UTType(filenameExtension: "mcaddon") ?? .data, .data]) { r in
            guard case .success(let u) = r else { return }
            Task { let a = u.startAccessingSecurityScopedResource(); await x.install(u); if a { u.stopAccessingSecurityScopedResource() } }
        }
    }
    private func get(_ slug: String, _ name: String) -> some View {
        Group { if x.busy == slug { ProgressView() } else if x.has(slug) { Image(systemName: "checkmark.circle.fill").foregroundColor(.green) } else { Button("Obtener") { Task { await x.terrain(slug, name) } }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold()).disabled(x.busy != nil) } }
    }
    @ViewBuilder private var terrains: some View {
        if !x.datapacks.isEmpty { Section { ForEach(x.datapacks) { p in Row(icon: "mountain.2.fill", color: .green, title: p.name, value: bytes(p.size)) }.onDelete { i in i.map { x.datapacks[$0] }.forEach(x.delete) } } header: { Text("En \"\(Paths.world.lastPathComponent)\"") } footer: { Text("Un terreno solo cambia las zonas que nadie ha explorado. Para verlo completo, crea un mundo nuevo.") } }
        Section { HStack { Image(systemName: "magnifyingglass").foregroundColor(.secondary); TextField("Buscar en Modrinth", text: $q).submitLabel(.search).onSubmit { Task { loading = true; defer { loading = false }; do { hits = try await x.search(q) } catch { Hud.shared.bad(error.localizedDescription) } } }; if loading { ProgressView() } } }
        if hits.isEmpty { Section("Recomendados") { ForEach(GameData.shared.terrains) { t in HStack { Row(icon: t.icon, color: t.worldgen ? .green : .orange, title: t.name, sub: t.desc); get(t.slug, t.name) } } } }
        else { Section("Resultados") { ForEach(hits) { h in HStack(spacing: 12) {
            AsyncImage(url: h.icon) { $0.resizable().scaledToFill() } placeholder: { Color(.tertiarySystemFill) }.frame(width: 44, height: 44).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) { Text(h.title).font(.subheadline.bold()); Text(h.desc).font(.caption).foregroundColor(.secondary).lineLimit(2) }; Spacer(minLength: 4); get(h.slug, h.title)
        } } } }
    }
    @ViewBuilder private var textures: some View {
        Section {
            if x.packs.isEmpty { Text("Todavía no hay").foregroundColor(.secondary) }
            ForEach(x.packs) { p in Row(icon: "paintpalette.fill", color: .pink, title: p.name, value: bytes(p.size)) }.onDelete { i in i.map { x.packs[$0] }.forEach(x.delete) }
            Button { importing = true } label: { Row(icon: "plus", color: .blue, title: "Agregar .mcpack o .mcaddon") }
        } header: { Text("Se mandan solas a los de Bedrock") } footer: { Text("Al entrar, el juego les pregunta si quieren descargarlas.") }
        Section { NavigationLink { WebView(title: "MCPEDL", address: "https://mcpedl.com") } label: { Row(icon: "globe", color: .teal, title: "Buscar en MCPEDL", sub: "Lo que bajes se instala solo") } }
    }
}

// MARK: Webs

struct SitesView: View {
    @EnvironmentObject private var prefs: Prefs
    @State private var adding = false
    @State private var name = ""; @State private var url = ""
    private var groups: [String] { ["Tu mundo", "Descargar cosas", "Herramientas"] }
    var body: some View {
        List {
            Section {
                ForEach(prefs.c.sites) { s in row(s) }.onDelete { prefs.c.sites.remove(atOffsets: $0) }
                Button { adding = true } label: { Row(icon: "plus", color: .blue, title: "Agregar una web") }
            } header: { Text("Mis webs") } footer: { Text("En la dirección puedes usar {seed}, {ip}, {port}, {version} y {world}.") }
            ForEach(groups, id: \.self) { g in Section(g) { ForEach(GameData.shared.sites.filter { $0.group == g && ($0.id != "livemap" || Plugins.has("squaremap")) }) { row($0) } } }
        }
        .listStyle(.insetGrouped).navigationTitle("Webs").navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $adding) {
            Nav {
                Form { TextField("Nombre", text: $name); TextField("Dirección", text: $url).keyboardType(.URL).disableAutocorrection(true).textInputAutocapitalization(.never) }
                    .navigationTitle("Agregar una web").navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { adding = false } }
                        ToolbarItem(placement: .confirmationAction) { Button("Agregar") { prefs.c.sites.append(Site(id: UUID().uuidString, name: name.trimmed, url: url.trimmed, desc: "", icon: "link", group: "Mis webs")); name = ""; url = ""; adding = false }.disabled(name.trimmed.isEmpty || url.trimmed.isEmpty) } }
            }
            .half()
        }
    }
    private func row(_ s: Site) -> some View { NavigationLink { WebView(title: s.name, address: s.url) } label: { Row(icon: s.icon, color: s.group == "Tu mundo" ? .green : s.group == "Herramientas" ? .indigo : s.group == "Mis webs" ? .blue : .orange, title: s.name, sub: s.desc) } }
}

/// Navegador dentro de la app: lo que se descarga se reconoce y se instala solo.
@MainActor final class WebModel: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate, WKDownloadDelegate {
    let web: WKWebView
    @Published var progress = 0.0
    @Published var loading = false
    @Published var back = false
    @Published var file: URL?
    @Published var downloading = false
    private var watch: [NSKeyValueObservation] = []
    private var dest: URL?
    override init() {
        web = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())
        super.init()
        web.navigationDelegate = self; web.uiDelegate = self; web.allowsBackForwardNavigationGestures = true
        watch = [web.observe(\.estimatedProgress) { [weak self] w, _ in Task { @MainActor in self?.progress = w.estimatedProgress } }, web.observe(\.isLoading) { [weak self] w, _ in Task { @MainActor in self?.loading = w.isLoading } }, web.observe(\.canGoBack) { [weak self] w, _ in Task { @MainActor in self?.back = w.canGoBack } }]
    }
    private static let files = ["jar", "zip", "mcpack", "mcaddon", "mcworld", "png"]
    func webView(_ w: WKWebView, decidePolicyFor r: WKNavigationResponse, decisionHandler d: @escaping (WKNavigationResponsePolicy) -> Void) {
        let disp = (r.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition") ?? ""
        d(!r.canShowMIMEType || disp.lowercased().hasPrefix("attachment") || (r.isForMainFrame && Self.files.dropLast().contains(r.response.url?.pathExtension.lowercased() ?? "")) ? .download : .allow)
    }
    func webView(_ w: WKWebView, navigationResponse: WKNavigationResponse, didBecome d: WKDownload) { d.delegate = self }
    func webView(_ w: WKWebView, navigationAction: WKNavigationAction, didBecome d: WKDownload) { d.delegate = self }
    // Los enlaces que abren otra pestaña se abren aquí mismo
    func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration, for a: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? { if a.targetFrame == nil { w.load(a.request) }; return nil }
    func download(_ d: WKDownload, decideDestinationUsing r: URLResponse, suggestedFilename n: String, completionHandler h: @escaping (URL?) -> Void) {
        let u = Paths.dir("tmp/web").appendingPathComponent(n.replacingOccurrences(of: "/", with: "-")); try? Paths.fm.removeItem(at: u)
        dest = u; downloading = true; Hud.shared.show("Descargando \(n)", "arrow.down.circle.fill", .blue); h(u)
    }
    func downloadDidFinish(_ d: WKDownload) { downloading = false; file = dest }
    func download(_ d: WKDownload, didFailWithError e: Error, resumeData: Data?) { downloading = false; Hud.shared.bad("No se pudo descargar: \(e.localizedDescription)") }
}
struct WebHost: UIViewRepresentable { let web: WKWebView; func makeUIView(context: Context) -> WKWebView { web }; func updateUIView(_ v: WKWebView, context: Context) {} }

struct WebView: View {
    let title: String; let address: String
    @StateObject private var m = WebModel()
    @State private var ready = false
    var body: some View {
        WebHost(web: m.web).ignoresSafeArea(edges: .bottom)
            .overlay(alignment: .top) { if m.loading { ProgressView(value: m.progress).progressViewStyle(.linear) } }
            .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItemGroup(placement: .navigationBarTrailing) {
                if m.downloading { ProgressView() }
                Button { m.web.goBack() } label: { Image(systemName: "chevron.backward.circle") }.disabled(!m.back).accessibilityLabel("Página anterior")
                Button { m.web.reload() } label: { Image(systemName: "arrow.clockwise") }.accessibilityLabel("Recargar")
            } }
            .task {
                guard !ready else { return }; ready = true
                if address.contains("seedmapview") { UIPasteboard.general.string = await Extras.shared.seed(); Hud.shared.show("Semilla copiada", "doc.on.doc.fill", .blue) }
                if let u = URL(string: await Extras.shared.expand(address)) { m.web.load(URLRequest(url: u)) } else { Hud.shared.bad("La dirección no es válida") }
            }
            .confirmationDialog(m.file.map { "\($0.lastPathComponent)\n\(Extras.kind($0).rawValue)" } ?? "", isPresented: Binding(get: { m.file != nil }, set: { if !$0 { m.file = nil } }), titleVisibility: .visible) { Button("Instalar en el servidor") { if let f = m.file { Task { await Extras.shared.install(f) } } } }
    }
}
