import SwiftUI

/// Lo que el servidor hace solo: bienvenida, regalo al entrar, limpieza, anuncios, guardado y reinicio.
@MainActor final class Auto {
    static let shared = Auto()
    private var clean = Date(), news = Date(), save = Date(), start = Date()
    private var warned = Set<Int>(), warnedClean = false, turn = 0
    private var p: AutoPlan { Prefs.shared.c.auto }

    func reset(started: Bool) {
        clean = Date(); news = Date(); save = Date(); start = Date(); warned = []; warnedClean = false
        if started { for c in p.onStart where !c.trimmed.isEmpty { Server.shared.send(c.trimmed) } }
    }
    /// "&6" → color dorado, como en los plugins.
    static func paint(_ s: String) -> String { s.replacing(rx: "&([0-9a-fk-or])", with: "§$1") }
    static func raw(_ s: String) -> String { "[\"\",{\"text\":\"\(paint(s).replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\""))\"}]" }
    private func say(_ s: String, to: String = "@a") { Server.shared.send("tellraw \(to) \(Self.raw(s))", echo: false) }

    func joined(_ n: String) {
        let a = p
        guard a.welcome || a.kit || !a.onJoin.isEmpty else { return }
        Task {
            // Se espera a que termine de cargar para que sí lo vea
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            guard Server.shared.players.contains(where: { $0.name == n }) else { return }
            if a.welcome { say(a.welcomeText.replacingOccurrences(of: "{jugador}", with: n.replacingOccurrences(of: ".", with: "")), to: n) }
            if a.kit, !Prefs.shared.c.auto.given.contains(n), let k = (GameData.shared.kits + Prefs.shared.c.customKits).first(where: { $0.id == a.kitId }) {
                Prefs.shared.c.auto.given.append(n)
                for c in Forge.kit(n, k, clear: false) { Server.shared.send(c, echo: false) }
                Server.shared.system("Regalo de bienvenida (\(k.name)) para \(n)")
            }
            for c in a.onJoin where !c.trimmed.isEmpty { Server.shared.send(c.trimmed.replacingOccurrences(of: "{jugador}", with: n)) }
        }
    }

    func tick() {
        guard Server.shared.online else { return }
        let a = p, now = Date()
        if a.cleanMin > 0 {
            let left = Double(a.cleanMin) * 60 - now.timeIntervalSince(clean)
            if left <= 30, left > 0, !warnedClean { warnedClean = true; say("&eEn 30 segundos se borra lo que esté tirado en el suelo.") }
            if left <= 0 { clean = now; warnedClean = false; Server.shared.send("kill @e[type=item]", echo: false); say("&aSuelo limpio.") }
        }
        if a.saveMin > 0, now.timeIntervalSince(save) >= Double(a.saveMin) * 60 { save = now; Server.shared.send("save-all", echo: false) }
        let n = a.news.filter { !$0.trimmed.isEmpty }
        if a.newsMin > 0, !n.isEmpty, now.timeIntervalSince(news) >= Double(a.newsMin) * 60 { news = now; say(n[turn % n.count]); turn += 1 }
        if a.restartHours > 0, !Server.shared.remote {
            let left = Double(a.restartHours) * 3600 - now.timeIntervalSince(start)
            for (s, t) in [(300, "5 minutos"), (60, "1 minuto"), (10, "10 segundos")] where left <= Double(s) && left > Double(s) - 60 && !warned.contains(s) { warned.insert(s); say("&cEl servidor se reinicia en \(t).") }
            if left <= 0 { start = now; Server.shared.system("Reinicio programado"); Server.shared.restart() }
        }
    }
}

struct AutoView: View {
    @EnvironmentObject private var prefs: Prefs
    private func every(_ t: String, _ i: String, _ c: Color, _ b: Binding<Int>, _ o: [Int], _ u: String, _ s: String) -> some View {
        HStack { Row(icon: i, color: c, title: t, sub: s); Picker(t, selection: b) { Text("Apagado").tag(0); ForEach(o, id: \.self) { Text("Cada \($0) \(u)").tag($0) } }.pickerStyle(.menu).labelsHidden().fixedSize() }
    }
    var body: some View {
        List {
            Section {
                Toggle(isOn: $prefs.c.auto.welcome) { Row(icon: "hand.wave.fill", color: .orange, title: "Saludar al entrar") }
                if prefs.c.auto.welcome { ColorText(title: "Mensaje", text: $prefs.c.auto.welcomeText) }
                Toggle(isOn: $prefs.c.auto.kit) { Row(icon: "gift.fill", color: .pink, title: "Regalo la primera vez", sub: "Se da una sola vez a cada jugador") }
                if prefs.c.auto.kit {
                    Picker("Kit", selection: $prefs.c.auto.kitId) { ForEach(GameData.shared.kits + prefs.c.customKits) { Text($0.name).tag($0.id) } }
                    if !prefs.c.auto.given.isEmpty { Button("Volver a darlo a todos (\(prefs.c.auto.given.count) ya lo tienen)") { prefs.c.auto.given = []; Hud.shared.show("Se da otra vez al entrar") } }
                }
            } header: { Text("Cuando alguien entra") } footer: { Text("Usa {jugador} para poner su nombre.") }
            Section("Cada cierto tiempo") {
                every("Limpiar el suelo", "trash.fill", .gray, $prefs.c.auto.cleanMin, [5, 10, 15, 30, 60], "min", "Quita objetos tirados. Avisa 30 s antes")
                every("Guardar el mundo", "square.and.arrow.down.fill", .green, $prefs.c.auto.saveMin, [5, 10, 15, 30], "min", "Además del guardado normal")
                every("Reiniciar", "arrow.clockwise", .blue, $prefs.c.auto.restartHours, [3, 6, 12, 24], "h", "Libera RAM. Avisa 5 min antes")
            }
            Section("Anuncios") {
                every("Mandar anuncios", "megaphone.fill", .purple, $prefs.c.auto.newsMin, [5, 10, 15, 30, 60], "min", "Salen por turnos en el chat")
                Lines(items: $prefs.c.auto.news, hint: "Nuevo anuncio", colors: true)
            }
            Section { Lines(items: $prefs.c.auto.onStart, hint: "Comando al encender", colors: false) } header: { Text("Comandos al encender") } footer: { Text("Por ejemplo: gamerule players_sleeping_percentage 1") }
            Section { Lines(items: $prefs.c.auto.onJoin, hint: "Comando al entrar alguien", colors: false) } header: { Text("Comandos al entrar alguien") } footer: { Text("Por ejemplo: effect give {jugador} regeneration 10 1") }
        }
        .listStyle(.insetGrouped).navigationTitle("Automático").navigationBarTitleDisplayMode(.inline)
    }
}

/// Lista de textos que se puede ampliar y borrar.
struct Lines: View {
    @Binding var items: [String]
    let hint: String; let colors: Bool
    @State private var new = ""
    var body: some View {
        ForEach(items, id: \.self) { t in if colors { Text(Paint.show(t)) } else { Text(t).font(.footnote.monospaced()) } }.onDelete { items.remove(atOffsets: $0) }
        HStack {
            TextField(hint, text: $new).disableAutocorrection(!colors).textInputAutocapitalization(colors ? .sentences : .never).onSubmit(add)
            Button(action: add) { Image(systemName: "plus.circle.fill").font(.title3) }.disabled(new.trimmed.isEmpty).buttonStyle(.borderless).accessibilityLabel("Agregar")
        }
    }
    private func add() { let t = new.trimmed; guard !t.isEmpty, !items.contains(t) else { return }; items.append(t); new = ""; Haptic.tap() }
}

/// Colores de Minecraft (&6, &l…) para ver el texto como sale en el juego.
enum Paint {
    static let colors: [(String, String, Color)] = [("f", "Blanco", .primary), ("6", "Dorado", Color(red: 1, green: 0.67, blue: 0)), ("e", "Amarillo", Color(red: 0.95, green: 0.85, blue: 0.2)), ("a", "Verde", Color(red: 0.33, green: 0.85, blue: 0.33)), ("b", "Celeste", Color(red: 0.2, green: 0.8, blue: 0.9)), ("9", "Azul", Color(red: 0.35, green: 0.4, blue: 1)),
                                                       ("d", "Rosa", Color(red: 1, green: 0.35, blue: 1)), ("5", "Morado", Color(red: 0.67, green: 0, blue: 0.67)), ("c", "Rojo", Color(red: 1, green: 0.33, blue: 0.33)), ("4", "Rojo oscuro", Color(red: 0.67, green: 0, blue: 0)), ("7", "Gris", .gray), ("0", "Negro", .black)]
    static func show(_ s: String) -> AttributedString {
        var out = AttributedString(), color: Color = .primary, bold = false, italic = false
        let c = Array(s); var i = 0, run = ""
        func flush() { guard !run.isEmpty else { return }; var a = AttributedString(run); a.foregroundColor = color; a.font = bold ? (italic ? .body.bold().italic() : .body.bold()) : italic ? .body.italic() : .body; out += a; run = "" }
        while i < c.count {
            if (c[i] == "&" || c[i] == "§"), i + 1 < c.count, "0123456789abcdefklmnor".contains(c[i + 1].lowercased()) {
                flush(); let k = c[i + 1].lowercased()
                if k == "l" { bold = true } else if k == "o" { italic = true } else if k == "r" { color = .primary; bold = false; italic = false }
                else if let x = colors.first(where: { $0.0 == k }) { color = x.2; bold = false; italic = false }
                i += 2; continue
            }
            run.append(c[i]); i += 1
        }
        flush()
        return out
    }
}

struct ColorText: View {
    let title: String
    @Binding var text: String
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(Paint.show(text.isEmpty ? title : text)).frame(maxWidth: .infinity, alignment: .leading).padding(12).background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            TextField(title, text: $text)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 9) {
                    ForEach(Paint.colors, id: \.0) { c in Button { text += "&" + c.0; Haptic.tap() } label: { Circle().fill(c.0 == "f" ? .white : c.2).frame(width: 28, height: 28).overlay(Circle().stroke(Color.secondary.opacity(0.4))) }.accessibilityLabel(c.1) }
                    Button { text += "&l" } label: { Image(systemName: "bold").frame(width: 28, height: 28) }.accessibilityLabel("Negrita")
                    Button { text += "&o" } label: { Image(systemName: "italic").frame(width: 28, height: 28) }.accessibilityLabel("Cursiva")
                }
                .buttonStyle(.borderless).padding(.vertical, 2)
            }
        }
        .padding(.vertical, 4)
    }
}

/// Nombre, icono y cómo se ve el servidor en la lista.
struct LookView: View {
    @State private var p = Properties()
    @State private var one = ""
    @State private var two = ""
    @State private var bedrock = ""
    @State private var icon: UIImage?
    @State private var picking = false
    @State private var loaded = false
    private var iconURL: URL { Paths.server.appendingPathComponent("server-icon.png") }
    private var geyser: URL { Paths.geyser.appendingPathComponent("config.yml") }
    var body: some View {
        List {
            Section("Así se ve en Java") {
                HStack(spacing: 14) {
                    Button { picking = true } label: {
                        Group { if let i = icon { Image(uiImage: i).interpolation(.none).resizable() } else { ZStack { Color(.tertiarySystemFill); Image(systemName: "photo.badge.plus").font(.title2) } } }.frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(Press()).accessibilityLabel("Elegir icono")
                    VStack(alignment: .leading, spacing: 3) { Text("Servidor de Minecraft").font(.subheadline.bold()); Text(Paint.show(one)).lineLimit(1); Text(Paint.show(two)).lineLimit(1) }.font(.footnote)
                }
                .padding(.vertical, 4)
                if icon != nil { Button("Quitar icono", role: .destructive) { try? Paths.fm.removeItem(at: iconURL); icon = nil } }
            }
            Section("Primera línea") { ColorText(title: "Nombre del servidor", text: $one) }
            Section("Segunda línea") { ColorText(title: "Algo más (opcional)", text: $two) }
            Section { TextField("Nombre en Bedrock", text: $bedrock) } header: { Text("En Bedrock") } footer: { Text(Paths.exists(geyser) ? "Lo ven en la lista de servidores y al abrir el menú del juego." : "Se puede cambiar después del primer encendido.") }
        }
        .listStyle(.insetGrouped).navigationTitle("Nombre e icono").navigationBarTitleDisplayMode(.inline)
        .toolbar { Button("Guardar", action: save) }
        .sheet(isPresented: $picking) { PhotoPicker { i in set(i) } }
        .onAppear(perform: load)
    }
    private func load() {
        guard !loaded else { return }; loaded = true
        p = Properties()
        let m = (p["motd"] ?? "§aServidor de CubeHost").replacingOccurrences(of: "§", with: "&").components(separatedBy: "\n")
        one = m.first ?? ""; two = m.count > 1 ? m[1] : ""
        bedrock = Yaml.get(geyser, "gameplay.server-name") ?? Yaml.get(geyser, "bedrock.server-name") ?? ""
        icon = UIImage(contentsOfFile: iconURL.path)
    }
    private func set(_ i: UIImage) {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let s = min(i.size.width, i.size.height), k = 64 / s
        let r = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64), format: f).image { _ in i.draw(in: CGRect(x: (64 - i.size.width * k) / 2, y: (64 - i.size.height * k) / 2, width: i.size.width * k, height: i.size.height * k)) }
        do { try r.pngData()?.write(to: iconURL); icon = r; Hud.shared.show("Icono puesto") } catch { Hud.shared.bad(error.localizedDescription) }
    }
    private func save() {
        hideKeyboard()
        guard p.exists else { Hud.shared.bad("Enciende el servidor una vez primero"); return }
        p = Properties()
        p["motd"] = Auto.paint(one + (two.isEmpty ? "" : "\n" + two)); p.save()
        let b = bedrock.replacingOccurrences(of: "\"", with: "").trimmed
        if !b.isEmpty { for k in ["gameplay.server-name", "bedrock.server-name", "motd.primary-motd", "bedrock.motd1"] { Yaml.set(geyser, k, "\"\(b)\"") } }
        Haptic.ok(); Hud.shared.show(Server.shared.active ? "Se aplica al reiniciar" : "Guardado")
    }
}

struct PhotoPicker: UIViewControllerRepresentable {
    let done: (UIImage) -> Void
    @Environment(\.presentationMode) private var mode
    func makeCoordinator() -> C { C(self) }
    func makeUIViewController(context: Context) -> UIImagePickerController { let v = UIImagePickerController(); v.delegate = context.coordinator; v.allowsEditing = true; return v }
    func updateUIViewController(_ v: UIImagePickerController, context: Context) {}
    final class C: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let p: PhotoPicker
        init(_ p: PhotoPicker) { self.p = p }
        func imagePickerController(_ v: UIImagePickerController, didFinishPickingMediaWithInfo i: [UIImagePickerController.InfoKey: Any]) {
            if let u = (i[.editedImage] ?? i[.originalImage]) as? UIImage { p.done(u) }
            p.mode.wrappedValue.dismiss()
        }
        func imagePickerControllerDidCancel(_ v: UIImagePickerController) { p.mode.wrappedValue.dismiss() }
    }
}

/// Distancias y mobs a mano.
struct FineView: View {
    @EnvironmentObject private var prefs: Prefs
    private func slide(_ t: String, _ s: String, _ b: Binding<Int>, _ r: ClosedRange<Double>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack { Text(t); Spacer(); Text("\(b.wrappedValue)").font(.body.bold().monospacedDigit()).foregroundColor(.accentColor) }
            Slider(value: Binding(get: { Double(b.wrappedValue) }, set: { b.wrappedValue = Int($0.rounded()) }), in: r, step: 1)
            Text(s).font(.footnote).foregroundColor(.secondary)
        }
        .padding(.vertical, 3)
    }
    var body: some View {
        List {
            Section { Toggle(isOn: Binding(get: { prefs.c.fine.on }, set: { v in let p = prefs.c.power; if v { prefs.c.fine = Fine(on: true, view: p.view, sim: p.sim, monsters: p.monsters, animals: 8, range: p.real == .saver ? 3 : 5) } else { prefs.c.fine.on = false } })) { Row(icon: "slider.horizontal.3", color: .purple, title: "Ajustar a mano") } } footer: { Text("Apagado: lo decide el modo \(prefs.c.power.real.name). Los cambios se aplican al volver a encender.") }
            if prefs.c.fine.on {
                Section("Distancias") {
                    slide("Se ve hasta", "En chunks (16 bloques). Es lo que más pesa", $prefs.c.fine.view, 3...16)
                    slide("Se mueve hasta", "Donde crecen cultivos y se mueven los mobs", $prefs.c.fine.sim, 3...12)
                }
                Section("Mobs") {
                    slide("Monstruos por mundo", "El juego original usa 70", $prefs.c.fine.monsters, 0...100)
                    slide("Animales por mundo", "El juego original usa 10", $prefs.c.fine.animals, 0...30)
                    slide("Qué tan lejos aparecen", "En chunks alrededor de cada jugador", $prefs.c.fine.range, 2...8)
                }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Ajuste fino").navigationBarTitleDisplayMode(.inline)
    }
}

/// Deja que otro aparato maneje este servidor.
struct AllowRemoteView: View {
    @State private var p = Properties()
    private var on: Bool { p["enable-rcon"] == "true" && !(p["rcon.password"] ?? "").isEmpty }
    private func word() -> String { let a = Array("abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"); return String((0..<12).map { _ in a.randomElement()! }) }
    private func save(_ f: (inout Properties) -> Void) {
        var q = Properties(); guard q.exists else { Hud.shared.bad("Enciende el servidor una vez primero"); return }
        f(&q); q.save(); p = q; if Server.shared.active { Hud.shared.show("Se aplica al reiniciar", "arrow.clockwise.circle.fill", .blue) }
    }
    var body: some View {
        List {
            Section { Toggle(isOn: Binding(get: { on }, set: { v in save { q in q["enable-rcon"] = "\(v)"; if v { if (q["rcon.password"] ?? "").isEmpty { q["rcon.password"] = word() }; if (q["rcon.port"] ?? "").isEmpty { q["rcon.port"] = "25575" }; q["broadcast-rcon-to-ops"] = "false" } } })) { Row(icon: "antenna.radiowaves.left.and.right", color: .blue, title: "Permitir el control", sub: "Otro aparato con la contraseña podrá mandar comandos") } }
            if on {
                Section { ForEach([("Dirección", Phone.ip ?? "Conéctate a una red Wi-Fi"), ("Puerto", p["rcon.port"] ?? "25575"), ("Contraseña", p["rcon.password"] ?? "")], id: \.0) { r in
                    Button { UIPasteboard.general.string = r.1; Hud.shared.show("Copiado", "doc.on.doc.fill", .blue) } label: { HStack { Text(r.0).foregroundColor(.secondary); Spacer(); Text(r.1).font(.body.monospaced()).foregroundColor(.primary); Image(systemName: "doc.on.doc") } }
                }; Button("Cambiar contraseña", role: .destructive) { save { $0["rcon.password"] = word() } } } header: { Text("Escribe esto en el otro aparato") } footer: { Text("Úsalo solo en tu Wi-Fi o por VPN: esta conexión no va cifrada. No abras este puerto en el router.") }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Control desde otro aparato").navigationBarTitleDisplayMode(.inline)
    }
}

/// Cómo se juega desde Bedrock (configuración de Geyser).
struct BedrockView: View {
    @State private var on: [String: Bool] = [:]
    @EnvironmentObject private var prefs: Prefs
    private var file: URL { Paths.geyser.appendingPathComponent("config.yml") }
    static let all = [("gameplay.show-coordinates", "Coordenadas en pantalla", "Quien juega puede verlas", "location.fill"), ("gameplay.emotes-enabled", "Gestos", "Los de Bedrock ven los gestos de los demás", "figure.wave"), ("gameplay.force-resource-packs", "Texturas obligatorias", "Para entrar hay que aceptar los paquetes", "paintpalette.fill"),
                      ("gameplay.xbox-achievements-enabled", "Logros de Xbox", "Se pueden ganar jugando aquí", "trophy.fill"), ("gameplay.disable-bedrock-scaffolding", "Sin puentes rápidos", "Quita la ventaja de poner bloques al frente", "square.stack.3d.up.slash.fill"), ("gameplay.nether-roof-workaround", "Construir sobre el techo del Nether", "Permite pasar del bloque 127", "arrow.up.to.line"), ("log-player-ip-addresses", "Guardar direcciones en la consola", "Apágalo si compartes capturas", "eye.slash.fill")]
    var body: some View {
        List {
            if !Paths.exists(file) { Section { Empty(icon: "iphone", title: "Todavía no existe", text: "Se crea la primera vez que enciendes el servidor con Geyser.") } }
            else { Section { ForEach(Self.all.filter { on[$0.0] != nil }, id: \.0) { o in Toggle(isOn: Binding(get: { on[o.0] ?? false }, set: { v in on[o.0] = v; Yaml.set(file, o.0, "\(v)"); if Server.shared.active { Hud.shared.show("Se aplica al reiniciar", "arrow.clockwise.circle.fill", .blue) } })) { Row(icon: o.3, color: .purple, title: o.1, sub: o.2) } } } }
            Section { HStack { Text("Puerto"); Spacer(); TextField("19132", value: $prefs.c.bedrockPort, format: .number.grouping(.never)).keyboardType(.numberPad).multilineTextAlignment(.trailing) } } footer: { Text("Normal: 19132. Se aplica al volver a encender.") }
        }
        .listStyle(.insetGrouped).navigationTitle("Bedrock").navigationBarTitleDisplayMode(.inline)
        .onAppear { for o in Self.all { if let v = Yaml.get(file, o.0) { on[o.0] = v == "true" } } }
    }
}
