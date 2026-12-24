import SwiftUI

/// Skins de los de Bedrock: se ven tal cual (con ropa y accesorios) gracias a una extensión propia para Geyser.
@MainActor final class Skins: ObservableObject {
    static let shared = Skins()
    struct Info: Identifiable { let name, xuid, arm: String; let persona: Bool; let pieces, width, height: Int; let cape, animated: Bool; let time: Double; let image: UIImage?; var id: String { xuid + name } }
    @Published private(set) var list: [Info] = []
    @Published private(set) var busy = false
    private var faces: [String: UIImage] = [:]
    private static var ext: URL { Paths.geyser.appendingPathComponent("extensions/cubehost-skins.jar") }
    private static var data: URL { Paths.geyser.appendingPathComponent("extensions/cubehostskins") }
    static var relay: Bool { Paths.exists(ext) }
    static var restorer: Bool { ["bedrockskinrestorer", "bedrock-skin-restorer", "bedrock_skin_restorer"].contains { Plugins.has($0) } }
    static var changer: Bool { Plugins.has("skinsrestorer") }
    init() { reload() }

    /// Pone o quita la extensión antes de encender.
    static func sync() -> String? {
        guard Paths.exists(Paths.plugins.appendingPathComponent("Geyser-Spigot.jar")) else { return nil }
        let mode = Prefs.shared.c.skinRelay
        if mode == "off" { try? Paths.fm.removeItem(at: ext); return nil }
        let src = Paths.natives.appendingPathComponent("cubehost-skins.jar")
        guard let new = try? Data(contentsOf: src) else { return nil }
        write(mode)
        fixConfig()
        if (try? Data(contentsOf: ext)) == new { return nil }
        try? Paths.fm.createDirectory(at: ext.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? new.write(to: ext)
        return "Skins con accesorios: extensión instalada en Geyser"
    }
    private static func write(_ mode: String) {
        try? Paths.fm.createDirectory(at: data, withIntermediateDirectories: true)
        try? "# Lo maneja la app CubeHost\nmode=\(mode)\n".write(to: data.appendingPathComponent("config.properties"), atomically: true, encoding: .utf8)
    }
    private static func fixConfig() {
        guard restorer, let d = (try? Paths.fm.contentsOfDirectory(at: Paths.plugins, includingPropertiesForKeys: nil))?.first(where: { $0.lastPathComponent.has("bedrock.*skin") && $0.pathExtension != "jar" }) else { return }
        for (k, v) in [("fetch-retries", "5"), ("fetch-on-join", "true"), ("fetch-on-join-delay-ticks", "60"), ("fetch-on-character-refresh", "true"), ("manual-fetch", "true"), ("compatibility-mode.skins-restorer", "\(changer)")] { Yaml.set(d.appendingPathComponent("config.yml"), k, v) }
    }
    func mode(_ m: String) {
        let before = Prefs.shared.c.skinRelay
        Prefs.shared.c.skinRelay = m
        if Self.relay { Self.write(m) }
        Hud.shared.show(!Server.shared.active ? "Listo" : m == "off" || before == "off" || !Self.relay ? "Se aplica al reiniciar" : "Listo, ya se aplicó")
    }

    func reload() {
        let dir = Self.data.appendingPathComponent("skins")
        list = ((try? Paths.fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []).filter { $0.pathExtension == "json" }.compactMap { f in
            guard let o = (try? JSONSerialization.jsonObject(with: Data(contentsOf: f))) as? [String: Any] else { return nil }
            func n(_ k: String) -> Int { (o[k] as? NSNumber)?.intValue ?? 0 }
            func b(_ k: String) -> Bool { o[k] as? Bool ?? false }
            return Info(name: o["name"] as? String ?? "", xuid: "\(o["xuid"] ?? "")", arm: o["arm"] as? String ?? "wide", persona: b("persona"), pieces: n("pieces"), width: n("width"), height: n("height"), cape: b("cape"), animated: b("animated"), time: (o["time"] as? NSNumber)?.doubleValue ?? 0, image: UIImage(contentsOfFile: f.deletingPathExtension().appendingPathExtension("png").path))
        }.sorted { $0.time > $1.time }
        faces = [:]
        for i in list where !i.persona { if let f = Self.face(i.image) { faces[i.name.lowercased()] = f } }
    }
    func face(_ name: String) -> UIImage? { faces[name.replacingOccurrences(of: ".", with: "").lowercased()] }
    func of(_ name: String) -> Info? { list.first { $0.name.lowercased() == name.replacingOccurrences(of: ".", with: "").lowercased() || $0.name.lowercased() == name.lowercased() } }
    /// La cara está siempre en el mismo lugar de la imagen.
    private static func face(_ i: UIImage?) -> UIImage? {
        guard let g = i?.cgImage, g.width >= 64, g.width == g.height || g.width == g.height * 2 else { return nil }
        let k = g.width / 64
        guard let a = g.cropping(to: CGRect(x: 8 * k, y: 8 * k, width: 8 * k, height: 8 * k)) else { return nil }
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64), format: f).image { c in
            c.cgContext.interpolationQuality = .none
            UIImage(cgImage: a).draw(in: CGRect(x: 0, y: 0, width: 64, height: 64))
            if let h = g.cropping(to: CGRect(x: 40 * k, y: 8 * k, width: 8 * k, height: 8 * k)) { UIImage(cgImage: h).draw(in: CGRect(x: 0, y: 0, width: 64, height: 64)) }
        }
    }

    func refresh(_ n: String, quiet: Bool = false) {
        let s = Server.shared, bed = n.hasPrefix(".") || n.hasPrefix("*")
        guard s.online else { if !quiet { s.run([]) }; return }
        var did = false
        if bed, Self.relay, !s.remote { did = Paths.fm.createFile(atPath: Self.data.appendingPathComponent("refresh").path, contents: Data()) }
        if bed, Self.restorer { s.send("execute as \(n) run bedrockskin", echo: !quiet); did = true }
        if Self.changer { s.send(bed ? "sr applyskin \(n)" : "skin update \(n)", echo: !quiet); did = true }
        if quiet { return }
        if did { Hud.shared.show("Recargando la skin de \(n)", "tshirt.fill") } else { s.run("kick \(n) Recargando tu skin: vuelve a entrar", "Que vuelva a entrar") }
    }
    func set(_ n: String, _ from: String) {
        guard Self.changer || Server.shared.remote else { Hud.shared.bad("Instala SkinsRestorer primero"); return }
        Server.shared.run("skin set \(from.trimmed) \(n)", "Poniendo la skin")
    }
    func fix(changer: Bool) async {
        busy = true; defer { busy = false }
        for id in ["bedrockskins"] + (changer ? ["skinsrestorer"] : []) {
            if id == "bedrockskins" ? Self.restorer : Self.changer { continue }
            if let d = GameData.shared.plugins.first(where: { $0.id == id }) { await Plugins.shared.install(d) }
        }
        if Prefs.shared.c.skinRelay == "off" { Prefs.shared.c.skinRelay = "all" }
        Prefs.shared.c.skinOnJoin = true
        if !Server.shared.active { _ = Self.sync() }
        objectWillChange.send()
        Hud.shared.show(Server.shared.active ? "Reinicia el servidor para terminar" : "Skins listas")
    }
}

struct SkinsView: View {
    @ObservedObject private var k = Skins.shared
    @ObservedObject private var s = Server.shared
    @ObservedObject private var pl = Plugins.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var changer = true
    private var checks: [(String, String, Bool)] {
        [("Geyser y Floodgate", "Dejan entrar a Bedrock y traen sus skins", Plugins.has("geyser") && Plugins.has("floodgate")), ("Skins con accesorios", prefs.c.skinRelay == "off" ? "Apagado" : Skins.relay ? "Instalada" : "Se instala al encender", prefs.c.skinRelay != "off"),
         ("Arreglo de skins", "La vuelve a pedir si no cargó", Skins.restorer), ("SkinsRestorer (opcional)", "Para poner la skin que quieras", Skins.changer)]
    }
    var body: some View {
        List {
            Section("Skins de Bedrock") {
                ForEach([("all", "Todas tal cual", "Con ropa, capas y accesorios", "tshirt.fill"), ("persona", "Solo las del Creador", "Las demás como lo hace Geyser", "person.crop.square.fill"), ("off", "Apagado", "Como lo hace Geyser", "xmark")], id: \.0) { m in
                    Button { k.mode(m.0) } label: { HStack { Row(icon: m.3, color: m.0 == "off" ? .gray : .pink, title: m.1, sub: m.2); if prefs.c.skinRelay == m.0 { Image(systemName: "checkmark").foregroundColor(.accentColor) } } }
                }
                Toggle(isOn: $prefs.c.skinOnJoin) { Row(icon: "arrow.clockwise", color: .blue, title: "Recargar al entrar", sub: "Por si cambió de skin") }
            }
            Section("Estado") {
                ForEach(checks, id: \.0) { c in HStack { Image(systemName: c.2 ? "checkmark.circle.fill" : "circle.dashed").foregroundColor(c.2 ? .green : .secondary).font(.title3); VStack(alignment: .leading) { Text(c.0); Text(c.1).font(.footnote).foregroundColor(.secondary) } } }
                Toggle("Instalar también SkinsRestorer", isOn: $changer)
                Big(k.busy ? "Instalando…" : "Arreglar skins", "wand.and.stars", .pink, busy: k.busy) { Task { await k.fix(changer: changer) } }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            }
            if s.online, !s.players.isEmpty { Section("Recargar") { ForEach(s.players) { p in Button { k.refresh(p.name) } label: { HStack(spacing: 13) { Avatar(name: p.name, size: 36); Text(p.name).foregroundColor(.primary); Spacer(); Image(systemName: "arrow.clockwise") } } } } }
            Section("Skins que han entrado") {
                if k.list.isEmpty { Text("Aquí salen las de tus amigos de Bedrock cuando entren.").foregroundColor(.secondary) }
                ForEach(k.list) { i in HStack(spacing: 14) {
                    Group { if let g = i.image { Image(uiImage: g).interpolation(.none).resizable().scaledToFit() } else { Image(systemName: "person.fill") } }.frame(width: 64, height: 64).background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) { Text(i.name).font(.headline); Text([i.persona ? "Del Creador, \(i.pieces) piezas" : "Clásica", i.cape ? "con capa" : nil, i.animated ? "animada" : nil].compactMap { $0 }.joined(separator: " · ")).font(.footnote).foregroundColor(.secondary); Text("\(i.width)×\(i.height) · brazos \(i.arm == "slim" ? "delgados" : "normales")").font(.caption).foregroundColor(.secondary) }
                } }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Skins").navigationBarTitleDisplayMode(.inline).onAppear { k.reload() }.refreshable { k.reload() }
    }
}

/// Lo de skins dentro de la ficha de un jugador.
struct PlayerSkin: View {
    let name: String
    @ObservedObject private var k = Skins.shared
    @State private var from = ""
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            if let i = k.of(name), let g = i.image { Image(uiImage: g).interpolation(.none).resizable().scaledToFit().frame(maxWidth: .infinity, maxHeight: 170) }
            Rounds { Round("Recargar skin", "arrow.clockwise", .blue) { k.refresh(name) }; Round("Quitar la puesta", "arrow.uturn.backward", .gray) { Server.shared.run("skin clear \(name)", "Vuelve a la suya") } }
            Text("Ponerle otra skin").font(.subheadline.bold())
            HStack { TextField("Nombre de Java o link .png", text: $from).textFieldStyle(.roundedBorder).disableAutocorrection(true).textInputAutocapitalization(.never); Button("Poner") { hideKeyboard(); k.set(name, from) }.buttonStyle(.borderedProminent).disabled(from.trimmed.isEmpty) }
            if !Skins.changer, !Server.shared.remote { Text("Necesita SkinsRestorer: instálalo en Herramientas → Skins.").font(.footnote).foregroundColor(.secondary) }
        }
        .onAppear { k.reload() }
    }
}
