import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var u = Unlock.shared
    @ObservedObject private var pl = Plugins.shared
    @ObservedObject private var s = Server.shared
    var body: some View {
        Nav {
            List {
                Section { UnlockCard() }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                Section {
                    NavigationLink { FarView() } label: { Row(icon: "antenna.radiowaves.left.and.right", color: .blue, title: "Control a distancia", sub: "Desde cualquier lugar, con otro iPhone o Android") }
                    if u.full && !s.far { Picker(selection: $prefs.c.mode) { Text("En este iPhone").tag(Config.Mode.local); Text("Control remoto").tag(Config.Mode.remote) } label: { Row(icon: "arrow.triangle.branch", color: .indigo, title: "Servidor") }.disabled(s.active) }
                    if prefs.c.mode == .remote && !s.far { NavigationLink { RemoteView() } label: { Row(icon: "wifi", color: .cyan, title: "Conexión en la misma red", value: prefs.c.remote.host.isEmpty ? "Sin configurar" : prefs.c.remote.host) } }
                } footer: { Text(s.active && !s.far ? "Apaga o desconecta para cambiarlo." : "Deja el servidor en casa y contrólalo desde otro aparato.") }
                if !s.far { Section("Tu servidor") {
                    NavigationLink { AutoView() } label: { Row(icon: "clock.arrow.2.circlepath", color: .cyan, title: "Automático", sub: "Saludo, regalo, limpieza, anuncios y reinicio") }
                    if prefs.c.mode == .local && u.full {
                        NavigationLink { LookView() } label: { Row(icon: "paintbrush.fill", color: .pink, title: "Nombre e icono", sub: "Con colores, para Java y Bedrock") }
                        NavigationLink { JoinView() } label: { Row(icon: "globe", color: .green, title: "Jugar con amigos", sub: "Que entren desde otra casa o ciudad") }
                        NavigationLink { BedrockView() } label: { Row(icon: "iphone", color: .purple, title: "Bedrock", sub: "Coordenadas, logros, texturas y puerto") }
                        NavigationLink { PlannerView() } label: { Row(icon: "clock.fill", color: .indigo, title: "Horario", sub: "Encender y apagar solo", value: prefs.c.plan.on ? "Activo" : nil) }
                    }
                } }
                if prefs.c.mode == .local && u.full {
                    Section("Encendido") {
                        Toggle(isOn: $prefs.c.autoStart) { Row(icon: "power", color: .green, title: "Encender al abrir la app") }
                        Toggle(isOn: $prefs.c.background) { Row(icon: "moon.fill", color: .indigo, title: "Seguir en segundo plano", sub: "Con la pantalla apagada o en otra app") }
                        Picker(selection: $prefs.c.idleStopMin) { Text("Nunca").tag(0); ForEach([10, 20, 30, 60, 120], id: \.self) { Text("\($0) min").tag($0) } } label: { Row(icon: "hourglass", color: .brown, title: "Apagar si nadie juega") }.pickerStyle(.menu)
                        Toggle(isOn: $prefs.c.notify) { Row(icon: "bell.badge.fill", color: .red, title: "Avisos", sub: "Cuando alguien entra o el servidor falla") }
                    }
                    Section("Rendimiento") {
                        NavigationLink { PowerView() } label: { Row(icon: "bolt.fill", color: .orange, title: "Energía y RAM", value: "\(prefs.c.power.name) · \(prefs.heap) MB") }
                        NavigationLink { FineView() } label: { Row(icon: "slider.horizontal.3", color: .purple, title: "Ajuste fino", value: prefs.c.fine.on ? "A mano" : "Automático") }
                        Toggle(isOn: $prefs.c.heatGuard) { Row(icon: "thermometer.medium", color: .red, title: "Bajar el ritmo si se calienta") }
                        Toggle(isOn: $prefs.c.pauseEmpty) { Row(icon: "pause.circle.fill", color: .teal, title: "Pausar si no hay nadie", sub: "Gasta menos. Los cultivos se detienen") }
                        Toggle(isOn: $prefs.c.autoRestart) { Row(icon: "arrow.clockwise", color: .green, title: "Encender de nuevo si falla") }
                        Toggle(isOn: $prefs.c.keepAwake) { Row(icon: "sun.max.fill", color: .yellow, title: "Pantalla encendida", sub: "Mientras el servidor esté en línea") }
                    }
                    Section("Descargas") {
                        ForEach(["paper", "geyser", "floodgate"], id: \.self) { id in Row(icon: id == "paper" ? "cube.fill" : "iphone", color: id == "paper" ? .teal : .purple, title: ["paper": "Paper", "geyser": "Geyser", "floodgate": "Floodgate"][id]!, value: pl.installed[id]?.label ?? "Falta") }
                        Button { Task { await SetupModel.shared.download() } } label: { HStack { Row(icon: "arrow.down.circle.fill", color: .blue, title: "Descargar o actualizar todo"); if SetupModel.shared.busy { ProgressView() } } }
                        Toggle(isOn: $prefs.c.experimental) { Row(icon: "flask.fill", color: .orange, title: "Versiones de prueba de Paper", sub: "Solo si acaba de salir una versión de Minecraft") }
                    }
                }
                Section("Apariencia") {
                    Picker(selection: $prefs.c.look) { Text("Automático").tag(0); Text("Claro").tag(1); Text("Oscuro").tag(2) } label: { Row(icon: "circle.lefthalf.filled", color: .gray, title: "Tema") }
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 40), spacing: 8)], spacing: 10) { ForEach(Prefs.accents.indices, id: \.self) { i in Circle().fill(Prefs.accents[i].1).frame(width: 34, height: 34).overlay(Image(systemName: "checkmark").font(.footnote.bold()).foregroundColor(.white).opacity(prefs.c.accent == i ? 1 : 0)).onTapGesture { withAnimation { prefs.c.accent = i }; Haptic.tap() }.accessibilityLabel(Prefs.accents[i].0) } }.padding(.vertical, 4)
                    Toggle(isOn: $prefs.c.haptics) { Row(icon: "hand.tap.fill", color: .pink, title: "Vibración al tocar") }
                    Toggle(isOn: $prefs.c.calm) { Row(icon: "tortoise.fill", color: .green, title: "Sin animaciones") }
                    Stepper(value: $prefs.c.consoleFont, in: 9...18) { Row(icon: "textformat.size", color: .indigo, title: "Letra de la consola", value: "\(prefs.c.consoleFont)") }
                }
                Section { Link(destination: URL(string: "https://github.com/LaloCF2/MC-Server")!) { Row(icon: "chevron.left.forwardslash.chevron.right", color: .black, title: "Código", value: "GitHub") }; Row(icon: "cube.fill", color: .green, title: "Versión", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") } header: { Text("Acerca de") } footer: { Text("\(Phone.name) · \(String(format: "%.0f", Double(Phone.ramMB) / 1024)) GB de RAM · \(Phone.cores) núcleos · iOS \(UIDevice.current.systemVersion)\nCubeHost no es de Mojang ni de Microsoft.") }
            }
            .listStyle(.insetGrouped).navigationTitle("Ajustes")
        }
    }
}

struct UnlockCard: View {
    @ObservedObject private var u = Unlock.shared
    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Badge(u.kind == .checking ? "hourglass" : u.full ? "lock.open.fill" : "lock.fill", u.full ? .green : u.kind == .checking ? .gray : .orange, size: 48)
            VStack(alignment: .leading, spacing: 5) {
                Text(u.title).font(.headline)
                Text(u.reason.isEmpty ? "Un momento…" : u.reason).font(.footnote).foregroundColor(.secondary).fixedSize(horizontal: false, vertical: true)
                if u.kind != .checking && !u.full { Button("Volver a revisar") { Task { await Unlock.shared.check() } }.font(.footnote.bold()) }
            }
            Spacer(minLength: 0)
        }
        .padding(16).glass(24, tint: u.full ? .green : nil)
    }
}

struct RemoteView: View {
    @EnvironmentObject private var prefs: Prefs
    var body: some View {
        Form {
            Section {
                TextField("Dirección, por ejemplo 192.168.1.70", text: $prefs.c.remote.host).keyboardType(.numbersAndPunctuation).disableAutocorrection(true).textInputAutocapitalization(.never)
                HStack { Text("Puerto"); Spacer(); TextField("25575", value: $prefs.c.remote.port, format: .number.grouping(.never)).keyboardType(.numberPad).multilineTextAlignment(.trailing) }
                TextField("Contraseña", text: $prefs.c.remote.password).disableAutocorrection(true).textInputAutocapitalization(.never)
            } footer: { Text("En el otro CubeHost: Control a distancia → Control en la misma red. Ahí salen estos tres datos.\n\nEn otro servidor: activa enable-rcon y pon rcon.password en server.properties.\n\nÚsalo en tu misma red Wi-Fi o por VPN: la contraseña viaja sin cifrar.") }
            Section { Big("Usar y conectar", "antenna.radiowaves.left.and.right") { hideKeyboard(); FarLink.shared.use(""); prefs.c.mode = .remote; Router.shared.tab = 0; Server.shared.start() }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear).disabled(prefs.c.remote.host.isEmpty || prefs.c.remote.password.isEmpty || Server.shared.active) }
        }
        .navigationTitle("Conexión remota").navigationBarTitleDisplayMode(.inline)
    }
}

struct PowerView: View {
    @EnvironmentObject private var prefs: Prefs
    var body: some View {
        List {
            Section("Modo") {
                ForEach(Power.allCases) { p in Button { prefs.c.power = p; Haptic.tap(); var f = Properties(); if f.exists { f["view-distance"] = "\(p.view)"; f["simulation-distance"] = "\(p.sim)"; f.save() } } label: { HStack { Row(icon: p.icon, color: p == .saver ? .cyan : p == .max ? .red : p == .auto ? .purple : .green, title: p.name, sub: p.desc); if prefs.c.power == p { Image(systemName: "checkmark").foregroundColor(.accentColor) } } } }
            }
            Section {
                Toggle("Elegir la RAM sola", isOn: Binding(get: { prefs.c.heap == 0 }, set: { prefs.c.heap = $0 ? 0 : prefs.heap }))
                if prefs.c.heap != 0 { VStack(alignment: .leading) { Text("\(prefs.c.heap) MB").font(.title3.bold().monospacedDigit()); Slider(value: Binding(get: { Double(prefs.c.heap) }, set: { prefs.c.heap = Int($0) / 128 * 128 }), in: 512...Double(Phone.maxHeap)) } } else { Text("\(prefs.heap) MB de \(Phone.ramMB) MB").foregroundColor(.secondary) }
                HStack { Text("Opciones extra de Java").font(.subheadline); TextField("ninguna", text: $prefs.c.extraJava).multilineTextAlignment(.trailing).font(.footnote.monospaced()).disableAutocorrection(true).textInputAutocapitalization(.never) }
            } header: { Text("RAM para el servidor") } footer: { Text("Si le das demasiada, iOS cierra el servidor. Los cambios se aplican al volver a encender.") }
        }
        .listStyle(.insetGrouped).navigationTitle("Energía y RAM").navigationBarTitleDisplayMode(.inline)
    }
}

@MainActor final class SetupModel: ObservableObject {
    static let shared = SetupModel()
    @Published var busy = false
    @Published var error: String?
    @Published var step = ""
    var ids: [String] { ["paper", "geyser", "floodgate"] }
    func download() async {
        guard !busy else { return }
        busy = true; error = nil; defer { busy = false; step = "" }
        do {
            step = "Paper"; let p = try await Sources.paper()
            if Plugins.shared.installed["paper"]?.key != p.key || !Paths.exists(Paths.paper) { try await Plugins.shared.install(p) }
            for d in GameData.shared.plugins.filter({ ["geyser", "floodgate"].contains($0.id) }) {
                step = d.name; let a = try await Sources.find(d)
                if Plugins.shared.installed[d.id]?.key != a.key || !Paths.exists(Paths.plugins.appendingPathComponent(d.file)) { try await Plugins.shared.install(a) }
            }
            Haptic.ok()
        } catch { self.error = error.localizedDescription; Haptic.warn() }
    }
}

/// Primera vez: revisa el iPhone y ofrece solo lo que de verdad puede hacer.
struct SetupView: View {
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var u = Unlock.shared
    @ObservedObject private var m = SetupModel.shared
    @ObservedObject private var pl = Plugins.shared
    @State private var page = 0
    var body: some View {
        ZStack {
            Backdrop(tint: prefs.accent)
            VStack(spacing: 0) {
                ScrollView { VStack(spacing: 22) { if page == 0 { hello } else if page == 1 { local } else { remote } }.padding(22).frame(maxWidth: 560) }
                VStack(spacing: 12) { buttons }.padding(.horizontal, 24).padding(.bottom, 18).frame(maxWidth: 560)
            }
        }
        .animation(.spring(response: 0.45, dampingFraction: 0.86), value: page)
    }
    private func title(_ t: String, _ s: String) -> some View { VStack(spacing: 8) { Text(t).font(.largeTitle.bold()).multilineTextAlignment(.center); Text(s).foregroundColor(.secondary).multilineTextAlignment(.center) } }
    private var hello: some View {
        VStack(spacing: 22) {
            Badge("cube.fill", prefs.accent, size: 112).shadow(color: prefs.accent.opacity(0.5), radius: 24, y: 10).padding(.top, 40)
            title("CubeHost", "Tu servidor de Minecraft, desde tu iPhone")
            UnlockCard()
            VStack(alignment: .leading, spacing: 16) {
                feature("server.rack", .green, "Servidor en tu iPhone", "Para amigos de Bedrock y Java", u.full)
                feature("puzzlepiece.extension.fill", .teal, "Plugins, mundos y respaldos", "Todo sin salir de la app", u.full)
                feature("antenna.radiowaves.left.and.right", .blue, "Control a distancia", "Maneja el CubeHost de otro aparato", true)
                feature("wand.and.stars", .purple, "Forja, arena, reglas y comandos", "Con botones, sin escribir nada", true)
            }
            .padding(18).glass()
        }
    }
    private func feature(_ i: String, _ c: Color, _ t: String, _ s: String, _ on: Bool) -> some View {
        HStack(spacing: 14) { Badge(i, on ? c : .gray, size: 38); VStack(alignment: .leading, spacing: 1) { Text(t).font(.subheadline.bold()); Text(on ? s : "Solo con jailbreak").font(.footnote).foregroundColor(.secondary) }; Spacer(); Image(systemName: on ? "checkmark.circle.fill" : "lock.fill").foregroundColor(on ? .green : .secondary) }
    }
    private var local: some View {
        VStack(spacing: 20) {
            title("Preparar el servidor", "Se descarga lo que falta. Java ya viene en la app.").padding(.top, 30)
            VStack(spacing: 16) {
                ForEach([("paper", "Paper", "El servidor de Minecraft"), ("geyser", "Geyser", "Para que entren los de Bedrock"), ("floodgate", "Floodgate", "Sin cuenta de Java")], id: \.0) { i in
                    HStack(spacing: 14) {
                        Badge(i.0 == "paper" ? "cube.fill" : "iphone", .teal, size: 40)
                        VStack(alignment: .leading, spacing: 4) { Text(i.1).font(.headline); if let p = pl.progress[i.0] { ProgressView(value: p) } else { Text(pl.installed[i.0]?.label ?? i.2).font(.footnote).foregroundColor(.secondary) } }
                        Spacer(); if pl.installed[i.0] != nil { Image(systemName: "checkmark.circle.fill").foregroundColor(.green).font(.title3) }
                    }
                }
            }
            .padding(18).glass()
            VStack(alignment: .leading, spacing: 10) { Toggle(isOn: $prefs.c.eula) { Text("Acepto el EULA de Minecraft").font(.subheadline.bold()) }; Link("Leer el EULA", destination: URL(string: "https://aka.ms/MinecraftEULA")!).font(.footnote) }.padding(18).glass()
            if let e = m.error { Label(e, systemImage: "wifi.exclamationmark").font(.footnote).foregroundColor(.orange) }
        }
    }
    private var remote: some View {
        VStack(spacing: 20) {
            title("Control a distancia", "Maneja el CubeHost de otro aparato, estés donde estés").padding(.top, 30)
            VStack(alignment: .leading, spacing: 18) { AddFar() }.frame(maxWidth: .infinity, alignment: .leading).padding(18).glass()
            Text("O si están en la misma red:").font(.subheadline.bold())
            VStack(spacing: 14) {
                TextField("Dirección, por ejemplo 192.168.1.70", text: $prefs.c.remote.host).keyboardType(.numbersAndPunctuation).disableAutocorrection(true).textInputAutocapitalization(.never)
                Divider(); TextField("Puerto", value: $prefs.c.remote.port, format: .number.grouping(.never)).keyboardType(.numberPad)
                Divider(); TextField("Contraseña", text: $prefs.c.remote.password).disableAutocorrection(true).textInputAutocapitalization(.never)
            }
            .padding(18).glass()
            Text("En el otro CubeHost: Control a distancia → Agregar aparato (QR), o Control en la misma red para estos tres datos.").font(.footnote).foregroundColor(.secondary).multilineTextAlignment(.center)
        }
    }
    private var installed: Bool { m.ids.allSatisfy { pl.installed[$0] != nil } }
    @ViewBuilder private var buttons: some View {
        switch page {
        case 0:
            if u.kind == .checking { ProgressView().frame(height: 52) }
            else if u.full { Big("Crear servidor aquí", "bolt.fill", prefs.accent) { page = 1 }; Button("Controlar otro servidor") { page = 2 }.font(.subheadline.bold()) }
            else { Big("Controlar un servidor", "antenna.radiowaves.left.and.right", prefs.accent) { page = 2 } }
        case 1:
            if installed { Big("Empezar", "checkmark", prefs.accent) { if prefs.c.eula { prefs.c.mode = .local; withAnimation { prefs.c.ready = true } } else { Hud.shared.bad("Falta aceptar el EULA") } } }
            else { Big(m.busy ? "Descargando \(m.step)…" : "Descargar", "arrow.down", prefs.accent, busy: m.busy) { Task { await m.download() } } }
            Button("Atrás") { page = 0 }.font(.subheadline.bold()).disabled(m.busy)
        default:
            Big("Listo", "checkmark", prefs.accent) { hideKeyboard(); prefs.c.mode = .remote; withAnimation { prefs.c.ready = true }; if !prefs.c.remote.host.isEmpty { Server.shared.start() } }
            Button("Atrás") { page = 0 }.font(.subheadline.bold())
        }
    }
}
