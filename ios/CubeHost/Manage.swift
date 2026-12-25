import SwiftUI
import UniformTypeIdentifiers

struct PluginsView: View {
    @ObservedObject private var pl = Plugins.shared
    @State private var tab = 0
    @State private var q = ""
    @State private var hits: [Hit] = []
    @State private var loading = false
    @State private var importing = false
    var body: some View {
        List {
            Section { Picker("", selection: $tab) { Text("Instalados").tag(0); Text("Buscar").tag(1) }.pickerStyle(.segmented) }
            if tab == 0 { mine } else { find }
        }
        .listStyle(.insetGrouped).navigationTitle("Plugins").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItemGroup(placement: .navigationBarTrailing) { if pl.checking { ProgressView() } else { Button { Task { await pl.check() } } label: { Image(systemName: "arrow.clockwise") }.accessibilityLabel("Buscar actualizaciones") }; Button { importing = true } label: { Image(systemName: "plus") }.accessibilityLabel("Agregar archivo") } }
        .fileImporter(isPresented: $importing, allowedContentTypes: [UTType(filenameExtension: "jar") ?? .data, .data]) { r in
            guard case .success(let u) = r else { return }
            let a = u.startAccessingSecurityScopedResource(); defer { if a { u.stopAccessingSecurityScopedResource() } }
            guard u.pathExtension == "jar" else { Hud.shared.bad("Elige un archivo .jar"); return }
            let d = Paths.plugins.appendingPathComponent(u.lastPathComponent); try? Paths.fm.removeItem(at: d)
            do { try Paths.fm.copyItem(at: u, to: d); pl.reload(); Hud.shared.show("Plugin agregado") } catch { Hud.shared.bad(error.localizedDescription) }
        }
        .onAppear { pl.reload() }
    }
    @ViewBuilder private var mine: some View {
        if !pl.updates.isEmpty { Section("Actualizaciones") { ForEach(pl.updates, id: \.id) { a in HStack { Row(icon: "arrow.down.circle.fill", color: .blue, title: a.name, sub: a.label); if let p = pl.progress[a.id] { ProgressView(value: p).frame(width: 60) } else { Button("Actualizar") { Task { do { try await pl.install(a, project: pl.installed[a.id]?.project) } catch { Hud.shared.bad(error.localizedDescription) } } }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold()) } } } } }
        Section { ForEach(pl.jars) { j in
            HStack { Row(icon: "puzzlepiece.extension.fill", color: j.on ? .teal : .gray, title: j.name, sub: [pl.installed.values.first { $0.file == j.url.lastPathComponent }?.label, bytes(j.size)].compactMap { $0 }.joined(separator: " · ")); Toggle("", isOn: Binding(get: { j.on }, set: { _ in pl.toggle(j) })).labelsHidden() }
        }.onDelete { i in i.map { pl.jars[$0] }.forEach(pl.delete) }
            if pl.jars.isEmpty { Text("Todavía no hay plugins").foregroundColor(.secondary) }
        } footer: { Text("Los cambios se aplican al reiniciar el servidor.") }
    }
    @ViewBuilder private var find: some View {
        Section { HStack { Image(systemName: "magnifyingglass").foregroundColor(.secondary); TextField("Buscar en Modrinth", text: $q).submitLabel(.search).onSubmit { Task { await search() } }; if loading { ProgressView() } } }
        if hits.isEmpty { Section("Recomendados") { ForEach(GameData.shared.plugins.filter { !["squaremap"].contains($0.id) }) { d in HStack { Row(icon: d.core ? "star.fill" : "puzzlepiece.extension.fill", color: d.core ? .yellow : .teal, title: d.name, sub: d.desc); get(d.id, Plugins.shared.installed[d.id] != nil) { await pl.install(d) } } } } }
        else { Section("Resultados") { ForEach(hits) { h in HStack(spacing: 12) {
            AsyncImage(url: h.icon) { $0.resizable().scaledToFill() } placeholder: { Color(.tertiarySystemFill) }.frame(width: 44, height: 44).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            VStack(alignment: .leading, spacing: 2) { Text(h.title).font(.subheadline.bold()); Text(h.desc).font(.caption).foregroundColor(.secondary).lineLimit(2); Text("\(h.author) · \(h.downloads.formatted(.number.notation(.compactName))) descargas").font(.caption2).foregroundColor(.secondary) }
            Spacer(minLength: 4); get(h.slug, pl.installed[h.slug] != nil) { await pl.install(h) }
        } } } }
    }
    @ViewBuilder private func get(_ id: String, _ has: Bool, _ a: @escaping () async -> Void) -> some View {
        if let p = pl.progress[id] { ProgressView(value: p).frame(width: 60) }
        else if has { Image(systemName: "checkmark.circle.fill").foregroundColor(.green) }
        else { Button("Obtener") { Task { await a() } }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold()) }
    }
    private func search() async { loading = true; defer { loading = false }; do { hits = try await Sources.search(q); if hits.isEmpty { Hud.shared.bad("No se encontró nada") } } catch { Hud.shared.bad(error.localizedDescription) } }
}

struct WorldsView: View {
    @ObservedObject private var w = Worlds.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var importing = false
    @State private var restore: Worlds.Backup?
    @State private var fresh = false
    @State private var share: ShareItem?
    @State private var erase: String?
    var body: some View {
        List {
            Section { Row(icon: "globe.americas.fill", color: .green, title: w.name, sub: w.folders.isEmpty ? "Se crea al encender" : "Mundo actual", value: bytes(w.size))
                Button { Task { await w.backup() } } label: { HStack { Row(icon: "externaldrive.fill.badge.plus", color: .blue, title: w.busy ?? "Respaldar ahora"); if w.busy != nil { ProgressView() } } }.disabled(w.busy != nil)
                Button { importing = true } label: { Row(icon: "square.and.arrow.down.fill", color: .teal, title: "Poner un mundo desde un .zip", sub: "De Java. El actual se guarda aparte") }
                Button { fresh = true } label: { Row(icon: "sparkles", color: .purple, title: "Mundo nuevo", sub: "Normal, plano, amplificado… El actual no se borra") }
                NavigationLink { ConvertView() } label: { Row(icon: "arrow.triangle.2.circlepath", color: .teal, title: "Traer uno de Bedrock") }
            }
            if w.all.count > 1 {
                Section("Tus mundos") { ForEach(w.all, id: \.self) { n in Button { if n != w.name { w.change(to: n) } } label: { HStack { Row(icon: "globe", color: n == w.name ? .green : .gray, title: n, sub: n == w.name ? "En uso" : "Toca para usarlo"); if n == w.name { Image(systemName: "checkmark").foregroundColor(.accentColor) } } }.swipeActions { if n != w.name { Button(role: .destructive) { erase = n } label: { Label("Borrar", systemImage: "trash") } } } } }
            }
            Section("Respaldos automáticos") {
                Picker("Cada", selection: $prefs.c.backupHours) { Text("Apagado").tag(0); ForEach([1, 3, 6, 12, 24], id: \.self) { Text("\($0) h").tag($0) } }
                Picker("Guardar como máximo", selection: $prefs.c.backupKeep) { ForEach([3, 5, 10, 20], id: \.self) { Text("\($0)").tag($0) }; Text("Todos").tag(0) }
            }
            Section("Respaldos") {
                if w.backups.isEmpty { Text("Todavía no hay").foregroundColor(.secondary) }
                ForEach(w.backups) { b in
                    Button { restore = b } label: { Row(icon: "clock.arrow.circlepath", color: .brown, title: b.date.formatted(date: .abbreviated, time: .shortened), sub: b.url.lastPathComponent, value: bytes(b.size)) }
                        .swipeActions { Button(role: .destructive) { try? Paths.fm.removeItem(at: b.url); w.reload() } label: { Label("Borrar", systemImage: "trash") }; Button { share = ShareItem(items: [b.url]) } label: { Label("Compartir", systemImage: "square.and.arrow.up") }.tint(.blue) }
                }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Mundos y respaldos").navigationBarTitleDisplayMode(.inline).sheet(item: $share) { Share(items: $0.items) }
        .confirmationDialog("¿Volver a este respaldo? El mundo actual se guarda aparte.", isPresented: Binding(get: { restore != nil }, set: { if !$0 { restore = nil } }), titleVisibility: .visible) { Button("Restaurar") { if let b = restore { Task { await w.restore(b.url) } } } }
        .confirmationDialog("¿Borrar \"\(erase ?? "")\" para siempre?", isPresented: Binding(get: { erase != nil }, set: { if !$0 { erase = nil } }), titleVisibility: .visible) { Button("Borrar", role: .destructive) { if let n = erase { w.remove(n) } } }
        .sheet(isPresented: $fresh) { NewWorld() }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.zip]) { r in
            guard case .success(let u) = r else { return }
            Task { let a = u.startAccessingSecurityScopedResource(); await w.restore(u); if a { u.stopAccessingSecurityScopedResource() } }
        }
    }
}

struct PropertiesView: View {
    @State private var p = Properties()
    @State private var q = ""
    @State private var changed = false
    private static let names: [(String, String, String, String)] = [
        ("motd", "Nombre del servidor", "Lo que se ve en la lista", "textformat"), ("max-players", "Máximo de jugadores", "", "person.3.fill"), ("difficulty", "Dificultad", "", "flame.fill"), ("gamemode", "Modo de juego al entrar", "", "gamecontroller.fill"),
        ("view-distance", "Distancia de visión", "Bájala si hay lag", "eye.fill"), ("simulation-distance", "Distancia de simulación", "Donde se mueven los mobs", "hare.fill"), ("online-mode", "Solo cuentas originales de Java", "Bedrock entra igual con Floodgate", "checkmark.seal.fill"),
        ("white-list", "Lista blanca", "Solo entran los permitidos", "lock.fill"), ("allow-flight", "Permitir volar", "Evita que saquen a alguien por lag", "wind"), ("hardcore", "Extremo", "Una sola vida", "heart.slash.fill"), ("spawn-protection", "Protección del spawn", "Bloques que nadie rompe sin ser admin", "house.fill"),
        ("server-port", "Puerto de Java", "", "network"), ("level-seed", "Semilla", "Solo para mundos nuevos", "leaf.fill"),
    ]
    private static let options = ["difficulty": ["peaceful", "easy", "normal", "hard"], "gamemode": ["survival", "creative", "adventure", "spectator"]]
    private func b(_ k: String) -> Binding<String> { Binding(get: { p[k] ?? "" }, set: { p[k] = $0; changed = true }) }
    var body: some View {
        List {
            if !p.exists { Section { Empty(icon: "doc.text", title: "Todavía no existe", text: "Se crea la primera vez que enciendes el servidor.") } }
            else {
                if q.isEmpty { Section("Lo más usado") { ForEach(Self.names, id: \.0) { n in field(n.0, n.1, n.2, n.3) } } }
                Section("Todas") { ForEach(p.all.filter { a in !Self.names.contains { $0.0 == a.0 } && (q.isEmpty || a.0.contains(q.lowercased())) }, id: \.0) { a in field(a.0, a.0, "", nil) } }
            }
        }
        .listStyle(.insetGrouped).searchable(text: $q, prompt: "Buscar").navigationTitle("Propiedades").navigationBarTitleDisplayMode(.inline)
        .toolbar { Button("Guardar") { p.save(); changed = false; hideKeyboard(); Haptic.ok(); Hud.shared.show(Server.shared.active ? "Se aplica al reiniciar" : "Guardado") }.disabled(!changed) }
    }
    @ViewBuilder private func field(_ k: String, _ t: String, _ d: String, _ i: String?) -> some View {
        let v = p[k] ?? ""
        HStack(spacing: 12) {
            if let i = i { Badge(i, .gray) }
            VStack(alignment: .leading, spacing: 1) { Text(t).font(i == nil ? .footnote.monospaced() : .body); if !d.isEmpty { Text(d).font(.footnote).foregroundColor(.secondary) } }
            Spacer(minLength: 8)
            if v == "true" || v == "false" { Toggle("", isOn: Binding(get: { v == "true" }, set: { p[k] = "\($0)"; changed = true })).labelsHidden() }
            else if let o = Self.options[k] { Picker("", selection: Binding(get: { (p[k] ?? "").isEmpty ? (k == "gamemode" ? "survival" : "normal") : p[k]! }, set: { p[k] = $0; changed = true })) { ForEach(o, id: \.self) { Text(["peaceful": "Pacífico", "easy": "Fácil", "normal": "Normal", "hard": "Difícil", "survival": "Supervivencia", "creative": "Creativo", "adventure": "Aventura", "spectator": "Espectador"][$0] ?? $0).tag($0) } }.labelsHidden().pickerStyle(.menu) }
            else { TextField("vacío", text: b(k)).multilineTextAlignment(.trailing).foregroundColor(.secondary).frame(maxWidth: 170).disableAutocorrection(true).textInputAutocapitalization(.never) }
        }
    }
}

struct FilesView: View {
    let dir: URL
    @State private var items: [URL] = []
    @State private var share: ShareItem?
    @State private var importing = false
    private static let text = ["yml", "yaml", "json", "properties", "txt", "log", "toml", "conf", "cfg", "md", "lang", "csv"]
    private func isDir(_ u: URL) -> Bool { (try? u.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false }
    var body: some View {
        List {
            if items.isEmpty { Text("Carpeta vacía").foregroundColor(.secondary) }
            ForEach(items, id: \.self) { u in
                row(u).swipeActions { Button(role: .destructive) { try? Paths.fm.removeItem(at: u); load() } label: { Label("Borrar", systemImage: "trash") }; Button { share = ShareItem(items: [u]) } label: { Label("Compartir", systemImage: "square.and.arrow.up") }.tint(.blue) }
            }
        }
        .listStyle(.insetGrouped).navigationTitle(dir.lastPathComponent == "server" ? "Archivos" : dir.lastPathComponent).navigationBarTitleDisplayMode(.inline)
        .toolbar { Button { importing = true } label: { Image(systemName: "plus") }.accessibilityLabel("Agregar archivo") }
        .sheet(item: $share) { Share(items: $0.items) }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.item]) { r in
            guard case .success(let u) = r else { return }
            let a = u.startAccessingSecurityScopedResource(); defer { if a { u.stopAccessingSecurityScopedResource() } }
            let d = dir.appendingPathComponent(u.lastPathComponent); try? Paths.fm.removeItem(at: d); try? Paths.fm.copyItem(at: u, to: d); load()
        }
        .onAppear(perform: load)
    }
    @ViewBuilder private func row(_ u: URL) -> some View {
        if isDir(u) { NavigationLink { FilesView(dir: u) } label: { Row(icon: "folder.fill", color: .blue, title: u.lastPathComponent) } }
        else if Self.text.contains(u.pathExtension.lowercased()), Paths.size(u) < 700_000 { NavigationLink { TextFileView(url: u) } label: { Row(icon: "doc.text.fill", color: .gray, title: u.lastPathComponent, value: bytes(Paths.size(u))) } }
        else { Row(icon: u.pathExtension == "jar" ? "puzzlepiece.extension.fill" : "doc.fill", color: .gray, title: u.lastPathComponent, value: bytes(Paths.size(u))) }
    }
    private func load() {
        items = ((try? Paths.fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.isDirectoryKey, .fileSizeKey])) ?? []).sorted { isDir($0) != isDir($1) ? isDir($0) : $0.lastPathComponent.lowercased() < $1.lastPathComponent.lowercased() }
    }
}
struct TextFileView: View {
    let url: URL
    @State private var text = ""; @State private var original = ""
    var body: some View {
        TextEditor(text: $text).font(.system(size: 13, design: .monospaced)).disableAutocorrection(true).textInputAutocapitalization(.never).padding(.horizontal, 6)
            .navigationTitle(url.lastPathComponent).navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Guardar") { do { try text.write(to: url, atomically: true, encoding: .utf8); original = text; hideKeyboard(); Haptic.ok(); Hud.shared.show("Guardado") } catch { Hud.shared.bad(error.localizedDescription) } }.disabled(text == original) }
            .onAppear { original = (try? String(contentsOf: url, encoding: .utf8)) ?? ""; text = original }
    }
}

struct NewWorld: View {
    @Environment(\.presentationMode) private var mode
    @State private var name = ""
    @State private var seed = ""
    @State private var type = "minecraft:normal"
    @State private var packs = true
    private let types = [("minecraft:normal", "Normal", "Como siempre", "mountain.2.fill"), ("minecraft:flat", "Plano", "Ideal para construir", "square.fill"), ("minecraft:large_biomes", "Biomas grandes", "Todo queda más lejos", "map.fill"), ("minecraft:amplified", "Amplificado", "Montañas enormes. Pide más al iPhone", "arrow.up.and.down")]
    var body: some View {
        Nav {
            List {
                Section { TextField("Nombre", text: $name).disableAutocorrection(true).textInputAutocapitalization(.never); TextField("Semilla (opcional)", text: $seed).disableAutocorrection(true).textInputAutocapitalization(.never) }
                Section("Tipo") { ForEach(types, id: \.0) { t in Button { type = t.0; Haptic.tap() } label: { HStack { Row(icon: t.3, color: .green, title: t.1, sub: t.2); if type == t.0 { Image(systemName: "checkmark").foregroundColor(.accentColor) } } } } }
                if !Extras.shared.datapacks.isEmpty { Section { Toggle("Con los mismos terrenos del mundo actual", isOn: $packs) } }
            }
            .navigationTitle("Mundo nuevo").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { mode.wrappedValue.dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Crear") { Worlds.shared.create(name, seed: seed, type: type, packs: packs); mode.wrappedValue.dismiss() } }
            }
        }
    }
}
