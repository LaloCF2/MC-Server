import SwiftUI

@MainActor final class ForgeState: ObservableObject { static let shared = ForgeState(); @Published var who = "@a" }

struct ForgeView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var st = ForgeState.shared
    @EnvironmentObject private var prefs: Prefs
    @State private var tab = 0
    @State private var f = Forged(item: "netherite_sword", enchants: ["sharpness": 5, "unbreaking": 3])
    @State private var picking = false
    @State private var enchanting = false
    @State private var powers = false
    @State private var effects = false
    @State private var kit: Kit?
    @State private var clear = false
    private var def: ItemDef? { Forge.def(f.item) }
    private var potion: Bool { def?.kind == "POTION" }

    var body: some View {
        List {
            OfflineNote()
            Section { Picker("", selection: $tab) { Text("Crear").tag(0); Text("Kits").tag(1); Text("Efectos").tag(2) }.pickerStyle(.segmented); WhoPicker(who: $st.who) }
            if tab == 0 { create } else if tab == 1 { kits } else { fx }
        }
        .listStyle(.insetGrouped).navigationTitle("Forja").navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $picking) { ItemPicker(item: $f.item) { f.count = Forge.defaultCount(f.item); f.enchants = f.enchants.filter { k, _ in Forge.suggested(f.item).contains { $0.id == k } }; if !potion { f.effects = [] } } }
        .sheet(isPresented: $enchanting) { EnchantSheet(item: f.item, values: $f.enchants) }
        .sheet(isPresented: $powers) { PowerSheet(attrs: $f.attrs) }
        .sheet(isPresented: $effects) { EffectSheet(list: $f.effects) }
        .sheet(item: $kit) { k in KitSheet(kit: k, clear: $clear) { s.run(Forge.kit(st.who, k, clear: clear), "Kit \(k.name) entregado") } }
    }

    private var preview: some View {
        VStack(spacing: 10) {
            Badge(Forge.symbol(f.item), Forge.tint(f.item), size: 84).shadow(color: Forge.tint(f.item).opacity(0.5), radius: f.glint || !f.enchants.isEmpty ? 18 : 0)
            Text(f.name.isEmpty ? Forge.name(f.item) : f.name).font(.title3.bold()).foregroundColor(f.name.isEmpty ? .primary : Mc.color(f.color))
            VStack(spacing: 2) {
                ForEach(f.enchants.sorted { $0.key < $1.key }, id: \.key) { k, v in Text("\(Forge.ench(k)) \(Forge.roman(v))").foregroundColor(.secondary) }
                ForEach(f.effects, id: \.self) { e in Text("\(Forge.effect(e.id)) \(Forge.roman(e.level)) · \(e.seconds == 0 ? "sin fin" : "\(e.seconds) s")").foregroundColor(.pink) }
                ForEach(f.attrs, id: \.self) { a in Text("+\(a.amount.formatted()) \(Forge.attr(a.id))").foregroundColor(.blue) }
                if f.unbreakable { Text("Irrompible").foregroundColor(.teal) }
            }
            .font(.footnote)
        }
        .frame(maxWidth: .infinity).padding(.vertical, 12)
    }
    @ViewBuilder private var create: some View {
        Section { preview }
        Section {
            nav("Objeto", Forge.name(f.item), "cube.fill", .indigo) { picking = true }
            if potion { nav("Efectos de la poción", f.effects.isEmpty ? "Ninguno" : "\(f.effects.count)", "testtube.2", .pink) { effects = true } }
            else { nav("Encantamientos", f.enchants.isEmpty ? "Ninguno" : "\(f.enchants.count)", "wand.and.stars", .purple) { enchanting = true } }
            nav("Poderes", f.attrs.isEmpty ? "Ninguno" : "\(f.attrs.count)", "bolt.fill", .orange) { powers = true }
        }
        Section("Detalles") {
            TextField("Nombre (opcional)", text: $f.name)
            if !f.name.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) { HStack(spacing: 12) { ForEach(GameData.shared.colors) { c in Circle().fill(Mc.color(c.id)).frame(width: 32, height: 32).overlay(Circle().strokeBorder(Color.primary, lineWidth: f.color == c.id ? 3 : 0)).onTapGesture { f.color = c.id; Haptic.tap() }.accessibilityLabel(c.name) } }.padding(.vertical, 4) }
            }
            TextField("Descripción (opcional)", text: Binding(get: { f.lore.first ?? "" }, set: { f.lore = $0.isEmpty ? [] : [$0] }))
            Toggle("Irrompible", isOn: $f.unbreakable); Toggle("Brillo", isOn: $f.glint)
            Stepper("Cantidad: \(f.count)", value: $f.count, in: 1...640)
        }
        Section { Big("Dar a \(st.who == "@a" ? "todos" : st.who)", "gift.fill") { s.run(Forge.give(st.who, f), "Entregado") }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
        Section { Button { saveKit() } label: { Row(icon: "square.and.arrow.down.fill", color: .green, title: "Guardar en mis kits") } }
    }
    private func saveKit() {
        let n = f.name.isEmpty ? Forge.name(f.item) : f.name
        prefs.c.customKits.append(Kit(id: UUID().uuidString, name: n, icon: "star.fill", desc: "Hecho por ti", items: [f], effects: [], group: "Mis kits"))
        Hud.shared.show("Guardado en Kits"); Haptic.ok()
    }
    private func nav(_ t: String, _ v: String, _ i: String, _ c: Color, _ a: @escaping () -> Void) -> some View {
        Button(action: a) { HStack { Row(icon: i, color: c, title: t, value: v); Image(systemName: "chevron.right").font(.footnote.bold()).foregroundColor(Color(.tertiaryLabel)) } }
    }
    @ViewBuilder private var kits: some View {
        if !prefs.c.customKits.isEmpty {
            Section("Mis kits") { ForEach(prefs.c.customKits) { k in Button { kit = k } label: { Row(icon: k.icon, color: .yellow, title: k.name, sub: k.desc) } }.onDelete { prefs.c.customKits.remove(atOffsets: $0) } }
        }
        ForEach(["PvP", "Divertidos", "Trabajo"], id: \.self) { g in
            Section(g) { ForEach(GameData.shared.kits.filter { $0.group == g }) { k in Button { kit = k } label: { Row(icon: k.icon, color: g == "PvP" ? .red : g == "Trabajo" ? .brown : .pink, title: k.name, sub: k.desc) } } }
        }
    }
    @State private var level = 1.0
    @State private var secs = 300
    @ViewBuilder private var fx: some View {
        Section {
            VStack(alignment: .leading) { Text("Nivel \(Forge.roman(Int(level)))"); Slider(value: $level, in: 1...10, step: 1) }
            Picker("Duración", selection: $secs) { Text("30 s").tag(30); Text("5 min").tag(300); Text("30 min").tag(1800); Text("Sin fin").tag(0) }.pickerStyle(.segmented)
            Button { s.run("effect clear \(st.who)", "Sin efectos") } label: { Row(icon: "xmark", color: .gray, title: "Quitar todos los efectos") }
        }
        Section("Toca uno para darlo") {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), spacing: 8)], spacing: 8) {
                ForEach(GameData.shared.effects) { e in
                    Button { s.run(Forge.effect(st.who, Fx(id: e.id, level: Int(level), seconds: secs)), e.name) } label: { Text(e.name).font(.footnote.weight(.semibold)).lineLimit(2).frame(maxWidth: .infinity, minHeight: 44).background(Color.pink.opacity(0.13), in: RoundedRectangle(cornerRadius: 14, style: .continuous)) }.buttonStyle(Press())
                }
            }
            .padding(.vertical, 6)
        }
    }
}

struct ItemPicker: View {
    @Binding var item: String; let done: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var q = ""
    var body: some View {
        Nav {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    ForEach(Forge.kinds, id: \.0) { k in
                        let l = GameData.shared.items.filter { $0.kind == k.0 && (q.isEmpty || $0.name.localizedCaseInsensitiveContains(q)) }
                        if !l.isEmpty {
                            Label(k.1, systemImage: k.2).font(.headline)
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 88), spacing: 10, alignment: .top)], spacing: 14) {
                                ForEach(l) { d in
                                    Button { item = d.id; done(); Haptic.tap(); dismiss() } label: {
                                        VStack(spacing: 6) { Badge(Forge.symbol(d.id), Forge.tint(d.id), size: 54).overlay(RoundedRectangle(cornerRadius: 15, style: .continuous).strokeBorder(Color.accentColor, lineWidth: item == d.id ? 3 : 0).padding(-4)); Text(d.name).font(.caption2).foregroundColor(.primary).multilineTextAlignment(.center).lineLimit(2).frame(height: 28, alignment: .top) }
                                    }.buttonStyle(Press())
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .searchable(text: $q, prompt: "Buscar objeto").navigationTitle("Elige el objeto").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } } }
        }
    }
}

struct EnchantSheet: View {
    let item: String; @Binding var values: [String: Int]
    @Environment(\.dismiss) private var dismiss
    @State private var all = false
    var body: some View {
        Nav {
            List {
                Section {
                    HStack { Button("Al máximo del juego") { for e in Forge.suggested(item) { values[e.id] = e.max }; Haptic.ok() }; Spacer(); Button("Todo a 255") { for e in Forge.suggested(item) { values[e.id] = e.max == 1 ? 1 : 255 }; Haptic.ok() }; Spacer(); Button("Quitar", role: .destructive) { values = [:] } }.font(.subheadline.bold()).buttonStyle(.borderless)
                    Toggle("Mostrar todos los encantamientos", isOn: $all)
                }
                Section {
                    ForEach(all ? GameData.shared.enchants : Forge.suggested(item)) { e in
                        let v = values[e.id] ?? 0
                        VStack(alignment: .leading, spacing: 6) {
                            HStack { Text(e.name).fontWeight(v > 0 ? .semibold : .regular); Spacer(); Text(v == 0 ? "–" : Forge.roman(v)).foregroundColor(v > e.max ? .orange : .secondary).monospacedDigit() }
                            if e.max == 1 { Toggle("Activado", isOn: Binding(get: { v > 0 }, set: { values[e.id] = $0 ? 1 : nil })).labelsHidden() }
                            else { Slider(value: Binding(get: { sqrt(Double(v) / 255) }, set: { let n = Int(($0 * $0 * 255).rounded()); values[e.id] = n == 0 ? nil : n }), in: 0...1) }
                        }
                    }
                } footer: { Text("En naranja: más fuerte que en el juego normal.") }
            }
            .listStyle(.insetGrouped).navigationTitle("Encantamientos").navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
        }
    }
}

struct PowerSheet: View {
    @Binding var attrs: [Attr]
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        Nav {
            List(GameData.shared.attrs) { a in
                let i = attrs.firstIndex { $0.id == a.id }
                VStack(alignment: .leading, spacing: 6) {
                    Toggle(isOn: Binding(get: { i != nil }, set: { on in if on { attrs.append(Attr(id: a.id, amount: a.amount)) } else { attrs.removeAll { $0.id == a.id } } })) { VStack(alignment: .leading) { Text(a.name); Text(a.hint).font(.footnote).foregroundColor(.secondary) } }
                    if let i = i { HStack { Slider(value: Binding(get: { i < attrs.count ? attrs[i].amount : 0 }, set: { if i < attrs.count { attrs[i].amount = ($0 * 100).rounded() / 100 } }), in: 0...max(a.amount * 5, 1)); Text(attrs[i].amount.formatted()).monospacedDigit().frame(width: 56, alignment: .trailing) } }
                }
            }
            .listStyle(.insetGrouped).navigationTitle("Poderes").navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
        }
    }
}

struct EffectSheet: View {
    @Binding var list: [Fx]
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        Nav {
            List(GameData.shared.effects) { e in
                let i = list.firstIndex { $0.id == e.id }
                VStack(alignment: .leading) {
                    Toggle(e.name, isOn: Binding(get: { i != nil }, set: { on in if on { list.append(Fx(id: e.id, level: 1, seconds: 60)) } else { list.removeAll { $0.id == e.id } } }))
                    if let i = i {
                        Stepper("Nivel \(Forge.roman(list[i].level))", value: Binding(get: { i < list.count ? list[i].level : 1 }, set: { if i < list.count { list[i].level = $0 } }), in: 1...20)
                        Stepper("\(list[i].seconds) segundos", value: Binding(get: { i < list.count ? list[i].seconds : 1 }, set: { if i < list.count { list[i].seconds = $0 } }), in: 1...3600, step: 15)
                    }
                }
            }
            .listStyle(.insetGrouped).navigationTitle("Efectos").navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
        }
    }
}

struct KitSheet: View {
    let kit: Kit; @Binding var clear: Bool; let give: () -> Void
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        Nav {
            List {
                Section { VStack(spacing: 8) { Badge(kit.icon, .red, size: 64); Text(kit.desc).foregroundColor(.secondary).multilineTextAlignment(.center) }.frame(maxWidth: .infinity).padding(.vertical, 8) }
                Section("Trae") {
                    ForEach(kit.items, id: \.self) { i in Row(icon: Forge.symbol(i.item), color: Forge.tint(i.item), title: i.name.isEmpty ? Forge.name(i.item) : i.name, sub: i.enchants.sorted { $0.key < $1.key }.map { "\(Forge.ench($0.key)) \(Forge.roman($0.value))" }.joined(separator: ", "), value: i.count > 1 ? "×\(i.count)" : nil) }
                    ForEach(kit.effects, id: \.self) { e in Row(icon: "sparkles", color: .pink, title: "\(Forge.effect(e.id)) \(Forge.roman(e.level))") }
                }
                Section { Toggle("Vaciar inventario antes", isOn: $clear); Big("Dar kit", "gift.fill", .red) { give(); dismiss() }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            }
            .listStyle(.insetGrouped).navigationTitle(kit.name).navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } } }
        }
        .half()
    }
}

/// Rondas que la app vigila sola.
@MainActor final class Arena: ObservableObject {
    static let shared = Arena()
    @Published var running = false
    @Published var alive: Int?
    @Published var left: Int?
    private var task: Task<Void, Never>?
    private var shrunk = false
    private let s = Server.shared
    private func q(_ c: String) { s.send(c, echo: false) }

    func start(kit: Kit?, elimination: Bool, minutes: Int, shrink: Bool, prize: Bool, size: Int) {
        guard s.run(["gamemode survival @a", "effect clear @a", "effect give @a minecraft:instant_health 1 20 true", "effect give @a minecraft:saturation 1 20 true"]) else { return }
        task?.cancel(); running = true; alive = nil; left = minutes > 0 ? minutes * 60 : nil; shrunk = shrink
        if let k = kit { Forge.kit("@a", k, clear: true).forEach(q) }
        q("scoreboard objectives add cubehost_muertes deathCount \(Mc.text("Muertes", "red"))"); q("scoreboard players reset @a cubehost_muertes")
        task = Task {
            q("title @a times 0 20 5")
            for n in [3, 2, 1] { q("title @a title \(Mc.text("\(n)", "gold", bold: true))"); q("execute as @a at @s run playsound minecraft:block.note_block.pling master @s ~ ~ ~ 1 1"); try? await Task.sleep(nanoseconds: 1_000_000_000); if Task.isCancelled { return } }
            q("title @a title \(Mc.text("¡A PELEAR!", "red", bold: true))")
            if shrink { q("worldborder set 8 \(minutes > 0 ? minutes * 60 : size * 3)") }
            let end = Date().addingTimeInterval(Double(minutes * 60)); var tick = 0
            while !Task.isCancelled, s.online {
                try? await Task.sleep(nanoseconds: 1_000_000_000); tick += 1
                if minutes > 0 {
                    let l = max(0, Int(end.timeIntervalSinceNow.rounded())); left = l
                    q("title @a actionbar \(Mc.text(String(format: "%d:%02d", l / 60, l % 60), l < 60 ? "red" : "gold"))")
                    if (1...5).contains(l) { q("title @a title \(Mc.text("\(l)", "red"))") }
                }
                if elimination {
                    q("execute as @a[gamemode=!spectator,scores={cubehost_muertes=1..}] run gamemode spectator @s")
                    if tick % 3 == 0 {
                        let o = (await s.ask("execute if entity @a[gamemode=!spectator]", timeout: 1.5, quiet: 0.2)).joined(separator: " ")
                        alive = o.match("count: ?(\\d+)").flatMap { Int($0[1]) } ?? (o.lowercased().contains("failed") ? 0 : alive)
                        if let a = alive, a <= 1, s.players.count > 1 { await winner(prize); return }
                    }
                }
                if minutes > 0, left == 0 { q("title @a title \(Mc.text("¡Tiempo!"))"); if elimination { await winner(prize) } else { finish() }; return }
            }
            running = false
        }
    }
    private func winner(_ prize: Bool) async {
        q("execute as @a[gamemode=!spectator] run title @a title [{\"selector\":\"@s\",\"color\":\"gold\"},{\"text\":\" ¡gana!\",\"color\":\"yellow\"}]")
        q("execute as @a[gamemode=!spectator] at @s run summon minecraft:firework_rocket ~ ~1 ~ {LifeTime:20}")
        if prize { q("give @a[gamemode=!spectator] minecraft:diamond 5") }
        try? await Task.sleep(nanoseconds: 4_000_000_000)
        finish()
    }
    func finish() {
        task?.cancel(); task = nil; running = false; alive = nil; left = nil
        q("gamemode survival @a[gamemode=spectator]"); q("effect give @a minecraft:instant_health 1 20 true")
        if shrunk { q("worldborder set 59999968") }
        Hud.shared.show("Ronda terminada", "flag.checkered")
    }
}

struct ArenaView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var a = Arena.shared
    @State private var kit = GameData.shared.kits.first { $0.id == "guerrero" }
    @State private var pick = false
    @State private var elimination = true
    @State private var prize = true
    @State private var shrink = false
    @State private var minutes = 0
    @State private var size = 60.0
    @State private var host = ""
    var body: some View {
        List {
            OfflineNote()
            if a.running {
                Section {
                    VStack(spacing: 8) {
                        Text("Ronda en curso").font(.headline).foregroundColor(.red)
                        if let l = a.left { Text(String(format: "%d:%02d", l / 60, l % 60)).font(.system(size: 54, weight: .bold, design: .rounded)).monospacedDigit() }
                        if let n = a.alive { Text("Quedan \(n) en pie").foregroundColor(.secondary) }
                    }
                    .frame(maxWidth: .infinity).padding(.vertical, 10)
                    Big("Terminar ronda", "stop.fill", .gray) { a.finish() }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                }
            } else {
                Section { Button { pick = true } label: { HStack { Row(icon: kit?.icon ?? "xmark", color: .red, title: kit?.name ?? "Sin kit", sub: kit?.desc ?? "Cada quien pelea con lo suyo"); Image(systemName: "chevron.up.chevron.down").foregroundColor(.secondary) } } } header: { Text("Kit de la ronda") }
                Section("Reglas") {
                    Toggle(isOn: $elimination) { Row(icon: "figure.fall", color: .orange, title: "Eliminación", sub: "Al morir pasas a espectador") }
                    Toggle(isOn: $shrink) { Row(icon: "arrow.down.right.and.arrow.up.left", color: .purple, title: "Zona que se cierra", sub: "El borde se hace chico") }
                    Toggle(isOn: $prize) { Row(icon: "trophy.fill", color: .yellow, title: "Premio al ganador", sub: "5 diamantes") }
                    Picker("Tiempo", selection: $minutes) { Text("Sin límite").tag(0); ForEach([2, 3, 5, 10, 15], id: \.self) { Text("\($0) min").tag($0) } }
                }
                Section { Big("Empezar ronda", "flag.checkered", .red) { a.start(kit: kit, elimination: elimination, minutes: minutes, shrink: shrink, prize: prize, size: Int(size)) }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            }
            Section {
                WhoPicker(who: $host, everyone: false, spawn: true)
                VStack(alignment: .leading) { HStack { Text("Tamaño"); Spacer(); Text("\(Int(size)) bloques").foregroundColor(.secondary) }; Slider(value: $size, in: 20...200, step: 10) }
                Button { s.run([host.isEmpty ? "worldborder center 0 0" : "execute at \(host) run worldborder center ~ ~", "worldborder set \(Int(size))", "worldborder damage amount 2"], "Arena lista") } label: { Row(icon: "square.dashed", color: .blue, title: "Marcar arena con borde") }
                Button { s.run(host.isEmpty ? "spreadplayers 0 0 10 \(Int(size / 2)) false @a" : "execute at \(host) run spreadplayers ~ ~ 10 \(Int(size / 2)) false @a", "Repartidos") } label: { Row(icon: "shuffle", color: .teal, title: "Repartir jugadores") }
                Button { s.run("worldborder set 59999968", "Sin arena") } label: { Row(icon: "xmark", color: .gray, title: "Quitar arena") }
            } header: { Text("Arena") }
            Section("Durante la pelea") {
                Rounds {
                    Round("Curar a todos", "heart.fill", .pink) { s.run("effect give @a minecraft:instant_health 1 20 true", "Curados") }
                    Round("Todos brillan", "lightbulb.fill", .yellow) { s.run("effect give @a minecraft:glowing 60 0 true", "1 minuto") }
                    Round("Muerte súbita", "flame.fill", .red) { s.run(["title @a title \(Mc.text("MUERTE SÚBITA", "dark_red", bold: true))", "effect give @a minecraft:wither 600 1 true"], "Muerte súbita") }
                    Round("Todos a jugar", "figure.run", .green) { s.run(["gamemode survival @a", "effect clear @a"], "Listo") }
                }
                .padding(.vertical, 6)
            }
        }
        .listStyle(.insetGrouped).navigationTitle("Arena PvP").navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $pick) {
            Nav {
                List {
                    Button { kit = nil; pick = false } label: { Row(icon: "xmark", color: .gray, title: "Sin kit", sub: "Cada quien pelea con lo suyo") }
                    ForEach(Prefs.shared.c.customKits + GameData.shared.kits.filter { $0.group != "Trabajo" }) { k in Button { kit = k; pick = false; Haptic.tap() } label: { HStack { Row(icon: k.icon, color: .red, title: k.name, sub: k.desc); if k.id == kit?.id { Image(systemName: "checkmark").foregroundColor(.accentColor) } } } }
                }
                .listStyle(.insetGrouped).navigationTitle("Elige el kit").navigationBarTitleDisplayMode(.inline)
            }
            .half()
        }
    }
}

struct CommandsView: View {
    @State private var q = ""
    @State private var open: Cmd?
    var body: some View {
        List {
            OfflineNote()
            ForEach(GameData.shared.commands) { g in
                let l = g.cmds.filter { q.isEmpty || $0.title.localizedCaseInsensitiveContains(q) || $0.desc.localizedCaseInsensitiveContains(q) || $0.template.localizedCaseInsensitiveContains(q) }
                if !l.isEmpty {
                    Section { ForEach(l) { c in Button { tap(c) } label: { HStack { VStack(alignment: .leading, spacing: 2) { Text(c.title).foregroundColor(c.danger ? .red : .primary); if !c.desc.isEmpty { Text(c.desc).font(.footnote).foregroundColor(.secondary) } }; Spacer(); Image(systemName: c.params.isEmpty && !c.danger ? "play.circle.fill" : "slider.horizontal.3").foregroundColor(.accentColor) } } } } header: { Label(g.name, systemImage: g.icon) }
                }
            }
        }
        .listStyle(.insetGrouped).searchable(text: $q, prompt: "Buscar un comando").navigationTitle("Comandos").navigationBarTitleDisplayMode(.inline)
        .sheet(item: $open) { CmdSheet(cmd: $0) }
    }
    private func tap(_ c: Cmd) { if c.params.isEmpty && !c.danger { Server.shared.run(c.build([:]), c.title) } else { open = c } }
}

struct CmdSheet: View {
    let cmd: Cmd
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var s = Server.shared
    @State private var v: [String: String] = [:]
    private func bind(_ p: Param) -> Binding<String> { Binding(get: { v[p.key] ?? first(p) }, set: { v[p.key] = $0 }) }
    private func first(_ p: Param) -> String { p.kind == "PLAYER" && p.default.isEmpty ? (s.players.first?.name ?? "") : p.default }
    private var all: [String: String] { Dictionary(uniqueKeysWithValues: cmd.params.map { ($0.key, v[$0.key] ?? first($0)) }) }
    var body: some View {
        Nav {
            Form {
                if !cmd.desc.isEmpty { Text(cmd.desc).foregroundColor(.secondary) }
                if !cmd.params.isEmpty { Section { ForEach(cmd.params, id: \.key) { p in field(p) } } }
                Section("Se manda") { Text(cmd.build(all).map { "/" + $0 }.joined(separator: "\n")).font(.footnote.monospaced()).textSelection(.enabled) }
                Section { Big(cmd.danger ? "Hacerlo" : "Mandar", "paperplane.fill", cmd.danger ? .red : .accentColor) { if s.run(cmd.build(all), cmd.title) { dismiss() } }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
            }
            .navigationTitle(cmd.title).navigationBarTitleDisplayMode(.inline).toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } } }
        }
        .half()
    }
    @ViewBuilder private func field(_ p: Param) -> some View {
        switch p.kind {
        case "PLAYER", "TARGET":
            HStack { Text(p.label); Spacer(); Menu(bind(p).wrappedValue == "@a" ? "Todos" : bind(p).wrappedValue.isEmpty ? "Elegir" : bind(p).wrappedValue) { if p.kind == "TARGET" { Button("Todos") { v[p.key] = "@a" } }; ForEach(s.players) { x in Button(x.name) { v[p.key] = x.name } }; if s.players.isEmpty { Text("No hay nadie conectado") } } }
        case "CHOICE": Picker(p.label, selection: bind(p)) { ForEach(p.options, id: \.self) { Text(Mc.pretty($0)).tag($0) } }
        case "NUMBER": HStack { Text(p.label); Spacer(); TextField(p.default, text: bind(p)).keyboardType(.numbersAndPunctuation).multilineTextAlignment(.trailing).frame(width: 110) }
        default: TextField(p.label, text: bind(p))
        }
    }
}

/// CoreProtect en español: quién hizo qué, y deshacerlo.
struct ProtectionView: View {
    @ObservedObject private var s = Server.shared
    @ObservedObject private var pl = Plugins.shared
    @State private var user = "#creeper"
    @State private var action = ""
    @State private var time = "1h"
    @State private var rows: [Entry]?
    @State private var note: String?
    @State private var busy = false
    @State private var undo = false
    @State private var typing = false
    @State private var typed = ""
    struct Entry: Identifiable { let id = UUID(); let who: String; let verb: String; let what: String; let ago: String; var place: String?; var count = 1 }
    private static let mobs = [("#creeper", "Creeper"), ("#tnt", "TNT"), ("#fire", "Fuego"), ("#enderman", "Enderman"), ("#wither", "Wither")]
    private static let verbs = ["placed": "puso", "broke": "rompió", "added": "metió", "removed": "sacó", "picked up": "recogió", "dropped": "tiró", "deposited": "metió", "withdrew": "sacó", "killed": "mató", "clicked": "usó"]
    private func nice(_ u: String) -> String { Self.mobs.first { $0.0 == u }?.1 ?? u }

    var body: some View {
        List {
            OfflineNote()
            if !s.remote { status }
            Section("¿Quién fue?") {
                Menu {
                    Section("Explosiones y mobs") { ForEach(Self.mobs, id: \.0) { m in Button(m.1) { user = m.0 } } }
                    Section("Jugadores") { ForEach(Array(Set(s.players.map(\.name) + Prefs.shared.c.knownPlayers)).sorted(), id: \.self) { n in Button(n) { user = n } } }
                    Button("Escribir un nombre…") { typing = true }
                } label: { HStack { Row(icon: user.hasPrefix("#") ? "burst.fill" : "person.fill", color: .orange, title: nice(user)); Image(systemName: "chevron.up.chevron.down").foregroundColor(.secondary) } }
                Picker("Qué hizo", selection: $action) { Text("Todo").tag(""); Text("Rompió").tag("a:-block"); Text("Puso").tag("a:+block"); Text("Sacó de cofres").tag("a:-container"); Text("Mató").tag("a:kill"); Text("Escribió").tag("a:chat") }
                Picker("Desde hace", selection: $time) { Text("10 min").tag("10m"); Text("1 hora").tag("1h"); Text("1 día").tag("1d"); Text("1 semana").tag("7d") }
                Button { Task { await look() } } label: { HStack { Spacer(); if busy { ProgressView() } else { Label("Ver qué pasó", systemImage: "magnifyingglass").font(.headline) }; Spacer() } }.disabled(busy)
            }
            Section {
                Button { if s.online { undo = true } else { s.run([]) } } label: { Row(icon: "arrow.uturn.backward", color: .red, title: "Deshacer lo de \(nice(user))", sub: "Devuelve los bloques a como estaban") }
                Button { Task { await change("co undo") } } label: { Row(icon: "arrow.uturn.forward", color: .green, title: "Cancelar el último deshacer") }
            }
            if let n = note { Section { Label(n, systemImage: "info.circle.fill").foregroundColor(.secondary) } }
            if let r = rows { Section("Resultado") { ForEach(r) { e in Row(icon: e.verb == "rompió" || e.verb == "sacó" ? "minus" : e.verb == "mató" ? "xmark" : "plus", color: e.verb == "rompió" || e.verb == "mató" || e.verb == "sacó" ? .red : .green, title: "\(e.who) \(e.verb) \(e.count > 1 ? "\(e.count) × " : "")\(e.what)", sub: [e.ago, e.place].compactMap { $0 }.joined(separator: " · ")) } } }
        }
        .listStyle(.insetGrouped).navigationTitle("Protección").navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("¿Deshacer todo lo que hizo \(nice(user)) en ese tiempo?", isPresented: $undo, titleVisibility: .visible) { Button("Deshacer", role: .destructive) { Task { await change("co rollback u:\(user) t:\(time) r:#global") } } }
        .alert("Nombre del jugador", isPresented: $typing) { TextField("Nombre", text: $typed); Button("Usar") { if !typed.trimmed.isEmpty { user = typed.trimmed } }; Button("Cancelar", role: .cancel) {} }
        .task(id: s.online) { if s.online { await s.refreshPlugins() } }
    }
    private var status: some View {
        Section("Plugins de protección") {
            ForEach(GameData.shared.protection) { d in
                let has = Plugins.has(d.id == "grimac" ? "grim" : d.id == "authmereloaded" ? "authme" : d.id), ok = s.loadedPlugins?.contains(d.runtime.lowercased())
                HStack {
                    Row(icon: ["coreprotect": "clock.arrow.circlepath", "griefprevention": "house.fill", "essentialsx": "wrench.and.screwdriver.fill", "openinv": "backpack.fill", "grimac": "exclamationmark.shield.fill", "authmereloaded": "key.fill", "luckperms": "medal.fill"][d.id] ?? "shield.fill", color: has ? .blue : .gray, title: d.title, sub: d.what)
                    if let p = pl.progress[d.id] { ProgressView(value: p).frame(width: 44) }
                    else if has { Image(systemName: ok == false ? "exclamationmark.triangle.fill" : "checkmark.circle.fill").foregroundColor(ok == false ? .orange : .green) }
                    else if let def = GameData.shared.plugins.first(where: { $0.id == d.id }) { Button("Instalar") { Task { await pl.install(def) } }.buttonStyle(.bordered).buttonBorderShape(.capsule).font(.footnote.bold()) }
                }
            }
        }
    }
    private func explain(_ o: [String]) -> String {
        let t = o.joined(separator: " ").lowercased()
        if t.contains("unknown") && t.contains("command") { return "CoreProtect no está instalado o falta reiniciar el servidor." }
        if t.contains("not found") { return "Todavía no hay nada guardado de \(nice(user))." }
        if t.contains("busy") { return "CoreProtect está ocupado. Intenta en unos segundos." }
        return t.contains("coreprotect") ? "No pasó nada de eso en este tiempo." : "CoreProtect no contestó. Revisa que esté instalado."
    }
    private func look() async {
        guard s.online else { s.run([]); return }
        busy = true; rows = nil; note = nil; defer { busy = false }
        let o = await s.ask("co lookup u:\(user) t:\(time)\(action.isEmpty ? "" : " " + action) rows:60", timeout: 15) { $0.has("ago - |No results|not found|Please |busy|Invalid|Unknown") }
        var out: [Entry] = []
        for l in o {
            if let m = l.match("([\\d.]+)/([smhd]) ago - (.+)$") {
                let sec = (Double(m[1]) ?? 0) * (["s": 1, "m": 60, "h": 3600, "d": 86400][m[2]] ?? 1)
                let ago = sec < 60 ? "hace un momento" : sec < 3600 ? "hace \(Int(sec / 60)) min" : sec < 86400 ? "hace \(Int(sec / 3600)) h" : "hace \(Int(sec / 86400)) d"
                if let a = m[3].match("^(\\S+) (placed|broke|added|removed|picked up|dropped|deposited|withdrew|killed|clicked)\\s*(.*?)\\.?$") {
                    let e = Entry(who: nice(a[1].lowercased().hasPrefix("#") ? a[1].lowercased() : a[1]), verb: Self.verbs[a[2]] ?? a[2], what: a[3].replacingOccurrences(of: "minecraft:", with: "").replacingOccurrences(of: "_", with: " "), ago: ago)
                    if let p = out.last, p.who == e.who, p.verb == e.verb, p.what == e.what { out[out.count - 1].count += 1 } else { out.append(e) }
                } else { out.append(Entry(who: m[3].components(separatedBy: ":")[0], verb: "dijo", what: m[3].components(separatedBy: ":").dropFirst().joined(separator: ":").trimmed, ago: ago)) }
            } else if let w = l.match("\\(x(-?\\d+)/y(-?\\d+)/z(-?\\d+)"), !out.isEmpty, out[out.count - 1].place == nil { out[out.count - 1].place = "\(w[1]), \(w[2]), \(w[3])" }
        }
        if out.isEmpty { note = explain(o) } else { rows = out; Haptic.ok() }
    }
    private func change(_ c: String) async {
        guard s.online else { s.run([]); return }
        busy = true; note = nil; defer { busy = false }
        let o = await s.ask(c, timeout: 90) { $0.has("Time taken|not found|Please |busy|No previous|No pending|No results|Invalid|Unknown") }
        if let m = o.joined(separator: " ").match("(\\d[\\d,.]*) blocks?") { note = "Listo: \(m[1]) bloques cambiados."; Haptic.ok() }
        else if o.contains(where: { $0.has("No previous|No pending") }) { note = "No hay ningún deshacer que cancelar." }
        else if o.contains(where: { $0.contains("Time taken") }) { note = "No había nada que cambiar." } else { note = explain(o) }
    }
}
