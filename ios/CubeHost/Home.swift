import SwiftUI

struct HomeView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var worlds = Worlds.shared
    @EnvironmentObject private var prefs: Prefs
    @ObservedObject private var far = FarLink.shared
    @ObservedObject private var join = Join.shared
    @State private var share: ShareItem?
    @State private var asking = false
    @State private var saying = false
    @State private var text = ""

    var body: some View {
        Nav {
            ScrollView {
                VStack(spacing: 18) {
                    if s.far { FarBanner() }
                    hero
                    if s.active || prefs.c.mode == .local { address }
                    if !s.players.isEmpty { players }
                    Card(title: "Controles", icon: "switch.2") { controls }
                    shortcuts
                }
                .padding(.horizontal, 16).padding(.bottom, 24)
            }
            .background(Backdrop(tint: s.state == .off ? prefs.accent : s.state.color))
            .navigationTitle(s.far ? "A distancia" : s.remote ? "Control remoto" : "CubeHost")
            .toolbar { ToolbarItem(placement: .navigationBarTrailing) { heat } }
        }
        .sheet(item: $share) { Share(items: $0.items) }
        .confirmationDialog(s.remote && !s.far ? "¿Desconectarte?" : "¿Apagar el servidor?", isPresented: $asking, titleVisibility: .visible) {
            Button(s.remote && !s.far ? "Desconectar" : "Guardar y apagar", role: .destructive) { Haptic.big(); s.stop() }
            if !s.remote || s.far { Button("Reiniciar") { Haptic.big(); s.restart() } }
        } message: { if !s.players.isEmpty && (!s.remote || s.far) { Text("Hay \(s.players.count) jugando.") } }
        .alert("Anuncio para todos", isPresented: $saying) { TextField("Mensaje", text: $text); Button("Enviar") { let t = text; text = ""; s.run(["say \(t)", "title @a actionbar \(Mc.text(t))"], "Enviado") }; Button("Cancelar", role: .cancel) {} }
    }

    private var heat: some View {
        HStack(spacing: 5) { Image(systemName: "thermometer.medium"); Text(Phone.temp.0) }.font(.footnote.weight(.semibold)).foregroundColor(Phone.temp.1).padding(.horizontal, 8).accessibilityLabel("Temperatura: \(Phone.temp.0)")
    }

    private var ringValues: [(Double, Color)] {
        s.remote && !s.far ? [((s.tps ?? 0) / 20, .green), (Double(s.players.count) / Double(max(s.maxPlayers, 1)), .cyan)]
            : [(s.ramMB / Double((s.far ? max(far.info.heap, 512) : prefs.heap) + 700), .pink), ((s.tps ?? (s.online ? 20 : 0)) / 20, .green), (s.cpu / 100, .cyan)]
    }

    private var hero: some View {
        VStack(spacing: 16) {
            ZStack {
                Rings(values: ringValues).frame(width: 236, height: 236)
                Button { Haptic.big(); if s.active { asking = true } else { s.start() } } label: {
                    ZStack {
                        Circle().fill(LinearGradient(colors: s.active ? [s.state.color.opacity(0.85), s.state.color] : [prefs.accent.opacity(0.85), prefs.accent], startPoint: .top, endPoint: .bottom))
                        if s.state == .starting || s.state == .stopping { ProgressView().tint(.white).scaleEffect(1.5) }
                        else { Image(systemName: s.remote && !s.far && !s.active ? "antenna.radiowaves.left.and.right" : "power").font(.system(size: 38, weight: .bold)).foregroundColor(.white) }
                    }
                    .frame(width: 96, height: 96).shadow(color: (s.active ? s.state.color : prefs.accent).opacity(0.45), radius: 16, y: 6)
                }
                .buttonStyle(Press()).accessibilityLabel(s.active ? "Apagar" : "Encender").accessibilityIdentifier("encender")
            }
            VStack(spacing: 4) {
                Text(s.state.name).font(.title2.bold()).accessibilityIdentifier("estado")
                if !s.stage.isEmpty { Text(s.stage).accessibilityIdentifier("etapa").font(.subheadline).foregroundColor(.secondary).multilineTextAlignment(.center) }
                else if s.online, let d = s.started { HStack(spacing: 4) { Text("desde hace"); Text(d, style: .relative).monospacedDigit() }.font(.subheadline).foregroundColor(.secondary) }
                else { Text(s.far ? (far.status == .on ? "Toca el botón para encenderlo" : far.status.name) : s.remote ? "Toca para conectarte a \(prefs.c.remote.host.isEmpty ? "tu servidor" : prefs.c.remote.host)" : "Toca el botón para encender").font(.subheadline).foregroundColor(.secondary) }
                if s.stuck { Label("Lleva rato sin avanzar. Si sigue igual, se reintenta solo.", systemImage: "hourglass").font(.footnote).foregroundColor(.orange) }
            }
            HStack {
                if s.remote && !s.far {
                    stat("Velocidad", s.tps.map { String(format: "%.1f", $0) } ?? "–", .green); stat("Jugando", "\(s.players.count)/\(s.maxPlayers)", .cyan)
                } else {
                    stat("RAM", s.ramMB > 0 ? String(format: "%.1f GB", s.ramMB / 1024) : "–", .pink); stat("Velocidad", s.tps.map { String(format: "%.0f/20", $0) } ?? "–", .green); stat("CPU", s.active ? "\(Int(s.cpu)) %" : "–", .cyan)
                }
            }
        }
        .padding(.vertical, 20).padding(.horizontal, 12).frame(maxWidth: .infinity).glass(34)
    }
    private func stat(_ t: String, _ v: String, _ c: Color) -> some View {
        VStack(spacing: 2) {
            Text(v).font(.headline.monospacedDigit()).numeric()
            HStack(spacing: 4) { Circle().fill(c).frame(width: 7, height: 7); Text(t).font(.caption).foregroundColor(.secondary) }
        }
        .frame(maxWidth: .infinity)
    }

    private var address: some View {
        let best = s.remote ? nil : join.places.first
        let host = s.far ? (far.info.address.isEmpty ? "Sin dirección" : far.info.address) : s.remote ? prefs.c.remote.host : (best?.host ?? "Sin Wi-Fi"), bed = s.far ? far.info.port : best?.port ?? prefs.c.bedrockPort
        let open = s.far ? !far.info.address.isEmpty && (!Upnp.hidden(host) || host.contains(where: \.isLetter)) : best.map { $0.id != "En casa" } ?? false
        let java = Properties()["server-port"] ?? "25565"
        return Card(title: "Para entrar", icon: "wifi") {
            HStack {
                VStack(alignment: .leading, spacing: 3) {
                    Text(host).font(.title3.bold().monospacedDigit()).textSelection(.enabled)
                    Text(s.remote && !s.far ? "Dirección del servidor" : (open ? "Desde cualquier lugar" : "Solo en el Wi-Fi de tu casa") + " · Puerto \(String(bed))").font(.footnote).foregroundColor(.secondary)
                }
                Spacer()
                Button { UIPasteboard.general.string = host; Haptic.ok(); Hud.shared.show("Copiado", "doc.on.doc.fill", .blue) } label: { Image(systemName: "doc.on.doc").frame(width: 40, height: 40).background(Color.accentColor.opacity(0.15), in: Circle()) }.accessibilityLabel("Copiar")
                Button { share = ShareItem(items: ["Entra a mi servidor de Minecraft\nDirección: \(host)\nPuerto: \(bed)" + (best?.java == true ? "\nEn Java: puerto \(java)" : "")]) } label: { Image(systemName: "square.and.arrow.up").frame(width: 40, height: 40).background(Color.accentColor.opacity(0.15), in: Circle()) }.accessibilityLabel("Compartir")
            }
            if !s.remote { NavigationLink { JoinView() } label: { HStack(spacing: 8) { Image(systemName: "globe"); Text(open ? "Más formas de entrar" : "Jugar con amigos de otros lugares"); Spacer(minLength: 0); Image(systemName: "chevron.right").font(.footnote.bold()) }.font(.subheadline.weight(.semibold)).foregroundColor(.accentColor).padding(.horizontal, 14).padding(.vertical, 11).background(Color.accentColor.opacity(0.14), in: Capsule()) }.buttonStyle(Press()) }
        }
    }

    private var players: some View {
        Card(title: "Jugando ahora", icon: "person.2.fill") {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(s.players) { p in
                        NavigationLink { PlayerView(name: p.name) } label: { VStack(spacing: 5) { Avatar(name: p.name, size: 54); Text(p.name).font(.caption).lineLimit(1).frame(maxWidth: 70) } }.buttonStyle(Press())
                    }
                }
            }
        }
    }

    private var controls: some View {
        Rounds {
            Round("Guardar", "square.and.arrow.down.fill", .green) { s.run("save-all", "Mundo guardado") }
            Round("De día", "sun.max.fill", .orange) { s.run("time set day", "Amaneció") }
            Round("De noche", "moon.fill", .indigo) { s.run("time set night", "Anocheció") }
            Round("Despejar", "cloud.sun.fill", .cyan) { s.run("weather clear", "Cielo despejado") }
            Round("Curar a todos", "heart.fill", .pink) { s.run(["effect give @a instant_health 1 10 true", "effect give @a saturation 2 20 true"], "Todos curados") }
            Round("Anuncio", "megaphone.fill", .blue) { if s.online { saying = true } else { s.run([]) } }
            Round("Quitar tirados", "trash.fill", .gray) { s.run("kill @e[type=item]", "Suelo limpio") }
            if s.far { Round("Respaldar", "externaldrive.fill.badge.plus", .teal) { far.order("copia", "Respaldo creado") } }
            else if s.remote { Round("No perder cosas", "backpack.fill", .brown) { s.run("gamerule \(Mc.rule("keep_inventory", "keepInventory")) true", "Nadie pierde sus cosas al morir") } }
            else { Round("Respaldar", "externaldrive.fill.badge.plus", .teal) { Task { await worlds.backup() } } }
        }
    }

    private var shortcuts: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Atajos").font(.title3.bold()).padding(.leading, 4)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
                NavigationLink { FarView() } label: { Tile(icon: "antenna.radiowaves.left.and.right", title: "Control a distancia", color: .blue) }
                NavigationLink { ChatView() } label: { Tile(icon: "bubble.left.and.bubble.right.fill", title: "Chat", color: .green) }
                NavigationLink { WorldView() } label: { Tile(icon: "globe.americas.fill", title: "Control del mundo", color: .green) }
                NavigationLink { ForgeView() } label: { Tile(icon: "hammer.fill", title: "Forja", color: .orange) }
                NavigationLink { ArenaView() } label: { Tile(icon: "flag.checkered", title: "Arena PvP", color: .red) }
                NavigationLink { ProtectionView() } label: { Tile(icon: "shield.fill", title: "Protección", color: .blue) }
                NavigationLink { RulesView() } label: { Tile(icon: "slider.horizontal.3", title: "Reglas del juego", color: .purple) }
                NavigationLink { CommandsView() } label: { Tile(icon: "command", title: "Comandos", color: .indigo) }
                if !s.remote {
                    NavigationLink { PluginsView() } label: { Tile(icon: "puzzlepiece.extension.fill", title: "Plugins", color: .teal) }
                    NavigationLink { WorldsView() } label: { Tile(icon: "externaldrive.fill", title: "Mundos y respaldos", color: .brown) }
                    NavigationLink { ExtrasView() } label: { Tile(icon: "mountain.2.fill", title: "Terrenos y texturas", color: .mint) }
                    NavigationLink { SkinsView() } label: { Tile(icon: "tshirt.fill", title: "Skins", color: .pink) }
                    NavigationLink { AutoView() } label: { Tile(icon: "clock.arrow.2.circlepath", title: "Automático", color: .cyan) }
                    NavigationLink { SitesView() } label: { Tile(icon: "safari.fill", title: "Webs", color: .blue) }
                }
            }
            .buttonStyle(Press())
        }
    }
}

/// Con quién estás conectado a distancia.
struct FarBanner: View {
    @ObservedObject private var far = FarLink.shared
    var body: some View {
        NavigationLink { FarView() } label: {
            HStack(spacing: 13) {
                Badge("antenna.radiowaves.left.and.right", far.status.color, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(far.info.name).font(.headline).foregroundColor(.primary)
                    Text(far.status == .on ? (far.info.full ? "Conectado a distancia" : "Conectado, solo para ver") : far.status == .lost ? "No contesta. ¿Tiene internet y CubeHost abierto?" : far.status.name).font(.footnote).foregroundColor(far.status.color).multilineTextAlignment(.leading).accessibilityIdentifier("enlace")
                }
                Spacer(minLength: 4)
                if far.status == .on, far.info.battery >= 0 {
                    VStack(spacing: 2) { Image(systemName: far.info.charging ? "battery.100.bolt" : far.info.battery < 25 ? "battery.25" : "battery.100").foregroundColor(far.info.battery < 25 && !far.info.charging ? .red : .green); Text("\(far.info.battery) %").font(.caption2.monospacedDigit()).foregroundColor(.secondary) }
                }
                Image(systemName: "chevron.right").font(.footnote.bold()).foregroundColor(.secondary)
            }
            .padding(14).glass(24, tint: far.status.color)
        }
        .buttonStyle(Press())
    }
}

struct Avatar: View {
    let name: String; var size: CGFloat = 40
    @ObservedObject private var skins = Skins.shared
    private var clean: String { name.replacingOccurrences(of: ".", with: "").replacingOccurrences(of: "*", with: "") }
    private var color: Color { [Color.blue, .green, .orange, .purple, .pink, .teal, .indigo, .red][clean.unicodeScalars.reduce(0) { $0 + Int($1.value) } % 8] }
    var body: some View {
        Group {
            if let f = skins.face(name) { Image(uiImage: f).interpolation(.none).resizable().frame(width: size * 0.74, height: size * 0.74).clipShape(RoundedRectangle(cornerRadius: size * 0.12)) }
            else { Text(clean.prefix(1).uppercased()).font(.system(size: size * 0.45, weight: .bold, design: .rounded)).foregroundColor(.white) }
        }
        .frame(width: size, height: size)
            .background(LinearGradient(colors: [color.opacity(0.7), color], startPoint: .top, endPoint: .bottom), in: Circle())
            .overlay(alignment: .bottomTrailing) {
                Image(systemName: name.hasPrefix(".") ? "iphone" : "laptopcomputer").font(.system(size: size * 0.2, weight: .bold)).foregroundColor(.white).padding(size * 0.07).background(Color(.systemGray), in: Circle())
            }
    }
}
