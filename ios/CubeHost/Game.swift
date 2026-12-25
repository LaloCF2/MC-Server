import SwiftUI

struct Named: Codable, Hashable, Identifiable { let id: String; let name: String }
struct ItemDef: Codable, Hashable, Identifiable { let id: String; let name: String; let kind: String; let slot: String }
struct EnchDef: Codable, Hashable, Identifiable { let id: String; let name: String; let max: Int; let tags: [String] }
struct AttrDef: Codable, Hashable, Identifiable { let id: String; let name: String; let hint: String; let amount: Double }
struct Fx: Codable, Hashable { var id: String; var level: Int; var seconds: Int }
struct Attr: Codable, Hashable { var id: String; var amount: Double }
struct Forged: Codable, Hashable {
    var item: String; var count = 1; var enchants: [String: Int] = [:]; var name = ""; var color = "gold"
    var unbreakable = false; var glint = false; var attrs: [Attr] = []; var effects: [Fx] = []; var potionColor: Int?; var lore: [String] = []
}
struct Kit: Codable, Hashable, Identifiable { var id: String; var name: String; var icon: String; var desc: String; var items: [Forged]; var effects: [Fx]; var group: String }
struct Param: Codable, Hashable { let key: String; let label: String; let kind: String; let options: [String]; let `default`: String }
struct Cmd: Codable, Hashable, Identifiable {
    let title: String; let desc: String; let template: String; let params: [Param]; let danger: Bool; let needs: String?
    var id: String { title + template }
}
struct CmdGroup: Codable, Hashable, Identifiable { let name: String; let icon: String; let cmds: [Cmd]; var id: String { name } }
struct Rule: Codable, Hashable, Identifiable { let name: String; let legacy: String?; let title: String; let desc: String; let `default`: String; let number: Bool; let inverted: Bool; var id: String { name } }
struct RuleGroup: Codable, Identifiable { let name: String; let icon: String; let rules: [Rule]; var id: String { name } }
struct Preset: Codable, Identifiable, Hashable { let name: String; let desc: String; let values: [String: String]; var id: String { name } }
struct DoctorRule: Codable { let rx: String; let level: String; let title: String; let meaning: String; let solution: String; let fix: String }
struct PluginDef: Codable, Identifiable, Hashable { let id: String; let name: String; let desc: String; let source: String; let project: String; let file: String; let core: Bool }
struct ProtectionDef: Codable, Identifiable, Hashable { let id: String; let title: String; let plugin: String; let runtime: String; let what: String }

struct Terrain: Codable, Identifiable, Hashable { let slug: String; let name: String; let desc: String; let icon: String; let worldgen: Bool; var id: String { slug } }

struct GameData: Codable {
    let items: [ItemDef]; let enchants: [EnchDef]; let attrs: [AttrDef]; let colors: [Named]; let effects: [Named]; let kits: [Kit]
    let commands: [CmdGroup]; let structures: [String]; let biomes: [String]; let mobs: [String]; let rules: [RuleGroup]; let presets: [Preset]
    let doctor: [DoctorRule]; let plugins: [PluginDef]; let protection: [ProtectionDef]; let icons: [String: String]; let terrains: [Terrain]; let sites: [Site]
    static let shared: GameData = {
        let u = Bundle.main.url(forResource: "datos", withExtension: "json")!
        return try! JSONDecoder().decode(GameData.self, from: Data(contentsOf: u))
    }()
}

/// Ayuda a escribir comandos que cambiaron entre versiones de Minecraft.
enum Mc {
    static var version = "26.3"
    static func before(_ v: String) -> Bool { version.hasPrefix("1.") && compareVersions(version, v) < 0 }
    static func rule(_ m: String, _ l: String) -> String { before("1.21.11") ? l : m }
    static func attr(_ n: String) -> String { before("1.21.2") ? "generic.\(n)" : n }
    static func text(_ s: String, _ color: String = "gold", bold: Bool = false) -> String {
        "{\"text\":\"\(s.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\""))\",\"color\":\"\(color)\",\"bold\":\(bold)}"
    }
    static func pretty(_ id: String) -> String { let t = id.replacingOccurrences(of: "_", with: " "); return t.prefix(1).uppercased() + t.dropFirst() }
    static func color(_ id: String) -> Color {
        switch id {
        case "gold": return .orange
        case "red": return .red
        case "dark_red": return Color(red: 0.6, green: 0.05, blue: 0.05)
        case "light_purple": return .pink
        case "dark_purple": return .purple
        case "aqua": return .cyan
        case "blue": return .blue
        case "green": return .green
        case "dark_green": return Color(red: 0, green: 0.45, blue: 0.15)
        case "yellow": return .yellow
        case "gray": return .gray
        case "black": return Color(white: 0.25)
        default: return .primary
        }
    }
}

extension Cmd {
    func build(_ values: [String: String]) -> [String] {
        var t = template
        if let m = t.match("<(\\w+)>") { t = t.replacingOccurrences(of: m[0], with: Mc.attr(m[1])) }
        for p in params { let v = (values[p.key] ?? "").trimmed; t = t.replacingOccurrences(of: "{\(p.key)}", with: v.isEmpty ? p.default : v) }
        return t.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }
}

enum Forge {
    static func def(_ id: String) -> ItemDef? { GameData.shared.items.first { $0.id == id } }
    static func name(_ id: String) -> String { def(id)?.name ?? Mc.pretty(id) }
    static func ench(_ id: String) -> String { GameData.shared.enchants.first { $0.id == id }?.name ?? Mc.pretty(id) }
    static func effect(_ id: String) -> String { GameData.shared.effects.first { $0.id == id }?.name ?? Mc.pretty(id) }
    static func attr(_ id: String) -> String { GameData.shared.attrs.first { $0.id == id }?.name ?? id }
    static func roman(_ n: Int) -> String { (1...10).contains(n) ? ["I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"][n - 1] : "\(n)" }
    static let kinds: [(String, String, String)] = [("WEAPON", "Armas", "bolt.fill"), ("ARMOR", "Armadura", "shield.fill"), ("TOOL", "Herramientas", "hammer.fill"), ("RANGED", "Arcos y más", "scope"), ("POTION", "Pociones", "testtube.2"), ("OTHER", "Otros", "gift.fill")]
    static func defaultCount(_ id: String) -> Int {
        if ["arrow", "spectral_arrow", "wind_charge", "snowball", "cobweb", "obsidian", "firework_rocket"].contains(id) { return 64 }
        if ["tipped_arrow", "ender_pearl", "experience_bottle", "golden_apple", "cooked_beef", "end_crystal", "tnt"].contains(id) { return 16 }
        return 1
    }
    static func symbol(_ id: String) -> String {
        for (k, v) in [("_sword", "Sword"), ("_axe", "Axe"), ("_pickaxe", "Pickaxe"), ("_shovel", "Shovel"), ("_hoe", "Hoe"), ("_spear", "Spear"), ("turtle_helmet", "Turtle"), ("_helmet", "Helmet"), ("_chestplate", "Chestplate"), ("_leggings", "Leggings"), ("_boots", "Boots"), ("_arrow", "Arrows"), ("_bed", "Bed"), ("_log", "Pine")] where id.hasSuffix(k) { return "mc." + v }
        if id.contains("potion") { return id == "potion" ? "mc.Potion" : "mc.Flask" }
        if id.contains("apple") { return "mc.Apple" }
        let one = ["mace": "Mace", "trident": "Trident", "bow": "BowArrow", "crossbow": "Crossbow", "arrow": "Arrow", "wind_charge": "WindGust", "snowball": "Snowflake", "ender_pearl": "Pearl", "elytra": "Elytra", "shield": "Shield", "fishing_rod": "Hook", "shears": "Shears",
                   "flint_and_steel": "Fire", "lava_bucket": "Fire", "water_bucket": "Water", "totem_of_undying": "Totem", "experience_bottle": "Xp", "firework_rocket": "Firework", "cobweb": "Web", "tnt": "Bomb", "end_crystal": "Crystal", "stick": "Stick", "blaze_rod": "Torch",
                   "compass": "Compass", "cooked_beef": "Steak", "chicken": "Drumstick", "bread": "Bread", "torch": "Torch", "cod": "Hook", "golden_carrot": "Steak"]
        return "mc." + (one[id] ?? "CubeFull")
    }
    static func tint(_ id: String) -> Color {
        if id.hasPrefix("netherite") { return Color(red: 0.42, green: 0.33, blue: 0.45) }
        if id.hasPrefix("diamond") { return .cyan }
        if id.hasPrefix("golden") || id.contains("gold") { return .yellow }
        if id.hasPrefix("iron") || id.hasPrefix("chainmail") { return .gray }
        if id.hasPrefix("leather") || id.hasPrefix("wooden") { return .brown }
        if id.contains("potion") { return .pink }
        return .indigo
    }
    static func tags(_ id: String) -> Set<String> {
        var t: Set<String> = ["any"]
        for (s, k) in [("_sword", "sword"), ("_axe", "axe"), ("_spear", "spear"), ("_pickaxe", "tool"), ("_shovel", "tool"), ("_hoe", "tool")] where id.hasSuffix(s) { t.insert(k) }
        for (s, k) in [("mace", "mace"), ("bow", "bow"), ("crossbow", "crossbow"), ("trident", "trident"), ("fishing_rod", "rod"), ("shears", "tool")] where id == s { t.insert(k) }
        if id.hasSuffix("_helmet") { t.formUnion(["armor", "head"]) }
        if id.hasSuffix("_chestplate") { t.insert("armor") }
        if id.hasSuffix("_leggings") { t.formUnion(["armor", "legs"]) }
        if id.hasSuffix("_boots") { t.formUnion(["armor", "feet"]) }
        return t
    }
    static func suggested(_ id: String) -> [EnchDef] { let t = tags(id); return GameData.shared.enchants.filter { !t.isDisjoint(with: $0.tags) } }

    private static func num(_ d: Double) -> String { d == d.rounded() ? String(Int(d)) : String(d) }
    private static func esc(_ s: String) -> String { s.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\"") }

    static func arg(_ f: Forged) -> String {
        let modern = !Mc.before("1.21.5")
        var parts: [String] = []
        let en = f.enchants.filter { $0.value > 0 }.sorted { $0.key < $1.key }
        if !en.isEmpty {
            let b = en.map { "\"minecraft:\($0.key)\":\(min($0.value, 255))" }.joined(separator: ",")
            parts.append(modern ? "enchantments={\(b)}" : "enchantments={levels:{\(b)}}")
        }
        if !f.name.trimmed.isEmpty {
            parts.append(modern ? "custom_name={text:\"\(esc(f.name))\",color:\"\(f.color)\",italic:false}" : "custom_name='{\"text\":\"\(esc(f.name).replacingOccurrences(of: "'", with: "\\'"))\",\"color\":\"\(f.color)\",\"italic\":false}'")
        }
        if f.unbreakable { parts.append("unbreakable={}") }
        if f.glint { parts.append("enchantment_glint_override=true") }
        let lore = f.lore.filter { !$0.trimmed.isEmpty }
        if !lore.isEmpty, modern { parts.append("lore=[" + lore.map { "{text:\"\(esc($0))\",color:\"gray\",italic:false}" }.joined(separator: ",") + "]") }
        if !f.attrs.isEmpty {
            let slot = def(f.item)?.slot ?? "mainhand"
            let l = f.attrs.enumerated().map { "{type:\"minecraft:\(Mc.attr($1.id))\",amount:\(num($1.amount)),id:\"cubehost:forja_\($1.id)_\($0)\",operation:\"add_value\",slot:\"\(slot)\"}" }.joined(separator: ",")
            parts.append(modern ? "attribute_modifiers=[\(l)]" : "attribute_modifiers={modifiers:[\(l)]}")
        }
        if !f.effects.isEmpty {
            let l = f.effects.map { "{id:\"minecraft:\($0.id)\",amplifier:\(min(max($0.level - 1, 0), 255)),duration:\($0.seconds <= 0 ? -1 : $0.seconds * 20),show_particles:true,show_icon:true}" }.joined(separator: ",")
            parts.append("potion_contents={custom_effects:[\(l)]\(f.potionColor.map { ",custom_color:\($0)" } ?? "")}")
        }
        return "minecraft:\(f.item)" + (parts.isEmpty ? "" : "[" + parts.joined(separator: ",") + "]")
    }
    static func give(_ who: String, _ f: Forged) -> String { "give \(who) \(arg(f)) \(min(max(f.count, 1), 6400))" }
    static func effect(_ who: String, _ x: Fx, hide: Bool = false) -> String { "effect give \(who) minecraft:\(x.id) \(x.seconds <= 0 ? "infinite" : "\(x.seconds)") \(min(max(x.level - 1, 0), 255)) \(hide)" }
    static func kit(_ who: String, _ k: Kit, clear: Bool) -> [String] { (clear ? ["clear \(who)"] : []) + k.items.map { give(who, $0) } + k.effects.map { effect(who, $0, hide: true) } }
    static func enchantHeld(_ who: String, _ en: [String: Int]) -> String {
        let b = en.map { "\"minecraft:\($0.key)\":\(min($0.value, 255))" }.joined(separator: ",")
        let key = compareVersions(Mc.version, "26.3") >= 0 ? "type" : "function"
        return "item modify entity \(who) weapon.mainhand {\(key):\"minecraft:set_enchantments\",enchantments:{\(b)},add:false}"
    }
}

/// Lugares para buscar, con nombre en español.
struct Place: Hashable, Identifiable { let name: String; let icon: String; let id: String; let biome: Bool }
enum Places {
    static let all: [Place] = [
        ("Aldea", "house.fill", "#minecraft:village", false), ("Portal en ruinas", "circle.hexagonpath.fill", "#minecraft:ruined_portal", false), ("Mina abandonada", "tram.fill", "#minecraft:mineshaft", false),
        ("Fortaleza (portal del End)", "eye.fill", "minecraft:stronghold", false), ("Ciudad Antigua", "waveform", "minecraft:ancient_city", false), ("Cámaras de desafío", "key.fill", "minecraft:trial_chambers", false),
        ("Mansión", "building.columns.fill", "minecraft:mansion", false), ("Monumento marino", "drop.triangle.fill", "minecraft:monument", false), ("Puesto de saqueadores", "flag.fill", "minecraft:pillager_outpost", false),
        ("Pirámide del desierto", "triangle.fill", "minecraft:desert_pyramid", false), ("Templo de la jungla", "leaf.fill", "minecraft:jungle_pyramid", false), ("Iglú", "snowflake", "minecraft:igloo", false),
        ("Barco hundido", "ferry.fill", "#minecraft:shipwreck", false), ("Tesoro enterrado", "xmark.circle.fill", "minecraft:buried_treasure", false), ("Cabaña de bruja", "moon.stars.fill", "minecraft:swamp_hut", false),
        ("Cerezos", "camera.macro", "minecraft:cherry_grove", true), ("Jungla", "tree.fill", "minecraft:jungle", true), ("Desierto", "sun.max.fill", "minecraft:desert", true), ("Badlands", "mountain.2.fill", "minecraft:badlands", true),
        ("Islas de hongos", "circle.grid.cross.fill", "minecraft:mushroom_fields", true), ("Picos de hielo", "snowflake.circle.fill", "minecraft:ice_spikes", true), ("Jardín pálido", "cloud.fog.fill", "minecraft:pale_garden", true),
        ("Cuevas frondosas", "leaf.circle.fill", "minecraft:lush_caves", true), ("Oscuridad profunda", "speaker.slash.fill", "minecraft:deep_dark", true),
    ].map { Place(name: $0.0, icon: $0.1, id: $0.2, biome: $0.3) }
}
