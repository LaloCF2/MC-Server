package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.updates.InstalledState
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * La Forja: crea objetos con encantamientos de nivel alto, atributos, nombre de color y pociones a medida,
 * y los da a un jugador o a todos con /give.
 *
 * Minecraft guarda el nivel de un encantamiento como máximo en 255 (1.20.5+), así que ese es el tope real.
 */
object ItemForge {
    const val MAX_LEVEL = 255

    private val mc get() = InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion
    private fun atLeast(v: String): Boolean {
        val m = mc.substringBefore('-')
        return m.isBlank() || VersionCmp.compare(m, v) >= 0
    }

    /** 1.21.5+ cambió el formato de varios componentes (texto SNBT, encantamientos sin "levels"). */
    private val modern get() = atLeast("1.21.5")
    val supported get() = atLeast("1.21")

    // ---------- Catálogo ----------

    enum class Kind(val label: String, val icon: String) {
        WEAPON("Armas", "Sword"), ARMOR("Armadura", "Chestplate"), TOOL("Herramientas", "Pickaxe"), RANGED("Arcos y más", "BowArrow"),
        POTION("Pociones", "Flask"), OTHER("Otros", "Gift"),
    }

    data class ItemDef(val id: String, val name: String, val kind: Kind, val slot: String = "mainhand")

    val ITEMS: List<ItemDef> = buildList {
        listOf("netherite" to "netherite", "diamond" to "diamante", "iron" to "hierro", "golden" to "oro", "stone" to "piedra", "wooden" to "madera")
            .forEach { (m, n) -> add(ItemDef("${m}_sword", "Espada de $n", Kind.WEAPON)) }
        listOf("netherite" to "netherite", "diamond" to "diamante", "iron" to "hierro").forEach { (m, n) -> add(ItemDef("${m}_axe", "Hacha de $n", Kind.WEAPON)) }
        add(ItemDef("mace", "Maza", Kind.WEAPON))
        add(ItemDef("trident", "Tridente", Kind.WEAPON))
        listOf("netherite" to "netherite", "diamond" to "diamante", "iron" to "hierro").forEach { (m, n) -> add(ItemDef("${m}_spear", "Lanza de $n", Kind.WEAPON)) }
        add(ItemDef("bow", "Arco", Kind.RANGED))
        add(ItemDef("crossbow", "Ballesta", Kind.RANGED))
        add(ItemDef("arrow", "Flechas", Kind.RANGED))
        add(ItemDef("spectral_arrow", "Flechas espectrales", Kind.RANGED))
        add(ItemDef("tipped_arrow", "Flechas con efecto", Kind.POTION))
        add(ItemDef("wind_charge", "Cargas de viento", Kind.RANGED))
        add(ItemDef("snowball", "Bolas de nieve", Kind.RANGED))
        add(ItemDef("ender_pearl", "Perlas de ender", Kind.RANGED))
        listOf("netherite" to "netherite", "diamond" to "diamante", "iron" to "hierro", "golden" to "oro", "chainmail" to "malla", "leather" to "cuero")
            .forEach { (m, n) ->
                add(ItemDef("${m}_helmet", "Casco de $n", Kind.ARMOR, "head"))
                add(ItemDef("${m}_chestplate", "Peto de $n", Kind.ARMOR, "chest"))
                add(ItemDef("${m}_leggings", "Pantalones de $n", Kind.ARMOR, "legs"))
                add(ItemDef("${m}_boots", "Botas de $n", Kind.ARMOR, "feet"))
            }
        add(ItemDef("turtle_helmet", "Caparazón de tortuga", Kind.ARMOR, "head"))
        add(ItemDef("elytra", "Élitros", Kind.ARMOR, "chest"))
        add(ItemDef("shield", "Escudo", Kind.ARMOR, "offhand"))
        listOf("netherite" to "netherite", "diamond" to "diamante").forEach { (m, n) ->
            add(ItemDef("${m}_pickaxe", "Pico de $n", Kind.TOOL))
            add(ItemDef("${m}_shovel", "Pala de $n", Kind.TOOL))
            add(ItemDef("${m}_hoe", "Azada de $n", Kind.TOOL))
        }
        add(ItemDef("fishing_rod", "Caña de pescar", Kind.TOOL))
        add(ItemDef("shears", "Tijeras", Kind.TOOL))
        add(ItemDef("flint_and_steel", "Mechero", Kind.TOOL))
        add(ItemDef("potion", "Poción", Kind.POTION))
        add(ItemDef("splash_potion", "Poción arrojadiza", Kind.POTION))
        add(ItemDef("lingering_potion", "Poción persistente", Kind.POTION))
        add(ItemDef("totem_of_undying", "Tótem", Kind.OTHER, "offhand"))
        add(ItemDef("golden_apple", "Manzana de oro", Kind.OTHER))
        add(ItemDef("enchanted_golden_apple", "Manzana encantada", Kind.OTHER))
        add(ItemDef("cooked_beef", "Filete", Kind.OTHER))
        add(ItemDef("experience_bottle", "Botellas de experiencia", Kind.OTHER))
        add(ItemDef("firework_rocket", "Cohetes", Kind.OTHER))
        add(ItemDef("cobweb", "Telarañas", Kind.OTHER))
        add(ItemDef("lava_bucket", "Cubo de lava", Kind.OTHER))
        add(ItemDef("water_bucket", "Cubo de agua", Kind.OTHER))
        add(ItemDef("tnt", "TNT", Kind.OTHER))
        add(ItemDef("end_crystal", "Cristales del End", Kind.OTHER))
        add(ItemDef("obsidian", "Obsidiana", Kind.OTHER))
        add(ItemDef("stick", "Palo", Kind.WEAPON))
        add(ItemDef("blaze_rod", "Vara de blaze", Kind.WEAPON))
    }

    fun def(id: String) = ITEMS.firstOrNull { it.id == id }

    /** Cuántos dar por defecto (las cosas que se apilan van de a varios). */
    fun defaultCount(id: String) = when {
        id in setOf("arrow", "spectral_arrow", "wind_charge", "snowball", "cobweb", "obsidian", "firework_rocket") -> 64
        id in setOf("tipped_arrow", "ender_pearl", "experience_bottle", "golden_apple", "cooked_beef", "end_crystal", "tnt") -> 16
        else -> 1
    }

    /** Si se abre la Forja desde un jugador, llega aquí su nombre. */
    val presetTarget = MutableStateFlow<String?>(null)
    fun name(id: String) = def(id)?.name ?: id.replace('_', ' ')

    data class EnchDef(val id: String, val name: String, val max: Int, val tags: Set<String>)

    private const val SWORD = "sword"; private const val AXE = "axe"; private const val TOOLS = "tool"; private const val ARMOR = "armor"
    private const val HEAD = "head"; private const val FEET = "feet"; private const val LEGS = "legs"; private const val BOW = "bow"
    private const val XBOW = "crossbow"; private const val TRIDENT = "trident"; private const val MACE = "mace"; private const val ROD = "rod"
    private const val SPEAR = "spear"; private const val ANY = "any"

    val ENCHANTS = listOf(
        EnchDef("sharpness", "Filo", 5, setOf(SWORD, AXE, SPEAR)),
        EnchDef("smite", "Castigo", 5, setOf(SWORD, AXE, MACE, SPEAR)),
        EnchDef("bane_of_arthropods", "Perdición de los artrópodos", 5, setOf(SWORD, AXE, MACE, SPEAR)),
        EnchDef("fire_aspect", "Aspecto ígneo", 2, setOf(SWORD, MACE, SPEAR)),
        EnchDef("knockback", "Empuje", 2, setOf(SWORD, SPEAR)),
        EnchDef("looting", "Botín", 3, setOf(SWORD, SPEAR)),
        EnchDef("sweeping_edge", "Filo arrasador", 3, setOf(SWORD)),
        EnchDef("lunge", "Embestida", 3, setOf(SPEAR)),
        EnchDef("density", "Densidad", 5, setOf(MACE)),
        EnchDef("breach", "Brecha", 4, setOf(MACE)),
        EnchDef("wind_burst", "Ráfaga de viento", 3, setOf(MACE)),
        EnchDef("power", "Poder", 5, setOf(BOW)),
        EnchDef("punch", "Retroceso", 2, setOf(BOW)),
        EnchDef("flame", "Fuego", 1, setOf(BOW)),
        EnchDef("infinity", "Infinidad", 1, setOf(BOW)),
        EnchDef("multishot", "Multidisparo", 1, setOf(XBOW)),
        EnchDef("quick_charge", "Carga rápida", 3, setOf(XBOW)),
        EnchDef("piercing", "Perforación", 4, setOf(XBOW)),
        EnchDef("impaling", "Empalamiento", 5, setOf(TRIDENT)),
        EnchDef("loyalty", "Lealtad", 3, setOf(TRIDENT)),
        EnchDef("riptide", "Propulsión acuática", 3, setOf(TRIDENT)),
        EnchDef("channeling", "Conductividad", 1, setOf(TRIDENT)),
        EnchDef("protection", "Protección", 4, setOf(ARMOR)),
        EnchDef("fire_protection", "Protección contra el fuego", 4, setOf(ARMOR)),
        EnchDef("blast_protection", "Protección contra explosiones", 4, setOf(ARMOR)),
        EnchDef("projectile_protection", "Protección contra proyectiles", 4, setOf(ARMOR)),
        EnchDef("thorns", "Espinas", 3, setOf(ARMOR)),
        EnchDef("respiration", "Respiración", 3, setOf(HEAD)),
        EnchDef("aqua_affinity", "Afinidad acuática", 1, setOf(HEAD)),
        EnchDef("swift_sneak", "Sigilo veloz", 3, setOf(LEGS)),
        EnchDef("feather_falling", "Caída de pluma", 4, setOf(FEET)),
        EnchDef("depth_strider", "Agilidad acuática", 3, setOf(FEET)),
        EnchDef("frost_walker", "Paso helado", 2, setOf(FEET)),
        EnchDef("soul_speed", "Velocidad de alma", 3, setOf(FEET)),
        EnchDef("efficiency", "Eficiencia", 5, setOf(TOOLS, AXE)),
        EnchDef("fortune", "Fortuna", 3, setOf(TOOLS, AXE)),
        EnchDef("silk_touch", "Toque de seda", 1, setOf(TOOLS, AXE)),
        EnchDef("luck_of_the_sea", "Suerte marina", 3, setOf(ROD)),
        EnchDef("lure", "Atracción", 3, setOf(ROD)),
        EnchDef("unbreaking", "Irrompibilidad", 3, setOf(ANY)),
        EnchDef("mending", "Reparación", 1, setOf(ANY)),
    )

    fun enchName(id: String) = ENCHANTS.firstOrNull { it.id == id }?.name ?: id.replace('_', ' ')

    private fun tagsOf(id: String): Set<String> = buildSet {
        add(ANY)
        when {
            id.endsWith("_sword") -> add(SWORD)
            id.endsWith("_axe") -> add(AXE)
            id.endsWith("_spear") -> add(SPEAR)
            id == "mace" -> add(MACE)
            id == "bow" -> add(BOW)
            id == "crossbow" -> add(XBOW)
            id == "trident" -> add(TRIDENT)
            id == "fishing_rod" -> add(ROD)
            id.endsWith("_pickaxe") || id.endsWith("_shovel") || id.endsWith("_hoe") || id == "shears" -> add(TOOLS)
        }
        if (id.endsWith("_helmet")) { add(ARMOR); add(HEAD) }
        if (id.endsWith("_chestplate")) add(ARMOR)
        if (id.endsWith("_leggings")) { add(ARMOR); add(LEGS) }
        if (id.endsWith("_boots")) { add(ARMOR); add(FEET) }
    }

    /** Encantamientos que tienen sentido en ese objeto (en la Forja se puede poner cualquiera igual). */
    fun suggestedEnchants(itemId: String): List<EnchDef> {
        val t = tagsOf(itemId)
        return ENCHANTS.filter { e -> e.tags.any { it in t } && !(ANY in e.tags && t.size == 1 && def(itemId)?.kind in setOf(Kind.POTION, Kind.OTHER)) }
    }

    data class AttrDef(val id: String, val name: String, val hint: String, val defaultAmount: Double)

    val ATTRS = listOf(
        AttrDef("attack_damage", "Daño extra", "Daño que suma cada golpe (2 = 1 corazón)", 20.0),
        AttrDef("attack_speed", "Velocidad de ataque", "Golpes por segundo extra", 10.0),
        AttrDef("max_health", "Vida extra", "Puntos de vida extra (2 = 1 corazón)", 20.0),
        AttrDef("armor", "Armadura", "Puntos de armadura (máx. útil 30)", 20.0),
        AttrDef("armor_toughness", "Dureza", "Reduce el daño de golpes fuertes", 20.0),
        AttrDef("knockback_resistance", "No lo empujan", "1 = no recibe empuje", 1.0),
        AttrDef("attack_knockback", "Empuje extra", "Lanza lejos al golpear", 5.0),
        AttrDef("movement_speed", "Velocidad", "0.1 = el doble de rápido", 0.1),
        AttrDef("scale", "Tamaño", "1 = el doble de grande, -0.5 = la mitad", 1.0),
        AttrDef("jump_strength", "Salto", "0.5 = salto muy alto", 0.5),
        AttrDef("safe_fall_distance", "Caída segura", "Bloques que puede caer sin daño", 50.0),
        AttrDef("entity_interaction_range", "Alcance", "Bloques extra para golpear de lejos", 3.0),
    )

    fun attrName(id: String) = ATTRS.firstOrNull { it.id == id }?.name ?: id

    val COLORS = listOf(
        "gold" to "Oro", "red" to "Rojo", "dark_red" to "Rojo oscuro", "light_purple" to "Rosa", "dark_purple" to "Morado",
        "aqua" to "Celeste", "blue" to "Azul", "green" to "Verde", "dark_green" to "Verde oscuro", "yellow" to "Amarillo", "white" to "Blanco", "gray" to "Gris", "black" to "Negro",
    )

    val EFFECTS = listOf(
        "speed" to "Velocidad", "strength" to "Fuerza", "resistance" to "Resistencia", "regeneration" to "Regeneración",
        "health_boost" to "Vida extra", "absorption" to "Absorción", "fire_resistance" to "Resistencia al fuego",
        "jump_boost" to "Salto", "haste" to "Prisa", "night_vision" to "Visión nocturna", "invisibility" to "Invisibilidad",
        "water_breathing" to "Respirar bajo el agua", "slow_falling" to "Caída lenta", "saturation" to "Saturación",
        "instant_health" to "Curación instantánea", "glowing" to "Brillo", "luck" to "Suerte", "dolphins_grace" to "Gracia del delfín",
        "conduit_power" to "Poder del conducto", "hero_of_the_village" to "Héroe de la aldea",
        "slowness" to "Lentitud", "weakness" to "Debilidad", "poison" to "Veneno", "wither" to "Wither", "instant_damage" to "Daño instantáneo",
        "levitation" to "Levitación", "blindness" to "Ceguera", "darkness" to "Oscuridad", "nausea" to "Náusea", "hunger" to "Hambre",
        "mining_fatigue" to "Fatiga", "wind_charged" to "Cargado de viento", "weaving" to "Tejedor", "oozing" to "Supurante", "infested" to "Infestado",
    )

    fun effectName(id: String) = EFFECTS.firstOrNull { it.first == id }?.second ?: id

    // ---------- Modelo ----------

    data class Attr(val id: String, val amount: Double)
    data class Fx(val id: String, val level: Int, val seconds: Int) // level 1 = I; seconds 0 = infinito

    data class Forged(
        val item: String,
        val count: Int = 1,
        val enchants: Map<String, Int> = emptyMap(),
        val name: String = "",
        val color: String = "gold",
        val unbreakable: Boolean = false,
        val glint: Boolean = false,
        val attrs: List<Attr> = emptyList(),
        val effects: List<Fx> = emptyList(),
        val potionColor: Int? = null,
        val lore: List<String> = emptyList(),
        val hideEnchants: Boolean = false,
        val rarity: String = "",
        val fireproof: Boolean = false,
    ) {
        val title get() = name.ifBlank { name(item) }
    }

    val RARITIES = listOf("" to "Normal", "uncommon" to "Poco común", "rare" to "Rara", "epic" to "Épica")

    /** Las 4 piezas de armadura del mismo material que [item] (si es armadura). */
    fun armorSet(item: String): List<String>? {
        val m = Regex("^(\\w+)_(helmet|chestplate|leggings|boots)$").find(item) ?: return null
        val mat = m.groupValues[1]
        if (mat == "turtle") return null
        return listOf("helmet", "chestplate", "leggings", "boots").map { "${mat}_$it" }
    }

    /** Las líneas que se ven al pasar el dedo por el objeto en el juego (para la vista previa). */
    fun tooltip(f: Forged): List<Pair<String, String>> = buildList {
        if (!f.hideEnchants) f.enchants.filterValues { it > 0 }.forEach { (k, v) -> add("ench" to "${enchName(k)} ${roman(v)}") }
        f.effects.forEach { add("fx" to "${effectName(it.id)} ${roman(it.level)}" + if (it.seconds <= 0) " (∞)" else " (${it.seconds}s)") }
        f.lore.filter { it.isNotBlank() }.forEach { add("lore" to it) }
        f.attrs.forEach { add("attr" to "+${num(it.amount)} ${attrName(it.id)}") }
        if (f.unbreakable) add("info" to "Irrompible")
        if (f.fireproof) add("info" to "No se quema")
    }

    fun roman(n: Int): String {
        if (n !in 1..10) return n.toString()
        return listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")[n - 1]
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    private fun num(d: Double) = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()

    /** El objeto con sus componentes, por ejemplo minecraft:diamond_sword[enchantments={…}]. */
    fun itemArg(f: Forged): String {
        val parts = mutableListOf<String>()
        val ench = f.enchants.filterValues { it > 0 }
        if (ench.isNotEmpty()) {
            val body = ench.entries.joinToString(",") { (k, v) -> "\"minecraft:$k\":${v.coerceIn(1, MAX_LEVEL)}" }
            parts += if (modern) "enchantments={$body}" else "enchantments={levels:{$body}}"
        }
        if (f.name.isNotBlank()) {
            parts += if (modern) "custom_name={text:\"${esc(f.name)}\",color:\"${f.color}\",italic:false}"
            else "custom_name='{\"text\":\"${esc(f.name).replace("'", "\\'")}\",\"color\":\"${f.color}\",\"italic\":false}'"
        }
        if (f.unbreakable) parts += "unbreakable={}"
        if (f.glint) parts += "enchantment_glint_override=true"
        val lore = f.lore.filter { it.isNotBlank() }
        if (lore.isNotEmpty()) {
            parts += if (modern) "lore=[" + lore.joinToString(",") { "{text:\"${esc(it)}\",color:\"gray\",italic:false}" } + "]"
            else "lore=[" + lore.joinToString(",") { "'{\"text\":\"${esc(it).replace("'", "\\'")}\",\"color\":\"gray\",\"italic\":false}'" } + "]"
        }
        if (f.rarity.isNotBlank()) parts += "rarity=\"${f.rarity}\""
        if (f.fireproof) parts += if (atLeast("1.21.2")) "damage_resistant={types:\"#minecraft:is_fire\"}" else "fire_resistant={}"
        if (f.hideEnchants && modern && ench.isNotEmpty()) parts += "tooltip_display={hidden_components:[\"minecraft:enchantments\"]}"
        if (f.attrs.isNotEmpty()) {
            val slot = def(f.item)?.slot ?: "mainhand"
            val list = f.attrs.mapIndexed { i, a ->
                val type = if (atLeast("1.21.2")) a.id else "generic.${a.id}"
                "{type:\"minecraft:$type\",amount:${num(a.amount)},id:\"cubehost:forja_${a.id}_$i\",operation:\"add_value\",slot:\"$slot\"}"
            }.joinToString(",")
            parts += if (modern) "attribute_modifiers=[$list]" else "attribute_modifiers={modifiers:[$list]}"
        }
        if (f.effects.isNotEmpty()) {
            val fx = f.effects.joinToString(",") { e ->
                val dur = if (e.seconds <= 0) -1 else e.seconds * 20
                "{id:\"minecraft:${e.id}\",amplifier:${(e.level - 1).coerceIn(0, 255)},duration:$dur,show_particles:true,show_icon:true}"
            }
            val color = f.potionColor?.let { ",custom_color:$it" } ?: ""
            parts += "potion_contents={custom_effects:[$fx]$color}"
        }
        return "minecraft:${f.item}" + if (parts.isEmpty()) "" else parts.joinToString(",", "[", "]")
    }

    fun give(target: String, f: Forged): String = "give $target ${itemArg(f)} ${f.count.coerceIn(1, 6400)}"

    /** Encanta lo que tienen en la mano, sin el tope de /enchant (hasta 255). */
    fun enchantHeld(target: String, enchants: Map<String, Int>): String {
        val body = enchants.filterValues { it > 0 }.entries.joinToString(",") { (k, v) -> "\"minecraft:$k\":${v.coerceIn(1, MAX_LEVEL)}" }
        val key = if (atLeast("26.3")) "type" else "function" // 26.3 renombró "function" a "type"
        return "item modify entity $target weapon.mainhand {$key:\"minecraft:set_enchantments\",enchantments:{$body},add:false}"
    }

    fun effect(target: String, fx: Fx, hideParticles: Boolean = false): String =
        "effect give $target minecraft:${fx.id} ${if (fx.seconds <= 0) "infinite" else fx.seconds} ${(fx.level - 1).coerceIn(0, 255)} $hideParticles"

    // ---------- Kits ----------

    data class Kit(
        val id: String, val name: String, val icon: String, val desc: String, val items: List<Forged>,
        val effects: List<Fx> = emptyList(), val custom: Boolean = false, val group: String = "PvP",
    )

    val KIT_GROUPS = listOf("PvP", "Divertidos", "Trabajo")

    private fun e(vararg p: Pair<String, Int>) = mapOf(*p)
    private fun armor(mat: String, prot: Int, extra: Map<String, Int> = emptyMap(), unbreakable: Boolean = true, name: String = "", color: String = "gold", attrs: List<Attr> = emptyList()) =
        listOf("helmet", "chestplate", "leggings", "boots").map { piece ->
            val en = buildMap {
                put("protection", prot); putAll(extra)
                if (piece == "boots") put("feather_falling", maxOf(4, prot / 10))
            }
            Forged("${mat}_$piece", 1, en, name, color, unbreakable, false, attrs)
        }

    val BUILTIN_KITS: List<Kit> by lazy {
        listOf(
            Kit(
                "roto", "Dios roto", "Skull", "Todo al 255. Para ver quién aguanta más.",
                listOf(
                    Forged("netherite_sword", 1, e("sharpness" to 255, "fire_aspect" to 10, "knockback" to 5, "looting" to 10, "sweeping_edge" to 10), "Espada rota", "dark_red", true),
                    Forged("bow", 1, e("power" to 255, "punch" to 5, "flame" to 1, "infinity" to 1), "Arco roto", "dark_red", true),
                    Forged("arrow", 1),
                    Forged("golden_apple", 16),
                ) + armor("netherite", 255, e("thorns" to 10), name = "Armadura rota", color = "dark_red"),
            ),
            Kit(
                "guerrero", "Guerrero", "Swords", "Espada y armadura muy fuertes, pero se puede morir.",
                listOf(
                    Forged("netherite_sword", 1, e("sharpness" to 20, "fire_aspect" to 3, "knockback" to 2), "Espada del guerrero", "gold", true),
                    Forged("shield", 1, e("unbreaking" to 10), unbreakable = true),
                    Forged("golden_apple", 8),
                    Forged("cooked_beef", 32),
                ) + armor("netherite", 10, name = "Guerrero", color = "gold"),
            ),
            Kit(
                "arquero", "Arquero", "BowArrow", "Arco de un tiro y ballesta multidisparo.",
                listOf(
                    Forged("bow", 1, e("power" to 50, "punch" to 4, "flame" to 1, "infinity" to 1), "Arco certero", "green", true),
                    Forged("crossbow", 1, e("multishot" to 1, "quick_charge" to 5, "piercing" to 10), "Ballesta", "green", true),
                    Forged("arrow", 64),
                    Forged("tipped_arrow", 16, effects = listOf(Fx("slowness", 4, 8))),
                    Forged("ender_pearl", 16),
                ) + armor("chainmail", 8, e("projectile_protection" to 20), name = "Arquero", color = "green"),
            ),
            Kit(
                "tridente", "Señor del mar", "Trident", "Tridente que vuelve y lanza rayos.",
                listOf(
                    Forged("trident", 1, e("impaling" to 100, "loyalty" to 5, "channeling" to 1), "Tridente de Poseidón", "aqua", true),
                    Forged("water_bucket", 1),
                ) + armor("diamond", 10, e("respiration" to 5, "depth_strider" to 3), name = "Poseidón", color = "aqua"),
                listOf(Fx("dolphins_grace", 1, 0), Fx("water_breathing", 1, 0)),
            ),
            Kit(
                "maza", "Maza voladora", "Mace", "Maza con densidad alta y cargas de viento para saltar.",
                listOf(
                    Forged("mace", 1, e("density" to 50, "breach" to 10, "wind_burst" to 3), "Maza del trueno", "yellow", true),
                    Forged("wind_charge", 64),
                ) + armor("iron", 8, e("feather_falling" to 20), name = "Volador", color = "yellow"),
            ),
            Kit(
                "palo", "Palo de un golpe", "Stick", "Un simple palo que tumba de un solo golpe. Lo más chistoso.",
                listOf(Forged("stick", 1, e("knockback" to 10), "Palo legendario", "light_purple", false, true, listOf(Attr("attack_damage", 1000.0)))),
                group = "Divertidos",
            ),
            Kit(
                "tanque", "Tanque", "ShieldSword", "Mucha vida y armadura, pero lento.",
                listOf(Forged("netherite_axe", 1, e("sharpness" to 10), "Hacha del tanque", "gray", true)) +
                    armor("netherite", 20, name = "Tanque", color = "gray", attrs = listOf(Attr("max_health", 10.0), Attr("knockback_resistance", 0.25))),
                listOf(Fx("slowness", 1, 0)),
            ),
            Kit(
                "ninja", "Ninja", "Ninja", "Rápido, salta alto y se vuelve invisible.",
                listOf(
                    Forged("netherite_sword", 1, e("sharpness" to 15), "Katana", "black", true, false, listOf(Attr("attack_speed", 10.0))),
                    Forged("ender_pearl", 16),
                    Forged("snowball", 64),
                ),
                listOf(Fx("speed", 3, 0), Fx("jump_boost", 3, 0), Fx("invisibility", 1, 60)),
            ),
            Kit(
                "justo", "PvP justo", "Scale", "Lo normal del juego (niveles máximos de verdad).",
                listOf(
                    Forged("diamond_sword", 1, e("sharpness" to 5, "unbreaking" to 3)),
                    Forged("bow", 1, e("power" to 5)), Forged("arrow", 32),
                    Forged("golden_apple", 4), Forged("cooked_beef", 16), Forged("shield", 1),
                ) + armor("diamond", 4, unbreakable = false),
            ),
            Kit(
                "pociones", "Alquimista", "Flask", "Pociones arrojadizas a medida para atacar y curarse.",
                listOf(
                    Forged("splash_potion", 8, name = "Curación", color = "red", effects = listOf(Fx("instant_health", 3, 1)), potionColor = 0xFF3355),
                    Forged("splash_potion", 8, name = "Veneno fuerte", color = "dark_green", effects = listOf(Fx("poison", 4, 10), Fx("slowness", 3, 10)), potionColor = 0x44AA22),
                    Forged("splash_potion", 4, name = "Daño", color = "dark_red", effects = listOf(Fx("instant_damage", 3, 1)), potionColor = 0x660011),
                    Forged("potion", 4, name = "Furia", color = "gold", effects = listOf(Fx("strength", 3, 60), Fx("speed", 2, 60)), potionColor = 0xFFAA00),
                    Forged("diamond_sword", 1, e("sharpness" to 5)),
                ),
            ),
            Kit(
                "caballero", "Caballero", "ShieldHalf", "Espada, escudo y armadura de hierro bien encantados.",
                listOf(
                    Forged("iron_sword", 1, e("sharpness" to 10, "knockback" to 1), "Espada del caballero", "white", true),
                    Forged("shield", 1, unbreakable = true), Forged("bread", 16),
                ) + armor("iron", 6, name = "Caballero", color = "white"),
            ),
            Kit(
                "vikingo", "Vikingo", "Axe", "Hacha enorme y mucha vida.",
                listOf(Forged("netherite_axe", 1, e("sharpness" to 30, "knockback" to 3), "Hacha vikinga", "dark_red", true), Forged("shield", 1), Forged("cooked_beef", 32)) +
                    armor("chainmail", 6, name = "Vikingo", color = "dark_red", attrs = listOf(Attr("max_health", 4.0))),
            ),
            Kit(
                "asesino", "Asesino", "Sword", "Golpe mortal, rápido e invisible al empezar.",
                listOf(Forged("netherite_sword", 1, e("sharpness" to 60), "Daga", "dark_purple", true, true, listOf(Attr("attack_speed", 6.0))), Forged("ender_pearl", 8)),
                listOf(Fx("speed", 3, 0), Fx("invisibility", 1, 30)),
            ),
            Kit(
                "mago", "Mago", "Wizard", "Varita que lanza lejos y pociones mágicas.",
                listOf(
                    Forged("blaze_rod", 1, e("knockback" to 20, "fire_aspect" to 5), "Varita", "light_purple", false, true),
                    Forged("splash_potion", 6, name = "Bola de daño", color = "dark_purple", effects = listOf(Fx("instant_damage", 2, 1)), potionColor = 0x8800FF),
                    Forged("splash_potion", 4, name = "Curación", color = "red", effects = listOf(Fx("instant_health", 3, 1)), potionColor = 0xFF3355),
                    Forged("splash_potion", 4, name = "Lentitud", color = "gray", effects = listOf(Fx("slowness", 4, 8)), potionColor = 0x555555),
                    Forged("ender_pearl", 16),
                ),
                listOf(Fx("regeneration", 1, 0)),
            ),
            Kit(
                "bombardero", "Bombardero", "Bomb", "TNT, mechero y protección contra explosiones.",
                listOf(Forged("tnt", 32), Forged("flint_and_steel", 1, unbreakable = true), Forged("end_crystal", 8), Forged("obsidian", 16)) +
                    armor("diamond", 4, e("blast_protection" to 50), name = "Antiexplosiones", color = "red"),
            ),
            Kit(
                "piedra", "Solo piedra", "Shovel", "Todos con lo mínimo: espadas de piedra. Pura habilidad.",
                listOf(Forged("stone_sword", 1), Forged("bow", 1), Forged("arrow", 16), Forged("bread", 8)) + armor("leather", 1, unbreakable = false),
            ),
            // ---------- Divertidos ----------
            Kit(
                "pollo", "Pollo de batalla", "Bird", "Un pollo crudo que pega como camión.",
                listOf(Forged("chicken", 1, e("knockback" to 30), "Pollo legendario", "yellow", false, true, listOf(Attr("attack_damage", 30.0)))),
                listOf(Fx("jump_boost", 4, 0), Fx("slow_falling", 1, 0)), group = "Divertidos",
            ),
            Kit(
                "nieve", "Guerra de nieve", "Snowman", "Bolas de nieve infinitas que empujan lejos.",
                listOf(Forged("snowball", 64), Forged("snowball", 64), Forged("snowball", 64), Forged("diamond_shovel", 1, e("knockback" to 15), "Pala de nieve", "aqua", true, true)),
                listOf(Fx("speed", 2, 0)), group = "Divertidos",
            ),
            Kit(
                "gigante", "Gigante", "Giant", "Enorme, con mucha vida, pero lento.",
                listOf(Forged("netherite_chestplate", 1, e("protection" to 10), "Cuerpo de gigante", "gray", true, attrs = listOf(Attr("scale", 1.5), Attr("max_health", 20.0), Attr("knockback_resistance", 1.0)))),
                listOf(Fx("slowness", 1, 0)), group = "Divertidos",
            ),
            Kit(
                "hormiga", "Hormiga", "Ant", "Diminuto y rápido: difícil de golpear.",
                listOf(Forged("leather_boots", 1, name = "Patitas", color = "green", unbreakable = true, attrs = listOf(Attr("scale", -0.7), Attr("movement_speed", 0.05)))),
                listOf(Fx("jump_boost", 2, 0)), group = "Divertidos",
            ),
            Kit(
                "pescador", "Pescador loco", "Hook", "Caña que jala a los enemigos.",
                listOf(Forged("fishing_rod", 1, e("luck_of_the_sea" to 10, "lure" to 5, "knockback" to 5), "Caña", "aqua", true, true), Forged("cod", 32)),
                group = "Divertidos",
            ),
            // ---------- Trabajo ----------
            Kit(
                "minero", "Minero", "Pickaxe", "Pico súper rápido con fortuna, antorchas y visión nocturna.",
                listOf(Forged("netherite_pickaxe", 1, e("efficiency" to 50, "fortune" to 10, "unbreaking" to 10), "Pico del minero", "aqua", true), Forged("torch", 64), Forged("cooked_beef", 32)),
                listOf(Fx("night_vision", 1, 0), Fx("haste", 2, 0)), group = "Trabajo",
            ),
            Kit(
                "constructor", "Constructor", "Hammer", "Herramientas instantáneas, bloques y élitros para volar.",
                listOf(
                    Forged("netherite_pickaxe", 1, e("efficiency" to 255), "Pico instantáneo", "gold", true),
                    Forged("netherite_axe", 1, e("efficiency" to 255), "Hacha instantánea", "gold", true),
                    Forged("netherite_shovel", 1, e("efficiency" to 255), "Pala instantánea", "gold", true),
                    Forged("elytra", 1, unbreakable = true), Forged("firework_rocket", 64), Forged("scaffolding", 64),
                ),
                group = "Trabajo",
            ),
            Kit(
                "inicio", "Para empezar", "Torch", "Lo básico para sobrevivir la primera noche.",
                listOf(Forged("stone_sword", 1), Forged("stone_pickaxe", 1), Forged("stone_axe", 1), Forged("bread", 16), Forged("torch", 32), Forged("oak_log", 32), Forged("white_bed", 1)),
                group = "Trabajo",
            ),
            Kit(
                "explorador", "Explorador", "Compass", "Élitros irrompibles, cohetes, brújula y comida.",
                listOf(Forged("elytra", 1, unbreakable = true, name = "Alas", color = "aqua"), Forged("firework_rocket", 64), Forged("compass", 1), Forged("golden_carrot", 32), Forged("water_bucket", 1)),
                listOf(Fx("slow_falling", 1, 120)), group = "Trabajo",
            ),
        )
    }

    val customKits = MutableStateFlow<List<Kit>>(emptyList())
    private val kitsFile get() = File(AppPaths.root, "kits.json")

    fun loadKits() {
        customKits.value = runCatching {
            val arr = JSONArray(kitsFile.readText())
            List(arr.length()) { kitFromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveKit(kit: Kit) {
        val list = customKits.value.filter { it.id != kit.id } + kit.copy(custom = true)
        customKits.value = list
        kitsFile.writeText(JSONArray(list.map { kitToJson(it) }).toString())
    }

    fun deleteKit(id: String) {
        customKits.value = customKits.value.filter { it.id != id }
        kitsFile.writeText(JSONArray(customKits.value.map { kitToJson(it) }).toString())
    }

    /** Comandos para dar un kit. */
    fun kitCommands(target: String, kit: Kit, clearFirst: Boolean): List<String> = buildList {
        if (clearFirst) add("clear $target")
        kit.items.forEach { add(give(target, it)) }
        kit.effects.forEach { add(effect(target, it, hideParticles = true)) }
    }

    private fun forgedToJson(f: Forged) = JSONObject().put("item", f.item).put("count", f.count).put("name", f.name).put("color", f.color)
        .put("unbreakable", f.unbreakable).put("glint", f.glint).put("potionColor", f.potionColor ?: -1)
        .put("enchants", JSONObject(f.enchants as Map<*, *>))
        .put("attrs", JSONArray(f.attrs.map { JSONObject().put("id", it.id).put("amount", it.amount) }))
        .put("effects", JSONArray(f.effects.map { JSONObject().put("id", it.id).put("level", it.level).put("seconds", it.seconds) }))
        .put("lore", JSONArray(f.lore)).put("hideEnchants", f.hideEnchants).put("rarity", f.rarity).put("fireproof", f.fireproof)

    private fun forgedFromJson(o: JSONObject): Forged {
        val en = o.optJSONObject("enchants")
        val at = o.optJSONArray("attrs") ?: JSONArray()
        val fx = o.optJSONArray("effects") ?: JSONArray()
        return Forged(
            o.getString("item"), o.optInt("count", 1),
            en?.keys()?.asSequence()?.associateWith { en.getInt(it) } ?: emptyMap(),
            o.optString("name"), o.optString("color", "gold"), o.optBoolean("unbreakable"), o.optBoolean("glint"),
            List(at.length()) { at.getJSONObject(it).let { a -> Attr(a.getString("id"), a.getDouble("amount")) } },
            List(fx.length()) { fx.getJSONObject(it).let { e -> Fx(e.getString("id"), e.getInt("level"), e.getInt("seconds")) } },
            o.optInt("potionColor", -1).takeIf { it >= 0 },
            o.optJSONArray("lore")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            o.optBoolean("hideEnchants"), o.optString("rarity"), o.optBoolean("fireproof"),
        )
    }

    private fun kitToJson(k: Kit) = JSONObject().put("id", k.id).put("name", k.name).put("icon", k.icon).put("desc", k.desc)
        .put("items", JSONArray(k.items.map { forgedToJson(it) }))
        .put("effects", JSONArray(k.effects.map { JSONObject().put("id", it.id).put("level", it.level).put("seconds", it.seconds) }))

    private fun kitFromJson(o: JSONObject): Kit {
        val it = o.getJSONArray("items")
        val fx = o.optJSONArray("effects") ?: JSONArray()
        return Kit(
            o.getString("id"), o.getString("name"), o.optString("icon", "Backpack"), o.optString("desc"),
            List(it.length()) { i -> forgedFromJson(it.getJSONObject(i)) },
            List(fx.length()) { i -> fx.getJSONObject(i).let { e -> Fx(e.getString("id"), e.getInt("level"), e.getInt("seconds")) } },
            custom = true,
        )
    }
}
