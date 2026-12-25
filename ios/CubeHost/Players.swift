import SwiftUI

struct PlayersView: View {
    @ObservedObject private var s = Server.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var allow = false
    @State private var name = ""
    @State private var bedrock = true

    private var offline: [String] { prefs.c.knownPlayers.filter { n in !s.players.contains { $0.name == n } }.sorted { $0.lowercased() < $1.lowercased() } }
    var body: some View {
        Nav {
            List {
                OfflineNote()
                Section(s.players.isEmpty ? "Conectados" : "Conectados (\(s.players.count) de \(s.maxPlayers))") {
                    if s.players.isEmpty { Text(s.online ? "Nadie todavía. Comparte la dirección desde Servidor." : "Aquí salen los que estén jugando.").foregroundColor(.secondary) }
                    ForEach(s.players) { p in
                        NavigationLink { PlayerView(name: p.name) } label: {
                            HStack(spacing: 13) {
                                Avatar(name: p.name, size: 42)
                                VStack(alignment: .leading) { Text(p.name).font(.body.weight(.semibold)); HStack(spacing: 3) { Text(p.bedrock ? "Bedrock ·" : "Java ·"); Text(p.since, style: .relative) }.font(.footnote).foregroundColor(.secondary) }
                            }
                        }
                        .swipeActions(edge: .trailing) { Button(role: .destructive) { s.run("kick \(p.name) Expulsado", "\(p.name) salió") } label: { Label("Expulsar", systemImage: "door.left.hand.open") } }
                        .swipeActions(edge: .leading) { Button { s.run("effect give \(p.name) instant_health 1 10 true", "Curado") } label: { Label("Curar", systemImage: "heart.fill") }.tint(.pink) }
                    }
                }
                if s.players.count > 0 {
                    Section("Para todos") {
                        Rounds {
                            Round("Supervivencia", "heart.fill", .red) { s.run("gamemode survival @a", "Todos en supervivencia") }
                            Round("Creativo", "paintbrush.pointed.fill", .orange) { s.run("gamemode creative @a", "Todos en creativo") }
                            Round("Aventura", "map.fill", .green) { s.run("gamemode adventure @a", "Todos en aventura") }
                            Round("+10 niveles", "star.fill", .yellow) { s.run("xp add @a 10 levels", "10 niveles a todos") }
                        }
                        .padding(.vertical, 6)
                    }
                }
                if !offline.isEmpty {
                    Section("Ya jugaron antes") {
                        ForEach(offline, id: \.self) { n in NavigationLink { PlayerView(name: n) } label: { HStack(spacing: 13) { Avatar(name: n, size: 34).saturation(0.3); Text(n) } } }
                            .onDelete { i in let q = i.map { offline[$0] }; prefs.c.knownPlayers.removeAll { q.contains($0) } }
                    }
                }
                Section { NavigationLink { VisitsView() } label: { Row(icon: "clock.fill", color: .indigo, title: "Visitas", sub: "Quién entró, cuándo y cuánto ha jugado") } }
                Section("Quién puede entrar") {
                    Button { if s.online { allow = true } else { s.run([]) } } label: { Row(icon: "person.fill.checkmark", color: .green, title: "Permitir a alguien", sub: "Lo agrega a la lista blanca") }
                    Button { s.run("whitelist on", "Solo entran los permitidos") } label: { Row(icon: "lock.fill", color: .blue, title: "Activar lista blanca") }
                    Button { s.run("whitelist off", "Entra cualquiera") } label: { Row(icon: "lock.open.fill", color: .gray, title: "Desactivar lista blanca") }
                }
            }
            .listStyle(.insetGrouped).navigationTitle("Jugadores")
        }
        .sheet(isPresented: $allow) {
            Nav {
                Form {
                    Section { TextField(bedrock ? "Gamertag" : "Nombre en Java", text: $name).disableAutocorrection(true).textInputAutocapitalization(.never) }
                    Picker("Juega en", selection: $bedrock) { Text("Bedrock").tag(true); Text("Java").tag(false) }.pickerStyle(.segmented)
                }
                .navigationTitle("Permitir a alguien").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { allow = false } }
                    ToolbarItem(placement: .confirmationAction) { Button("Permitir") { s.run(bedrock ? "fwhitelist add \(name.trimmed)" : "whitelist add \(name.trimmed)", "\(name.trimmed) ya puede entrar"); allow = false; name = "" }.disabled(name.trimmed.isEmpty) }
                }
            }
            .half()
        }
    }
}

/// Todo lo que se puede hacer con un jugador, por secciones.
struct PlayerView: View {
    let name: String
    @ObservedObject private var s = Server.shared
    @State private var tab = 0
    @State private var health: Double?
    @State private var food: Double?
    @State private var pos: String?
    @State private var danger: (String, [String])?
    @State private var x = ""; @State private var y = "100"; @State private var z = ""
    private var p: Player? { s.players.first { $0.name == name } }
    private var others: [Player] { s.players.filter { $0.name != name } }
    private let tabs = ["Rápido", "Mover", "Objetos", "Control", "Diversión", "Skin", "Permisos"]
    private func r(_ c: String..., note: String? = nil) { s.run(c, note) }

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 10) {
                    Avatar(name: name, size: 92)
                    Text(name).font(.title2.bold())
                    Text((name.hasPrefix(".") ? "Bedrock" : "Java") + (p == nil ? " · no está conectado" : " · jugando")).foregroundColor(.secondary)
                    if let h = health { VStack(spacing: 6) { bar("heart.fill", h / 20, .red); if let f = food { bar("fork.knife", f / 20, .orange) } }.frame(maxWidth: 230) }
                    if let c = pos { Label(c, systemImage: "location.fill").font(.footnote.monospacedDigit()).foregroundColor(.secondary) }
                }
                .frame(maxWidth: .infinity).padding(22).glass(32)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) { ForEach(tabs.indices, id: \.self) { i in Button { withAnimation(.spring(response: 0.35)) { tab = i }; Haptic.tap() } label: { Text(tabs[i]).font(.subheadline.weight(.semibold)).foregroundColor(tab == i ? .white : .primary).padding(.horizontal, 16).padding(.vertical, 9).background(tab == i ? Color.accentColor : Color(.tertiarySystemFill), in: Capsule()) }.buttonStyle(Press()) } }.padding(.horizontal, 2)
                }
                Card { section }
                if p == nil { Text("Solo sirven los permisos y el baneo hasta que entre.").font(.footnote).foregroundColor(.secondary) }
            }
            .padding(16)
        }
        .background(Backdrop(tint: .blue)).navigationBarTitleDisplayMode(.inline)
        .task(id: p?.name) { while !Task.isCancelled, p != nil { await look(); try? await Task.sleep(nanoseconds: 5_000_000_000) } }
        .confirmationDialog(danger?.0 ?? "", isPresented: Binding(get: { danger != nil }, set: { if !$0 { danger = nil } }), titleVisibility: .visible) { Button("Sí, hacerlo", role: .destructive) { if let d = danger { s.run(d.1, "Listo") } } }
    }
    private func bar(_ i: String, _ v: Double, _ c: Color) -> some View {
        HStack { Image(systemName: i).foregroundColor(c).font(.footnote); GeometryReader { g in ZStack(alignment: .leading) { Capsule().fill(c.opacity(0.2)); Capsule().fill(c).frame(width: g.size.width * min(max(v, 0), 1)) } }.frame(height: 8) }
    }
    private func look() async {
        func data(_ k: String) async -> String { (await s.ask("data get entity \(name) \(k)", timeout: 2, quiet: 0.25)).first { $0.contains("entity data") } ?? "" }
        if let m = await data("Health").match("data: ([\\d.]+)f?") { health = Double(m[1]) }
        if let m = await data("foodLevel").match("data: (\\d+)") { food = Double(m[1]) }
        if let m = await data("Pos").match("\\[(-?[\\d.]+)d?, (-?[\\d.]+)d?, (-?[\\d.]+)d?]") { pos = [m[1], m[2], m[3]].map { String(Int(Double($0) ?? 0)) }.joined(separator: ", ") }
    }

    @ViewBuilder private var section: some View {
        switch tab {
        case 0: quick
        case 1: move
        case 2: items
        case 3: control
        case 4: fun
        case 5: PlayerSkin(name: name)
        default: perms
        }
    }
    private var quick: some View {
        Rounds {
            Group {
                Round("Supervivencia", "heart.fill", .red) { r("gamemode survival \(name)", note: "Supervivencia") }
                Round("Creativo", "paintbrush.pointed.fill", .orange) { r("gamemode creative \(name)", note: "Creativo") }
                Round("Aventura", "map.fill", .green) { r("gamemode adventure \(name)", note: "Aventura") }
                Round("Espectador", "eye.fill", .gray) { r("gamemode spectator \(name)", note: "Espectador") }
            }
            Group {
                Round("Curar", "cross.case.fill", .pink) { r("effect give \(name) instant_health 1 10 true", note: "Curado") }
                Round("Alimentar", "fork.knife", .brown) { r("effect give \(name) saturation 2 20 true", note: "Sin hambre") }
                Round("Ver de noche", "moon.stars.fill", .indigo) { r("effect give \(name) night_vision 600 0 true", note: "10 minutos") }
                Round("Velocidad", "hare.fill", .cyan) { r("effect give \(name) speed 300 1 true", note: "5 minutos") }
                Round("Fuerza", "figure.strengthtraining.traditional", .orange) { r("effect give \(name) strength 300 1 true", note: "5 minutos") }
                Round("Resistencia", "shield.fill", .blue) { r("effect give \(name) resistance 300 2 true", note: "5 minutos") }
                Round("Invisible", "eye.slash.fill", .gray) { r("effect give \(name) invisibility 300 0 true", note: "5 minutos") }
                Round("Quitar efectos", "xmark", .gray) { r("effect clear \(name)", note: "Sin efectos") }
            }
        }
    }
    private var move: some View {
        VStack(alignment: .leading, spacing: 16) {
            Rounds {
                Round("Traer a todos aquí", "person.3.fill", .blue) { r("tp @a \(name)", note: "Todos con \(name)") }
                Round("Nether", "flame.fill", .red) { r("execute in minecraft:the_nether run tp \(name) 0 100 0") }
                Round("End", "circle.hexagongrid.fill", .purple) { r("execute in minecraft:the_end run tp \(name) 100 50 0") }
                Round("Mundo normal", "globe.americas.fill", .green) { r("execute in minecraft:overworld run tp \(name) 0 100 0") }
                Round("Su cama aquí", "bed.double.fill", .brown) { r("spawnpoint \(name)", note: "Reaparece aquí") }
                Round("Spawn aquí", "flag.fill", .orange) { r("execute at \(name) run setworldspawn ~ ~ ~", note: "Spawn cambiado") }
            }
            ForEach(others) { o in
                HStack { Avatar(name: o.name, size: 30); Text(o.name).lineLimit(1); Spacer(); Button("Ir con él") { r("tp \(name) \(o.name)") }; Button("Traerlo") { r("tp \(o.name) \(name)") } }.buttonStyle(.bordered).font(.footnote)
            }
            HStack { TextField("X", text: $x); TextField("Y", text: $y); TextField("Z", text: $z); Button("Ir") { r("tp \(name) \(x) \(y) \(z)") }.buttonStyle(.borderedProminent).disabled(Int(x) == nil || Int(y) == nil || Int(z) == nil) }.textFieldStyle(.roundedBorder).keyboardType(.numbersAndPunctuation)
        }
    }
    private var items: some View {
        Rounds {
            Round("Forja", "hammer.fill", .orange) { ForgeState.shared.who = name; Hud.shared.show("Abre Herramientas → Forja", "hammer.fill", .orange) }
            Round("Kit para empezar", "backpack.fill", .brown) { if let k = GameData.shared.kits.first(where: { $0.id == "inicio" }) { s.run(Forge.kit(name, k, clear: false), "Kit dado") } }
            Round("Encantar lo de la mano", "wand.and.stars", .purple) { r(Forge.enchantHeld(name, ["sharpness": 255, "unbreaking": 255, "fire_aspect": 10, "looting": 10]), note: "Encantado") }
            Round("Élitros y cohetes", "wind", .cyan) { r("give \(name) elytra", "give \(name) firework_rocket 64", note: "A volar") }
            Round("Tótem", "heart.circle.fill", .yellow) { r("give \(name) totem_of_undying", note: "Tótem dado") }
            Round("+10 niveles", "star.fill", .green) { r("xp add \(name) 10 levels", note: "+10 niveles") }
            Round("+30 niveles", "star.circle.fill", .green) { r("xp add \(name) 30 levels", note: "+30 niveles") }
            Round("Sin experiencia", "star.slash.fill", .gray) { r("xp set \(name) 0 levels", "xp set \(name) 0 points") }
            Round("Vaciar inventario", "trash.fill", .red) { danger = ("¿Borrar todo el inventario de \(name)?", ["clear \(name)"]) }
        }
    }
    private var control: some View {
        Rounds {
            Round("Congelar", "snowflake", .cyan) { r("attribute \(name) \(Mc.attr("movement_speed")) base set 0", "attribute \(name) \(Mc.attr("jump_strength")) base set 0", note: "Congelado") }
            Round("Descongelar", "figure.walk", .green) { r("attribute \(name) \(Mc.attr("movement_speed")) base set 0.1", "attribute \(name) \(Mc.attr("jump_strength")) base set 0.42", note: "Ya se mueve") }
            Round("Inmortal", "shield.lefthalf.filled", .yellow) { r("effect give \(name) resistance infinite 4 true", "effect give \(name) saturation infinite 0 true", "effect give \(name) fire_resistance infinite 0 true", note: "Inmortal") }
            Round("Quitar inmortal", "shield.slash.fill", .gray) { r("effect clear \(name) resistance", "effect clear \(name) saturation", "effect clear \(name) fire_resistance", note: "Mortal otra vez") }
            Round("Castigar", "lock.fill", .orange) { danger = ("¿Castigar a \(name) 5 minutos? No podrá romper ni pelear.", ["gamemode adventure \(name)", "effect give \(name) slowness 300 3 true", "effect give \(name) mining_fatigue 300 4 true", "effect give \(name) weakness 300 4 true"]) }
            Round("Perdonar", "hand.thumbsup.fill", .green) { r("effect clear \(name)", "gamemode survival \(name)", note: "Perdonado") }
            Round("Expulsar", "door.left.hand.open", .red) { danger = ("¿Sacar a \(name) del servidor?", ["kick \(name) Expulsado"]) }
            Round("Banear", "nosign", .red) { danger = ("¿Banear a \(name)? No podrá volver a entrar.", ["ban \(name) Baneado"]) }
            Round("Desbanear", "checkmark.circle.fill", .green) { r("pardon \(name)", note: "Ya puede volver") }
        }
    }
    private var fun: some View {
        Rounds {
            Group {
                Round("Pequeñito", "minus.magnifyingglass", .cyan) { r("attribute \(name) \(Mc.attr("scale")) base set 0.4") }
                Round("Tamaño normal", "person.fill", .green) { r("attribute \(name) \(Mc.attr("scale")) base set 1") }
                Round("Gigante", "plus.magnifyingglass", .orange) { r("attribute \(name) \(Mc.attr("scale")) base set 2.5") }
                Round("Rayo", "bolt.fill", .yellow) { r("execute at \(name) run summon lightning_bolt ~ ~ ~") }
                Round("Fuegos artificiales", "sparkles", .pink) { r("execute at \(name) run summon firework_rocket ~ ~1 ~ {LifeTime:20}") }
                Round("Lanzar al cielo", "airplane.departure", .blue) { r("effect give \(name) levitation 2 30 true", "effect give \(name) slow_falling 15 0 true") }
            }
            Group {
                Round("Flotar", "cloud.fill", .cyan) { r("effect give \(name) levitation 5 1 true") }
                Round("Saltar alto", "arrow.up.circle.fill", .green) { r("effect give \(name) jump_boost 60 3 true", note: "1 minuto") }
                Round("Lluvia de diamantes", "diamond.fill", .teal) { r("execute at \(name) run summon minecraft:item ~ ~5 ~ {Item:{id:\"minecraft:diamond\",count:16}}") }
                Round("Darle un caballo", "pawprint.fill", .brown) { r("execute at \(name) run summon minecraft:horse ~ ~ ~ {Tame:1b,Variant:2,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}") }
                Round("Jaula de cristal", "square.dashed", .gray) { r("execute at \(name) run fill ~-1 ~-1 ~-1 ~1 ~2 ~1 minecraft:glass hollow") }
                Round("Quitar jaula", "square.slash", .gray) { r("execute at \(name) run fill ~-1 ~-1 ~-1 ~1 ~2 ~1 minecraft:air replace minecraft:glass") }
            }
        }
    }
    private var perms: some View {
        Rounds {
            Round("Hacer admin", "crown.fill", .yellow) { danger = ("¿Hacer admin a \(name)? Podrá usar todos los comandos.", ["op \(name)"]) }
            Round("Quitar admin", "crown", .gray) { r("deop \(name)", note: "Ya no es admin") }
            Round("Permitir siempre", "person.fill.checkmark", .green) { r(name.hasPrefix(".") ? "fwhitelist add \(name.dropFirst())" : "whitelist add \(name)", note: "En la lista blanca") }
            Round("Quitar permiso", "person.fill.xmark", .orange) { r(name.hasPrefix(".") ? "fwhitelist remove \(name.dropFirst())" : "whitelist remove \(name)", note: "Fuera de la lista") }
        }
    }
}
