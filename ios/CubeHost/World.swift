import SwiftUI

struct ToolsView: View {
    @ObservedObject private var s = Server.shared
    var body: some View {
        Nav {
            List {
                OfflineNote()
                Section("El mundo") {
                    NavigationLink { WorldView() } label: { Row(icon: "globe.americas.fill", color: .green, title: "Control del mundo", sub: "Hora, clima, lugares, borde y velocidad") }
                    NavigationLink { RulesView() } label: { Row(icon: "slider.horizontal.3", color: .purple, title: "Reglas del juego", sub: "Con estilos listos para usar") }
                    NavigationLink { ProtectionView() } label: { Row(icon: "shield.fill", color: .blue, title: "Protección", sub: "Ver quién rompió algo y deshacerlo") }
                }
                Section("Tus amigos") {
                    if !s.remote { NavigationLink { JoinView() } label: { Row(icon: "globe", color: .green, title: "Jugar con amigos", sub: "Que entren desde otra casa o ciudad") } }
                    NavigationLink { ChatView() } label: { Row(icon: "bubble.left.and.bubble.right.fill", color: .green, title: "Chat", sub: "Lee y escribe a los que juegan") }
                    NavigationLink { VisitsView() } label: { Row(icon: "clock.fill", color: .indigo, title: "Visitas", sub: "Quién entró y cuánto ha jugado") }
                }
                Section("Para jugar") {
                    NavigationLink { ForgeView() } label: { Row(icon: "hammer.fill", color: .orange, title: "Forja", sub: "Objetos, encantamientos, kits y efectos") }
                    NavigationLink { ArenaView() } label: { Row(icon: "flag.checkered", color: .red, title: "Arena PvP", sub: "Rondas con cuenta atrás y ganador") }
                    NavigationLink { CommandsView() } label: { Row(icon: "command", color: .indigo, title: "Comandos", sub: "Más de 100, sin escribir nada") }
                }
                if !s.remote {
                    Section("Contenido") {
                        NavigationLink { ExtrasView() } label: { Row(icon: "mountain.2.fill", color: .green, title: "Terrenos y texturas", sub: "Biomas, estructuras y paquetes de Bedrock") }
                        NavigationLink { ConvertView() } label: { Row(icon: "arrow.triangle.2.circlepath", color: .teal, title: "Convertidor", sub: "Mundos de Java ⇄ Bedrock") }
                        NavigationLink { SkinsView() } label: { Row(icon: "tshirt.fill", color: .pink, title: "Skins", sub: "Con ropa y accesorios de Bedrock") }
                        NavigationLink { SitesView() } label: { Row(icon: "safari.fill", color: .blue, title: "Webs", sub: "Mapa de tu semilla, plugins, skins…") }
                    }
                    Section("Archivos del servidor") {
                        NavigationLink { PluginsView() } label: { Row(icon: "puzzlepiece.extension.fill", color: .teal, title: "Plugins", sub: "Buscar, instalar y actualizar") }
                        NavigationLink { WorldsView() } label: { Row(icon: "externaldrive.fill", color: .brown, title: "Mundos y respaldos") }
                        NavigationLink { PropertiesView() } label: { Row(icon: "doc.badge.gearshape.fill", color: .gray, title: "Propiedades", sub: "Nombre, dificultad, puertos…") }
                        NavigationLink { FilesView(dir: Paths.server) } label: { Row(icon: "folder.fill", color: .blue, title: "Archivos") }
                        NavigationLink { CheckView() } label: { Row(icon: "stethoscope", color: .red, title: "Diagnóstico y ayuda", sub: "Revisa todo y arréglalo con un toque") }
                    }
                }
            }
            .listStyle(.insetGrouped).navigationTitle("Herramientas")
        }
    }
}

/// Arco del sol: se arrastra para elegir la hora.
struct SunArc: View {
    @Binding var hour: Double
    var done: () -> Void
    private var night: Bool { hour < 5.5 || hour > 18.8 }
    private var sky: [Color] {
        if night { return [Color(red: 0.05, green: 0.07, blue: 0.2), Color(red: 0.14, green: 0.15, blue: 0.38)] }
        if hour < 7.5 || hour > 17 { return [Color(red: 0.36, green: 0.3, blue: 0.62), Color(red: 0.98, green: 0.6, blue: 0.4)] }
        return [Color(red: 0.2, green: 0.55, blue: 0.95), Color(red: 0.6, green: 0.85, blue: 1)]
    }
    var label: String { let h = Int(hour) % 24, m = Int((hour - floor(hour)) * 60); return String(format: "%d:%02d %@", h % 12 == 0 ? 12 : h % 12, m, h < 12 ? "a. m." : "p. m.") }
    var body: some View {
        GeometryReader { g in
            let w = g.size.width, r = min(w * 0.4, 150), c = CGPoint(x: w / 2, y: r + 34)
            let a = Double.pi * (1 - hour / 24)
            ZStack {
                LinearGradient(colors: sky, startPoint: .top, endPoint: .bottom)
                if night { ForEach(0..<18, id: \.self) { i in Circle().fill(.white.opacity(0.7)).frame(width: CGFloat(1 + i % 3)).position(x: w * CGFloat((i * 37) % 100) / 100, y: CGFloat((i * 53) % 90) + 8) } }
                Path { p in p.addArc(center: c, radius: r, startAngle: .degrees(180), endAngle: .degrees(0), clockwise: false) }.stroke(.white.opacity(0.45), style: StrokeStyle(lineWidth: 3, lineCap: .round, dash: [1, 9]))
                Image(systemName: night ? "moon.fill" : "sun.max.fill").font(.system(size: 34)).foregroundColor(night ? .white : .yellow).shadow(color: (night ? Color.white : .yellow).opacity(0.8), radius: 12)
                    .position(x: c.x + r * CGFloat(cos(a)), y: c.y - r * CGFloat(sin(a)))
                Text(label).font(.system(size: 30, weight: .bold, design: .rounded)).foregroundColor(.white).shadow(radius: 4).position(x: w / 2, y: c.y - r * 0.32)
                Text("Arrastra para cambiar la hora").font(.caption).foregroundColor(.white.opacity(0.85)).position(x: w / 2, y: c.y - r * 0.32 + 28)
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onChanged { v in
                let ang = atan2(Double(c.y - v.location.y), Double(v.location.x - c.x))
                let k = ang < -Double.pi / 2 ? Double.pi : max(0, ang)
                let h = min(23.75, max(0, (1 - k / Double.pi) * 24))
                let q = (h * 4).rounded() / 4
                if q != hour { hour = q; UISelectionFeedbackGenerator().selectionChanged() }
            }.onEnded { _ in done() })
        }
        .frame(height: 196).clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous)).animation(.easeInOut(duration: 0.35), value: night)
        .accessibilityElement().accessibilityLabel("Hora").accessibilityValue(label).accessibilityAdjustableAction { d in hour = min(23, max(0, hour + (d == .increment ? 1 : -1))); done() }
    }
}

struct WorldView: View {
    @ObservedObject private var s = Server.shared
    @State private var hour = 12.0
    @State private var who = ""
    @State private var place: Place = Places.all[0]
    @State private var picking = false
    @State private var searching = false
    @State private var found: (String, String, String?)?
    @State private var speed = 20.0
    @State private var border = 1000.0
    @State private var difficulty = 2
    @State private var confirm = false
    private var cycle: String { Mc.rule("advance_time", "doDaylightCycle") }

    var body: some View {
        List {
            OfflineNote()
            Section { SunArc(hour: $hour) { s.run("time set \((Int(hour * 1000) + 18000) % 24000)", "Son las \(label)") }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            Section {
                Rounds {
                    Round("Siempre de día", "sun.max.circle.fill", .orange) { s.run(["time set noon", "gamerule \(cycle) false"], "El sol ya no se mueve") }
                    Round("Siempre de noche", "moon.circle.fill", .indigo) { s.run(["time set midnight", "gamerule \(cycle) false"], "Noche eterna") }
                    Round("Que avance", "play.circle.fill", .green) { s.run("gamerule \(cycle) true", "El tiempo avanza") }
                    Round("Saltar 1 día", "forward.end.fill", .gray) { s.run("time add 24000", "Pasó un día") }
                }
                .padding(.vertical, 6)
            }
            Section("Clima") {
                Rounds {
                    Round("Despejado", "sun.max.fill", .orange) { s.run("weather clear", "Despejado") }
                    Round("Lluvia", "cloud.rain.fill", .blue) { s.run("weather rain", "Está lloviendo") }
                    Round("Tormenta", "cloud.bolt.rain.fill", .purple) { s.run("weather thunder", "Tormenta") }
                    Round("Rayo", "bolt.fill", .yellow) { s.run(who.isEmpty ? "summon minecraft:lightning_bolt 0 100 0" : "execute at \(who) run summon minecraft:lightning_bolt ~ ~ ~", "Cayó un rayo") }
                }
                .padding(.vertical, 6)
            }
            Section("Dificultad") {
                Picker("Dificultad", selection: $difficulty) { Text("Pacífico").tag(0); Text("Fácil").tag(1); Text("Normal").tag(2); Text("Difícil").tag(3) }.pickerStyle(.segmented)
                    .onChange(of: difficulty) { d in s.run("difficulty \(["peaceful", "easy", "normal", "hard"][d])", "Dificultad cambiada") }
            }
            places
            Section { VStack(alignment: .leading) { HStack { Text("Velocidad del juego"); Spacer(); Text(speed == 20 ? "Normal" : String(format: "×%.1f", speed / 20)).foregroundColor(.secondary) }; Slider(value: $speed, in: 5...60, step: 5) { e in if !e { s.run("tick rate \(Int(speed))", "Velocidad cambiada") } } }
                Button { speed = 20; s.run(["tick rate 20", "tick unfreeze"], "Velocidad normal") } label: { Row(icon: "arrow.counterclockwise", color: .green, title: "Volver a la normal") }
                Button { s.run("tick freeze", "El mundo está en pausa") } label: { Row(icon: "pause.fill", color: .cyan, title: "Pausar el mundo", sub: "Todo se detiene menos los jugadores") }
            } header: { Text("Tiempo") }
            Section { VStack(alignment: .leading) { HStack { Text("Tamaño"); Spacer(); Text("\(Int(border)) bloques").foregroundColor(.secondary) }; Slider(value: $border, in: 50...10000, step: 50) }
                Button { s.run(["\(who.isEmpty ? "" : "execute at \(who) run ")worldborder center \(who.isEmpty ? "0 0" : "~ ~")", "worldborder set \(Int(border))"], "Borde puesto") } label: { Row(icon: "square.dashed", color: .blue, title: "Poner borde", sub: who.isEmpty ? "Centrado en 0, 0" : "Centrado en \(who)") }
                Button { s.run("worldborder set 59999968", "Sin borde") } label: { Row(icon: "xmark", color: .gray, title: "Quitar borde") }
            } header: { Text("Borde del mundo") }
            Section("Limpiar") {
                Button { s.run("kill @e[type=item]", "Suelo limpio") } label: { Row(icon: "shippingbox.fill", color: .orange, title: "Objetos tirados") }
                Button { s.run(["kill @e[type=experience_orb]", "kill @e[type=arrow]"], "Listo") } label: { Row(icon: "circle.dotted", color: .green, title: "Orbes y flechas") }
                Button { confirm = true } label: { Row(icon: "ladybug.fill", color: .red, title: "Monstruos", sub: "Zombis, creepers, arañas…") }
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Control del mundo").navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $picking) { PlacePicker(place: $place) { found = nil } }
        .confirmationDialog("¿Quitar los monstruos cargados?", isPresented: $confirm, titleVisibility: .visible) { Button("Quitar", role: .destructive) { s.run(["zombie", "skeleton", "creeper", "spider", "cave_spider", "enderman", "witch", "slime", "phantom", "drowned", "husk", "stray", "bogged", "pillager", "zombie_villager"].map { "kill @e[type=\($0)]" }, "Sin monstruos") } }
        .task(id: s.online) { await load() }
    }
    private var label: String { SunArc(hour: .constant(hour), done: {}).label }
    private var places: some View {
        Section("Buscar lugares") {
            WhoPicker(who: $who, everyone: false, spawn: true)
            Button { picking = true } label: { HStack { Row(icon: place.icon, color: .teal, title: place.name, sub: "¿Qué buscas?"); Image(systemName: "chevron.right").font(.footnote.bold()).foregroundColor(Color(.tertiaryLabel)) } }
            Button { Task { await locate() } } label: { HStack { Spacer(); if searching { ProgressView() } else { Label("Buscar el más cercano", systemImage: "location.magnifyingglass").font(.headline) }; Spacer() } }.disabled(searching)
            if let f = found {
                VStack(alignment: .leading, spacing: 10) {
                    Label("\(f.0) a \(f.2 ?? "?") bloques", systemImage: "mappin.circle.fill").font(.headline).foregroundColor(.green)
                    Text(f.1.replacingOccurrences(of: " ~ ", with: " · Z ").replacingOccurrences(of: "X", with: "X ")).font(.subheadline.monospacedDigit()).foregroundColor(.secondary)
                    HStack { if !who.isEmpty { Button("Llevar a \(who)") { go(who, f.1) } }; Button("Llevar a todos") { go("@a", f.1) } }.buttonStyle(.borderedProminent)
                }
                .padding(.vertical, 6)
            }
        }
    }
    private func go(_ w: String, _ c: String) {
        let n = c.components(separatedBy: CharacterSet(charactersIn: "-0123456789").inverted).filter { !$0.isEmpty }
        guard n.count >= 2 else { return }
        s.run(["tp \(w) \(n[0]) 200 \(n[n.count - 1])", "effect give \(w) minecraft:slow_falling 30 0 true"], "En camino, con caída lenta")
    }
    private func locate() async {
        guard s.online else { s.run([]); return }
        searching = true; found = nil; defer { searching = false }
        let at = who.isEmpty ? "" : "execute at \(who) run "
        let o = await s.ask("\(at)locate \(place.biome ? "biome" : "structure") \(place.id)", timeout: 25) { $0.has("nearest|could not find|There is no|Unknown") }
        if let m = o.joined(separator: " ").match("\\[(-?\\d+), (~|-?\\d+), (-?\\d+)](?:.*?\\((\\d+) block)?") { found = (place.name, "X\(m[1]) ~ \(m[3])", m[4].isEmpty ? nil : m[4]); Haptic.ok() }
        else { Hud.shared.bad("No hay \(place.name.lowercased()) cerca") }
    }
    private func load() async {
        guard s.online else { return }
        // 26.x cambió "daytime" por la línea de tiempo "day"
        if let m = (await s.ask(Mc.version.hasPrefix("1.") ? "time query daytime" : "time query day", timeout: 2)).joined(separator: " ").match("(?:time is|is at) (\\d+)"), let t = Int(m[1]) { hour = Double((t + 6000) % 24000) / 1000 }
        let d = (await s.ask("difficulty", timeout: 2)).joined().lowercased()
        if let i = ["peaceful", "easy", "normal", "hard"].firstIndex(where: { d.contains($0) }), i != difficulty { difficulty = i }
    }
}

struct PlacePicker: View {
    @Binding var place: Place; let done: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var q = ""
    var body: some View {
        Nav {
            List {
                ForEach([false, true], id: \.self) { b in
                    Section(b ? "Biomas" : "Estructuras") {
                        ForEach(Places.all.filter { $0.biome == b && (q.isEmpty || $0.name.localizedCaseInsensitiveContains(q)) }) { p in
                            Button { place = p; done(); Haptic.tap(); dismiss() } label: { HStack { Row(icon: p.icon, color: b ? .green : .teal, title: p.name); if p == place { Image(systemName: "checkmark").foregroundColor(.accentColor) } } }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped).searchable(text: $q, prompt: "Buscar").navigationTitle("¿Qué buscas?").navigationBarTitleDisplayMode(.inline)
        }
        .half()
    }
}

struct RulesView: View {
    @ObservedObject private var s = Server.shared
    @State private var values: [String: String] = [:]
    @State private var missing: Set<String> = []
    @State private var loading = false
    @State private var asking: Preset?
    @State private var q = ""
    private func cmd(_ r: Rule, _ v: String) -> String {
        let old = Mc.before("1.21.11") && r.legacy != nil
        let val = old && r.inverted ? (v == "true" ? "false" : "true") : v
        return "gamerule \(old ? r.legacy! : r.name) \(val)"
    }
    var body: some View {
        List {
            OfflineNote()
            if q.isEmpty {
                Section("Estilos listos") {
                    ForEach(GameData.shared.presets) { p in Button { if s.online { asking = p } else { s.run([]) } } label: { Row(icon: ["Normal": "gamecontroller.fill", "Entre amigos": "person.2.fill", "Construir": "hammer.fill", "Difícil": "flame.fill", "PvP": "flag.checkered", "Ahorrar batería": "battery.100"][p.name] ?? "star.fill", color: .purple, title: p.name, sub: p.desc) } }
                }
            }
            ForEach(GameData.shared.rules) { g in
                let rs = g.rules.filter { !missing.contains($0.name) }.filter { q.isEmpty || $0.title.localizedCaseInsensitiveContains(q) || $0.desc.localizedCaseInsensitiveContains(q) }
                if !rs.isEmpty { Section { ForEach(rs) { r in rule(r) } } header: { Label(g.name, systemImage: g.icon) } }
            }
        }
        .listStyle(.insetGrouped).searchable(text: $q, prompt: "Buscar una regla").navigationTitle("Reglas del juego").navigationBarTitleDisplayMode(.inline)
        .toolbar { if loading { ProgressView() } }
        .confirmationDialog("¿Usar el estilo \(asking?.name ?? "")?", isPresented: Binding(get: { asking != nil }, set: { if !$0 { asking = nil } }), titleVisibility: .visible) {
            Button("Usar") { if let p = asking { let all = GameData.shared.rules.flatMap(\.rules); s.run(p.values.compactMap { k, v in all.first { $0.name == k }.map { cmd($0, v) } }, "Estilo \(p.name) puesto"); values.merge(p.values) { $1 } } }
        } message: { Text(asking?.desc ?? "") }
        .task(id: s.online) { await load() }
    }
    @ViewBuilder private func rule(_ r: Rule) -> some View {
        let v = values[r.name] ?? r.default
        VStack(alignment: .leading, spacing: 2) {
            if r.number {
                Stepper(value: Binding(get: { Int(v) ?? 0 }, set: { n in values[r.name] = "\(n)"; s.run(cmd(r, "\(n)")) }), in: 0...1000) { HStack { Text(r.title); Spacer(); Text(v).foregroundColor(.secondary) } }
            } else {
                Toggle(r.title, isOn: Binding(get: { v == "true" }, set: { b in if s.run(cmd(r, "\(b)")) { values[r.name] = "\(b)" } }))
            }
            if !r.desc.isEmpty { Text(r.desc).font(.footnote).foregroundColor(.secondary) }
        }
        .disabled(!s.online)
    }
    private func load() async {
        guard s.online, values.isEmpty else { return }
        loading = true; defer { loading = false }
        let old = Mc.before("1.21.11")
        if s.far {
            // A distancia se preguntan todas juntas: una por una tardaría mucho
            let all = GameData.shared.rules.flatMap(\.rules), named = all.map { (old ? ($0.legacy ?? $0.name) : $0.name, $0) }
            for i in stride(from: 0, to: named.count, by: 25) {
                let part = named[i..<min(i + 25, named.count)]
                for l in await FarLink.shared.command(part.map { "gamerule " + $0.0 }, 4, 0.5, echo: false) {
                    guard let m = l.match("rule (?:minecraft:)?(\\S+) .*?(true|false|\\d+)\\s*$"), let r = part.first(where: { $0.0 == m[1] })?.1 else { continue }
                    values[r.name] = old && r.inverted ? (m[2] == "true" ? "false" : "true") : m[2]
                }
            }
            return
        }
        for r in GameData.shared.rules.flatMap(\.rules) {
            if Task.isCancelled { return }
            let n = old ? (r.legacy ?? r.name) : r.name
            let a = (await s.ask("gamerule \(n)", timeout: 1.2, settle: 0) { $0.has("Game ?rule |Incorrect argument") }).joined(separator: " ")
            if a.contains("Incorrect argument") { missing.insert(r.name); continue }
            guard let m = a.match("(?:set to|is|:) ?(true|false|\\d+)") else { continue }
            values[r.name] = old && r.inverted ? (m[1] == "true" ? "false" : "true") : m[1]
        }
    }
}
