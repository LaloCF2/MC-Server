import SwiftUI

/// Todo lo necesario para que entren amigos que están en otra casa.
@MainActor final class Join: ObservableObject {
    static let shared = Join()
    enum Look { case idle, busy, good, bad }
    struct Place: Identifiable, Equatable { let id: String; let icon: String; let host: String; let port: Int; let java: Bool }

    // Modo en línea de Geyser
    @Published private(set) var online: (host: String, port: Int)?
    @Published private(set) var registered = false
    @Published private(set) var stun: [String: String] = [:]
    @Published private(set) var refused = false
    // Puerto del módem
    @Published private(set) var door: Upnp.Door?
    @Published private(set) var doorLook = Look.idle
    @Published private(set) var doorText = ""
    /// El módem no tiene una IP de internet propia: por ahí nadie puede entrar.
    @Published private(set) var hidden = false
    // Pestaña Amigos de Xbox
    @Published private(set) var code: String?
    @Published private(set) var codeURL = "https://www.microsoft.com/link"
    @Published private(set) var xboxOn = false
    @Published var busy = false
    /// Lo que se cambió necesita apagar y encender.
    @Published var pending = false
    private var renew: Task<Void, Never>?

    private var c: Config { Prefs.shared.c }
    static var geyserReady: Bool { Paths.exists(Paths.geyser.appendingPathComponent("config.yml")) }
    private var identity: URL { Paths.geyser.appendingPathComponent("nethernet") }
    private var javaPort: Int { Int(Properties()["server-port"] ?? "") ?? 25565 }

    /// Varias salidas a internet distintas: casi siempre es la red compartida de la compañía.
    var strict: Bool {
        let v = Array(stun.values); guard !v.isEmpty else { return false }
        return Set(v).count > 1 || (v.count == 1 && !v[0].hasSuffix(":\(c.bedrockPort)"))
    }
    static var vpn: String? { Phone.all.first { $0.key.hasPrefix("utun") || $0.key.hasPrefix("ipsec") }?.value }

    /// Direcciones que se pueden dar, la mejor primero.
    var places: [Place] {
        var o: [Place] = []
        if let a = online { o.append(Place(id: "En línea", icon: "globe", host: a.host, port: a.port, java: false)) }
        if let d = door, !hidden, !d.ip.isEmpty { o.append(Place(id: "Puerto abierto", icon: "door.left.hand.open", host: d.ip, port: d.bedrock, java: true)) }
        if let v = Self.vpn { o.append(Place(id: "VPN", icon: "lock.shield", host: v, port: c.bedrockPort, java: true)) }
        if let i = Phone.ip { o.append(Place(id: "En casa", icon: "wifi", host: i, port: c.bedrockPort, java: true)) }
        return o
    }

    // MARK: Configurar Geyser

    func reset() { online = nil; registered = false; stun = [:]; refused = false; xboxOn = false; code = nil; pending = false }

    /// Antes de encender: cómo se encuentra Bedrock con este servidor.
    func patch(_ g: URL) {
        guard Paths.exists(g) else { return }
        Yaml.ensure(g, "bedrock.signaling.mode", c.online ? "hybrid" : "builtin")
        Yaml.ensure(g, "advanced.nxs.assisted-joins", "\(c.online)")
        // La misma dirección siempre: no se da de baja al apagar
        if c.online { Yaml.ensure(g, "advanced.nxs.deregister-on-shutdown", "false") }
        let key = "bedrock.signaling.advertise-addresses", now = Yaml.get(g, key)
        if c.openDoor, let d = door, !hidden, !d.ip.isEmpty {
            let v = "[\"\(d.lan)\", \"\(d.ip)\"]"
            // Vacío es una lista escrita a mano: no se toca
            if now == nil || now?.hasPrefix("[") == true { Yaml.ensure(g, key, v); Prefs.shared.c.doorLine = v }
        } else if let n = now, !c.doorLine.isEmpty, n == c.doorLine { Yaml.set(g, key, "[]"); Prefs.shared.c.doorLine = "" }
    }

    /// Lee en la consola lo que dice Geyser.
    func line(_ l: String) {
        if l.contains("Registered with the external signaling service") {
            registered = true
            if let m = l.match("Players can join at (\\S+?)(?: \\(|\\s*$)") { online = Self.split(m[1], c.bedrockPort); Hud.shared.show("Ya pueden entrar desde fuera", "globe") }
        }
        if let m = l.match("STUN discovery through (\\S+) maps this host to ([0-9a-fA-F.:]+:\\d+)") { stun[m[1]] = m[2] }
        // Si Geyser no acepta la dirección de internet, Bedrock no enciende: se quita
        if l.contains("Advertised address"), !c.doorLine.isEmpty {
            Yaml.set(Paths.geyser.appendingPathComponent("config.yml"), "bedrock.signaling.advertise-addresses", "[]")
            Prefs.shared.c.doorLine = ""; Prefs.shared.c.openDoor = false; closeDoor(); doorLook = .bad; pending = true
            doorText = "Geyser no aceptó la dirección que dio tu módem. Se quitó: reinicia el servidor y usa otra forma."
            Server.shared.system(doorText, .error)
        }
        if l.contains("NXS"), l.has("could not connect|failed to connect") { refused = true }
        guard l.has("(?i)MCXboxBroadcast|microsoft\\.com/link") else { return }
        if let m = l.match("(https://\\S*microsoft\\.com/\\S*link\\S*)") { codeURL = m[1].trimmingCharacters(in: CharacterSet(charactersIn: ".,)")) }
        if let m = l.match("(?:enter the code|code:?|otc=)\\s*([A-Z0-9]{6,12})\\b"), m[1] == m[1].uppercased() { code = m[1] }
        if l.has("(?i)Creation of Xbox LIVE session was successful|session created|MCXboxBroadcast.*Successfully") { xboxOn = true; code = nil }
    }
    /// "https://algo.com" → algo.com y puerto 443.
    static func split(_ s: String, _ normal: Int) -> (String, Int) {
        let t = s.trimmingCharacters(in: CharacterSet(charactersIn: ".,/"))
        if let u = URLComponents(string: t), let h = u.host, u.scheme != nil { return (h, u.port ?? (u.scheme == "http" ? 80 : 443)) }
        let p = t.components(separatedBy: ":")
        return p.count == 2 ? (p[0], Int(p[1]) ?? normal) : (t, normal)
    }

    /// El servicio da otra dirección si el servidor se registra como nuevo.
    func another() {
        busy = true
        Task {
            let was = await rest()
            try? Paths.fm.removeItem(at: identity); online = nil
            if was { Server.shared.start() } else { Hud.shared.show("Al encender llegará otra", "globe") }
            busy = false
        }
    }
    func restart() { busy = true; Task { _ = await rest(); Server.shared.start(); busy = false } }
    private func rest() async -> Bool {
        let s = Server.shared; guard s.active, !s.remote else { return false }
        s.stop(); for _ in 0..<300 where s.active { try? await Task.sleep(nanoseconds: 300_000_000) }
        return true
    }

    // MARK: Puerto del módem

    func openDoor(quiet: Bool = false) async {
        guard let lan = Phone.all["en0"] ?? Phone.ip else { doorLook = .bad; doorText = "Conecta el iPhone al Wi-Fi de tu casa."; return }
        if !quiet { doorLook = .busy; doorText = "Hablando con tu módem…" }
        let b = c.bedrockPort, j = javaPort, before = door
        let r = await Task.detached { () -> Result<Upnp.Door, Error> in Result { try Upnp.open(lan, bedrock: b, java: j) } }.value
        switch r {
        case .success(var d):
            let real = await Self.publicIP()
            hidden = d.ip.isEmpty ? false : Upnp.hidden(d.ip)
            if d.ip.isEmpty { d.ip = real ?? "" }
            door = d; doorLook = hidden ? .bad : .good
            doorText = hidden ? "El módem abrió el puerto, pero tu compañía de internet te tiene detrás de otra red (\(d.ip)). Por aquí no podrán entrar: usa la VPN o la pestaña Amigos." : "Listo. Tus amigos entran con \(d.ip), puerto \(b)."
            if let o = before, o.ip != d.ip, Server.shared.active { pending = true }
            if !quiet, before == nil, Server.shared.online { pending = true }
        case .failure(let e): if !quiet || door == nil { door = nil; doorLook = .bad; doorText = e.localizedDescription }
        }
        if renew == nil {
            renew = Task { while !Task.isCancelled { try? await Task.sleep(nanoseconds: 1_500_000_000_000); if Prefs.shared.c.openDoor, Server.shared.active { await openDoor(quiet: true) } } }
        }
    }
    func closeDoor() {
        renew?.cancel(); renew = nil
        guard let d = door else { doorLook = .idle; doorText = ""; return }
        door = nil; doorLook = .idle; doorText = ""; hidden = false
        Task.detached { Upnp.close(d) }
    }
    static func publicIP() async -> String? {
        guard let u = URL(string: "https://api.ipify.org") else { return nil }
        var r = URLRequest(url: u, timeoutInterval: 8); r.cachePolicy = .reloadIgnoringLocalCacheData
        return (try? await URLSession.shared.data(for: r)).flatMap { String(data: $0.0, encoding: .utf8)?.trimmed }.flatMap { $0.count < 46 ? $0 : nil }
    }

    // MARK: Pestaña Amigos

    static var xboxJar: URL { Paths.geyser.appendingPathComponent("extensions/MCXboxBroadcastExtension.jar") }
    static var hasXbox: Bool { Paths.size(xboxJar) > 10_000 }
    func installXbox() async {
        busy = true; defer { busy = false }
        do {
            try Paths.fm.createDirectory(at: Self.xboxJar.deletingLastPathComponent(), withIntermediateDirectories: true)
            guard let u = URL(string: "https://github.com/MCXboxBroadcast/Broadcaster/releases/latest/download/MCXboxBroadcastExtension.jar") else { return }
            try await Net.download(Artifact(id: "xbox", name: "MCXboxBroadcast", key: "", label: "", url: u, file: "MCXboxBroadcastExtension.jar", sha256: nil, sha512: nil), to: Self.xboxJar) { _ in }
            guard Self.hasXbox else { throw Fail("El archivo llegó incompleto") }
            pending = Server.shared.active; Hud.shared.show(pending ? "Instalado: reinicia el servidor" : "Instalado: enciende el servidor")
        } catch { Hud.shared.bad(error.localizedDescription) }
    }
    func removeXbox() { try? Paths.fm.removeItem(at: Self.xboxJar); xboxOn = false; code = nil; pending = Server.shared.active; objectWillChange.send() }
}

// MARK: Pantallas

/// Jugar con amigos: qué dirección dar y cómo hacer que funcione fuera de casa.
struct JoinView: View {
    @ObservedObject private var j = Join.shared
    @ObservedObject private var s = Server.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var pick = ""
    @State private var share: ShareItem?
    @State private var qr: String?
    @State private var again = false
    private var outside: Bool { j.online != nil || (j.door != nil && !j.hidden) || j.xboxOn }
    var body: some View {
        List {
            Section { hero }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            if j.pending && s.active { Section { Button { Haptic.big(); j.restart() } label: { HStack { Row(icon: "arrow.clockwise", color: .orange, title: "Reiniciar para aplicar", sub: "Guarda el mundo, apaga y vuelve a encender"); if j.busy { ProgressView() } } }.disabled(j.busy) } }
            address
            Section {
                Toggle(isOn: Binding(get: { prefs.c.online }, set: { prefs.c.online = $0; Haptic.tap(); j.pending = s.active })) { Row(icon: "globe", color: .green, title: "Modo en línea", sub: onlineText) }.accessibilityIdentifier("en_linea")
                if prefs.c.online, j.online != nil { Button { again = true } label: { Label("Pedir otra dirección", systemImage: "arrow.triangle.2.circlepath") }.disabled(j.busy) }
                Toggle(isOn: Binding(get: { prefs.c.openDoor }, set: door)) { Row(icon: "door.left.hand.open", color: j.doorLook == .bad ? .orange : .blue, title: "Abrir el puerto de mi módem", sub: j.doorText.isEmpty ? prefs.c.openDoor ? "Se abre al encender el servidor" : "Se lo pide solo, sin entrar a su configuración" : j.doorText) }.accessibilityIdentifier("puerto")
                NavigationLink { XboxView() } label: { Row(icon: "person.2.fill", color: .purple, title: "Pestaña Amigos", sub: "Entran sin escribir nada, también en consolas", value: j.xboxOn ? "Visible" : nil) }
                NavigationLink { VpnView() } label: { Row(icon: "lock.shield.fill", color: .indigo, title: "VPN gratis", sub: "La más segura si lo demás no conecta. También Java", value: Join.vpn == nil ? nil : "Activa") }
            } header: { Text("Amigos de otros lugares") } footer: { Text(advice) }
            Section("En tu misma red Wi-Fi") {
                Step(1, "En Minecraft: Jugar → Servidores → Agregar servidor.")
                Step(2, "Pon la dirección \"En casa\" y el puerto que salen arriba.")
                Step(3, "La primera vez Minecraft pregunta si confías en el servidor: acepta.")
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Jugar con amigos").navigationBarTitleDisplayMode(.inline)
        .sheet(item: $share) { Share(items: $0.items) }
        .confirmationDialog("¿Pedir otra dirección?", isPresented: $again, titleVisibility: .visible) { Button("Pedir otra") { j.another() } } message: { Text("El servidor se reinicia y tus amigos tendrán que usar la nueva.") }
    }

    private var hero: some View {
        let c: Color = outside ? .green : prefs.accent
        return HStack(spacing: 16) {
            Badge(outside ? "globe" : "house.fill", c, size: 58)
            VStack(alignment: .leading, spacing: 3) {
                Text(outside ? s.online ? "Pueden entrar desde fuera" : "Listo para jugar desde fuera" : "Por ahora, solo en tu Wi-Fi").font(.headline)
                Text(outside ? s.online ? "Comparte la dirección con quien quieras" : "Enciende el servidor para que entren" : "Activa una de las formas de abajo para jugar con amigos de otros lugares").font(.footnote).foregroundColor(.secondary)
            }
            Spacer(minLength: 0)
        }
        .padding(18).glass(26, tint: c)
    }

    @ViewBuilder private var address: some View {
        let all = j.places, p = all.first { $0.id == pick } ?? all.first
        Section {
            if let p = p {
                if all.count > 1 { Picker("Dirección", selection: Binding(get: { p.id }, set: { pick = $0; qr = nil })) { ForEach(all) { Text($0.id).tag($0.id) } }.pickerStyle(.segmented) }
                VStack(alignment: .leading, spacing: 4) {
                    Text(p.host).font(.title3.bold().monospacedDigit()).textSelection(.enabled).minimumScaleFactor(0.6).accessibilityIdentifier("direccion")
                    Text("Puerto \(String(p.port))" + (p.java ? " · Java: \(Properties()["server-port"] ?? "25565")" : " · solo Bedrock")).font(.subheadline).foregroundColor(.secondary)
                }
                .padding(.vertical, 4)
                HStack(spacing: 10) {
                    chip("Copiar", "doc.on.doc") { UIPasteboard.general.string = p.host; Haptic.ok(); Hud.shared.show("Copiado", "doc.on.doc.fill", .blue) }
                    chip("Enviar", "square.and.arrow.up") { share = ShareItem(items: [text(p)]) }
                    chip(qr == nil ? "QR" : "Ocultar", "qrcode") { withAnimation { qr = qr == nil ? text(p) : nil } }
                }
                if let q = qr, let i = QR.image(q) { Image(uiImage: i).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 230).padding(12).background(.white, in: RoundedRectangle(cornerRadius: 22, style: .continuous)).frame(maxWidth: .infinity).accessibilityLabel("QR para tus amigos") }
            } else { Empty(icon: "wifi.slash", title: "Sin conexión", text: "Conecta el iPhone a una red Wi-Fi.") }
        } header: { Text("La dirección para tus amigos") }
    }
    private func chip(_ t: String, _ i: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) { Label(t, systemImage: i).font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity) }.buttonStyle(.bordered).buttonBorderShape(.capsule)
    }
    private func text(_ p: Join.Place) -> String { "Entra a mi servidor de Minecraft\nDirección: \(p.host)\nPuerto: \(p.port)" + (p.java ? "\nEn Java: \(p.host):\(Properties()["server-port"] ?? "25565")" : "") }

    private var onlineText: String {
        if !prefs.c.online { return "Geyser te da una dirección. Sin tocar el módem" }
        if j.online != nil { return "Conectado" }
        if !Join.geyserReady { return "Enciende el servidor una vez y luego reinícialo" }
        return s.active ? (j.pending ? "Falta reiniciar" : j.registered ? "Registrado" : "Pidiendo la dirección…") : "Se activa al encender"
    }
    /// Qué conviene según lo que ya se sabe de su internet.
    private var advice: String {
        if j.hidden || (j.strict && j.door == nil) { return "Tu internet comparte la salida con otros clientes de tu compañía. El modo en línea puede fallar: si no entran, usa la VPN, que casi siempre funciona." }
        if j.refused { return "Alguien intentó entrar y no pudo conectar. Prueba también a abrir el puerto o usa la VPN." }
        if prefs.c.online && j.online != nil { return "Prueba desde datos móviles u otra casa. Desde tu mismo Wi-Fi usa la dirección \"En casa\": muchos módems no dejan salir y volver a entrar." }
        return "Empieza por el modo en línea. Si no conecta, abre también el puerto. Si tu compañía no lo permite, la VPN es la más segura."
    }
    private func door(_ v: Bool) { Haptic.tap(); prefs.c.openDoor = v; if v { Task { await j.openDoor() } } else { j.closeDoor(); j.pending = s.active } }
}

private struct Step: View {
    let n: Int; let t: String
    init(_ n: Int, _ t: String) { self.n = n; self.t = t }
    var body: some View { HStack(alignment: .firstTextBaseline, spacing: 12) { Text("\(n)").font(.footnote.bold()).foregroundColor(.white).frame(width: 22, height: 22).background(Color.accentColor, in: Circle()); Text(t).font(.subheadline) }.padding(.vertical, 2) }
}

struct XboxView: View {
    @ObservedObject private var j = Join.shared
    @ObservedObject private var s = Server.shared
    @Environment(\.openURL) private var open
    var body: some View {
        List {
            Section {
                if !Join.hasXbox { Button { Task { await j.installXbox() } } label: { HStack { Label("Instalar MCXboxBroadcast", systemImage: "arrow.down.circle.fill").font(.body.weight(.semibold)); Spacer(); if j.busy { ProgressView() } } }.disabled(j.busy || !Join.geyserReady) }
                else { Row(icon: j.xboxOn ? "checkmark.seal.fill" : "person.2.fill", color: j.xboxOn ? .green : .purple, title: j.xboxOn ? "Tu servidor sale en Amigos" : "Instalado", sub: s.active ? (j.xboxOn ? "Quien agregue la cuenta lo verá" : "Espera el código aquí") : "Enciende el servidor"); Button("Quitar", role: .destructive) { j.removeXbox() } }
                if j.pending && s.active { Button { j.restart() } label: { Label("Reiniciar para aplicar", systemImage: "arrow.clockwise") }.disabled(j.busy) }
            } footer: { Text(Join.geyserReady ? "Es experimental. Usa la misma conexión que el modo en línea." : "Enciende el servidor una vez antes de instalarlo.") }
            if let c = j.code {
                Section("Inicia sesión con la cuenta del servidor") {
                    Text(c).font(.system(size: 34, weight: .bold, design: .monospaced)).frame(maxWidth: .infinity).textSelection(.enabled)
                    Button { UIPasteboard.general.string = c; Haptic.ok(); if let u = URL(string: j.codeURL) { open(u) } } label: { Label("Copiar y abrir la página", systemImage: "safari") }
                }
            }
            Section("Cómo se usa") {
                Step(1, "Crea una cuenta de Xbox aparte para el servidor. No uses la tuya.")
                Step(2, "Instala y enciende. Aquí saldrá un código: ábrelo e inicia sesión con esa cuenta.")
                Step(3, "Tus amigos agregan esa cuenta como amigo y entran desde la pestaña Amigos.")
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Pestaña Amigos").navigationBarTitleDisplayMode(.inline)
    }
}

struct VpnView: View {
    @EnvironmentObject private var prefs: Prefs
    @Environment(\.openURL) private var open
    private let apps = [("Tailscale", "La más fácil. iPhone, Android, Windows y Mac", "https://apps.apple.com/app/tailscale/id1470499037"), ("ZeroTier", "Creas una red y se unen con un código", "https://apps.apple.com/app/zerotier-one/id1084101492")]
    var body: some View {
        List {
            Section { Row(icon: "lock.shield.fill", color: Join.vpn == nil ? .gray : .green, title: Join.vpn ?? "Sin VPN activa", sub: Join.vpn == nil ? "Aquí saldrá la dirección al conectarla" : "Tus amigos usan esta dirección. Bedrock: \(prefs.c.bedrockPort) · Java: \(Properties()["server-port"] ?? "25565")") }
            Section("Elige una") { ForEach(apps, id: \.0) { a in Button { if let u = URL(string: a.2) { open(u) } } label: { HStack { Row(icon: "square.and.arrow.down.fill", color: .indigo, title: a.0, sub: a.1); Image(systemName: "arrow.up.right").font(.footnote.bold()).foregroundColor(.secondary) } } } }
            Section("Pasos") {
                Step(1, "Instala la misma app en este iPhone y en el teléfono de cada amigo.")
                Step(2, "En Tailscale, comparte este iPhone con tus amigos desde la lista de aparatos. En ZeroTier, dales el código de tu red.")
                Step(3, "Todos dejan la VPN conectada y usan la dirección que sale arriba.")
            }
            Section { } footer: { Text("Funciona aunque tu compañía de internet no deje abrir puertos. Las consolas no pueden usar VPN: para ellas está la pestaña Amigos.") }
        }
        .listStyle(.insetGrouped).navigationTitle("VPN").navigationBarTitleDisplayMode(.inline)
    }
}
