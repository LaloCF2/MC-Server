package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.updates.InstalledState

/** Ayuda a escribir comandos que cambiaron de nombre entre versiones de Minecraft. */
object Mc {
    private val version get() = (if (com.lalocf.cubehost.server.ServerManager.remote) com.lalocf.cubehost.server.ServerManager.versionLine.value else null) ?: InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion
    private fun before(v: String): Boolean {
        val mc = version
        return mc.startsWith("1.") && VersionCmp.compare(mc, v) < 0
    }

    /** 1.21.11+ usa nombres snake_case en las reglas del juego. */
    fun rule(modern: String, legacy: String) = if (before("1.21.11")) legacy else modern

    /** 1.21.2+ quitó el prefijo "generic." de los atributos. */
    fun attr(name: String) = if (before("1.21.2")) "generic.$name" else name

    val hasTick get() = !before("1.20.3")
    val hasScale get() = !before("1.20.5")
}

enum class ParamKind { PLAYER, TARGET, TEXT, NUMBER, CHOICE }

data class CmdParam(
    val key: String,
    val label: String,
    val kind: ParamKind,
    val options: List<String> = emptyList(),
    val default: String = "",
)

data class CmdDef(
    val title: String,
    val desc: String,
    /** Plantilla con {clave}; puede tener varias líneas (se mandan una por una). */
    val template: () -> String,
    val params: List<CmdParam> = emptyList(),
    val danger: Boolean = false,
    val needs: String? = null,
) {
    fun build(values: Map<String, String>): List<String> {
        var t = template()
        params.forEach { p -> t = t.replace("{${p.key}}", values[p.key]?.trim()?.ifEmpty { null } ?: p.default) }
        return t.lines().map { it.trim().removePrefix("/") }.filter { it.isNotEmpty() }
    }

    fun preview(values: Map<String, String>) = build(values).joinToString("\n") { "/$it" }
}

data class CmdCategory(val name: String, val icon: String, val cmds: List<CmdDef>)

object CommandLibrary {
    val ITEMS = listOf(
        "diamond", "netherite_ingot", "iron_ingot", "gold_ingot", "emerald", "diamond_sword", "netherite_sword", "mace",
        "bow", "crossbow", "trident", "arrow", "diamond_pickaxe", "netherite_pickaxe", "diamond_axe", "shield",
        "elytra", "firework_rocket", "totem_of_undying", "golden_apple", "enchanted_golden_apple", "cooked_beef",
        "bread", "golden_carrot", "ender_pearl", "experience_bottle", "torch", "oak_log", "cobblestone", "obsidian",
        "glass", "white_bed", "chest", "shulker_box", "crafting_table", "furnace", "anvil", "enchanting_table",
        "bookshelf", "beacon", "tnt", "water_bucket", "lava_bucket", "saddle", "name_tag", "lead", "spyglass", "compass",
        "clock", "map", "diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots", "netherite_helmet",
        "netherite_chestplate", "netherite_leggings", "netherite_boots", "spawner", "command_block",
    )
    val EFFECTS = listOf(
        "speed", "haste", "strength", "regeneration", "resistance", "fire_resistance", "water_breathing", "night_vision",
        "invisibility", "jump_boost", "slow_falling", "saturation", "health_boost", "absorption", "glowing", "levitation",
        "conduit_power", "dolphins_grace", "hero_of_the_village", "luck", "slowness", "mining_fatigue", "weakness",
        "poison", "wither", "hunger", "nausea", "blindness", "darkness", "bad_omen",
    )
    val MOBS = listOf(
        "zombie", "skeleton", "creeper", "spider", "enderman", "witch", "slime", "blaze", "ghast", "piglin", "wither_skeleton",
        "breeze", "warden", "wither", "ender_dragon", "cow", "pig", "sheep", "chicken", "horse", "donkey", "camel", "wolf",
        "cat", "fox", "panda", "parrot", "rabbit", "llama", "goat", "frog", "axolotl", "armadillo", "sniffer", "bee", "allay",
        "villager", "iron_golem", "snow_golem", "dolphin", "turtle", "lightning_bolt", "tnt", "firework_rocket", "item_frame",
        "armor_stand", "boat", "minecart",
    )
    val GAMEMODES = listOf("survival", "creative", "adventure", "spectator")
    val STRUCTURES = listOf(
        "village_plains", "village_desert", "village_savanna", "village_taiga", "village_snowy", "pillager_outpost",
        "mansion", "monument", "stronghold", "mineshaft", "desert_pyramid", "jungle_pyramid", "igloo", "swamp_hut",
        "shipwreck", "ocean_ruin_warm", "buried_treasure", "ruined_portal", "ancient_city", "trail_ruins", "trial_chambers",
        "fortress", "bastion_remnant", "end_city",
    )
    val BIOMES = listOf(
        "plains", "forest", "birch_forest", "dark_forest", "cherry_grove", "jungle", "desert", "savanna", "badlands",
        "taiga", "snowy_plains", "ice_spikes", "mushroom_fields", "swamp", "mangrove_swamp", "beach", "ocean", "deep_dark",
        "lush_caves", "dripstone_caves", "meadow", "pale_garden",
    )
    val ENCHANTS = listOf(
        "sharpness", "smite", "looting", "fire_aspect", "knockback", "sweeping_edge", "efficiency", "fortune", "silk_touch",
        "unbreaking", "mending", "protection", "fire_protection", "blast_protection", "projectile_protection", "feather_falling",
        "respiration", "aqua_affinity", "thorns", "depth_strider", "frost_walker", "soul_speed", "swift_sneak", "power",
        "punch", "flame", "infinity", "multishot", "quick_charge", "piercing", "loyalty", "riptide", "channeling",
        "impaling", "density", "breach", "wind_burst", "lure", "luck_of_the_sea",
    )

    private fun p(key: String, label: String, default: String = "") = CmdParam(key, label, ParamKind.PLAYER, default = default)
    private fun t(key: String, label: String, default: String = "@a") = CmdParam(key, label, ParamKind.TARGET, default = default)
    private fun txt(key: String, label: String, default: String = "") = CmdParam(key, label, ParamKind.TEXT, default = default)
    private fun n(key: String, label: String, default: String) = CmdParam(key, label, ParamKind.NUMBER, default = default)
    private fun c(key: String, label: String, options: List<String>, default: String = options.first()) =
        CmdParam(key, label, ParamKind.CHOICE, options, default)

    private fun cmd(title: String, desc: String, template: () -> String, params: List<CmdParam>, danger: Boolean = false, needs: String? = null) =
        CmdDef(title, desc, template, params, danger, needs)

    private fun cmd(title: String, desc: String, template: String, vararg params: CmdParam, danger: Boolean = false, needs: String? = null) =
        CmdDef(title, desc, { template }, params.toList(), danger, needs)

    val categories: List<CmdCategory> by lazy {
        listOf(
            CmdCategory(
                "Mundo", "Earth", listOf(
                    cmd("Hacer de día", "Pone la mañana", "time set day"),
                    cmd("Mediodía", "El sol en lo más alto", "time set noon"),
                    cmd("Hacer de noche", "Pone la noche", "time set night"),
                    cmd("Medianoche", "Lo más oscuro de la noche", "time set midnight"),
                    cmd("Adelantar tiempo", "Suma ticks al reloj (1000 = 50 s)", "time add {t}", n("t", "Ticks", "1000")),
                    cmd("Despejar clima", "Sol durante el tiempo elegido", "weather clear {s}", n("s", "Segundos", "6000")),
                    cmd("Lluvia", "Hace llover", "weather rain {s}", n("s", "Segundos", "6000")),
                    cmd("Tormenta", "Lluvia con rayos", "weather thunder {s}", n("s", "Segundos", "6000")),
                    cmd("Dificultad", "Cambia la dificultad", "difficulty {d}", c("d", "Dificultad", listOf("peaceful", "easy", "normal", "hard"), "normal")),
                    cmd("Modo por defecto", "Modo de juego para los nuevos", "defaultgamemode {m}", c("m", "Modo", GAMEMODES)),
                    cmd("Punto de aparición del mundo", "Fija el spawn donde está un jugador", "execute at {p} run setworldspawn ~ ~ ~", p("p", "Jugador")),
                    cmd("Semilla", "Muestra la semilla del mundo en la consola", "seed"),
                    cmd("Guardar el mundo", "Guarda todo ahora", "save-all flush"),
                    cmd("Pausar guardado", "Útil antes de copiar archivos", "save-off"),
                    cmd("Reanudar guardado", "Vuelve a guardar automáticamente", "save-on"),
                    cmd("Ubicar estructura", "Busca la estructura más cercana a un jugador", "execute at {p} run locate structure minecraft:{s}", p("p", "Jugador"), c("s", "Estructura", STRUCTURES)),
                    cmd("Ubicar bioma", "Busca el bioma más cercano a un jugador", "execute at {p} run locate biome minecraft:{b}", p("p", "Jugador"), c("b", "Bioma", BIOMES)),
                    cmd("Cargar chunks siempre", "Mantiene cargado el chunk donde está un jugador", "execute at {p} run forceload add ~ ~", p("p", "Jugador")),
                    cmd("Soltar chunks forzados", "Quita todos los chunks cargados a la fuerza", "forceload remove all"),
                ),
            ),
            CmdCategory(
                "Borde y velocidad", "Speed", listOf(
                    cmd("Tamaño del borde", "Limita el mundo a un cuadrado", "worldborder set {n} {s}", n("n", "Bloques de lado", "5000"), n("s", "Segundos en cambiar", "0")),
                    cmd("Centrar borde aquí", "Centra el borde donde está un jugador", "execute at {p} run worldborder center ~ ~", p("p", "Jugador")),
                    cmd("Centrar borde en 0,0", "Centro del mundo", "worldborder center 0 0"),
                    cmd("Quitar borde", "Borde gigante (sin límite práctico)", "worldborder set 59999968"),
                    cmd("Daño fuera del borde", "Daño por bloque fuera del borde", "worldborder damage amount {n}", n("n", "Daño", "0.2")),
                    cmd("Congelar el juego", "Todo se detiene menos los jugadores (1.20.3+)", "tick freeze"),
                    cmd("Descongelar", "El juego vuelve a correr", "tick unfreeze"),
                    cmd("Velocidad del juego", "20 es normal; menos = más lento", "tick rate {n}", n("n", "Ticks por segundo", "20")),
                    cmd("Avanzar ticks", "Con el juego congelado, avanza unos ticks", "tick step {n}", n("n", "Ticks", "20")),
                    cmd("Acelerar", "Corre el juego lo más rápido posible por un rato", "tick sprint {n}", n("n", "Ticks", "1200")),
                    cmd("Velocidad normal", "Vuelve a 20 ticks", "tick rate 20"),
                ),
            ),
            CmdCategory(
                "Jugadores", "AccountGroup", listOf(
                    cmd("Modo de juego", "Cambia el modo de un jugador", "gamemode {m} {p}", c("m", "Modo", GAMEMODES), t("p", "Jugador")),
                    cmd("Ir hacia otro jugador", "Teletransporta a uno hacia otro", "tp {a} {b}", p("a", "Quién"), p("b", "Hacia")),
                    cmd("Traer a todos", "Todos van hacia un jugador", "tp @a {p}", p("p", "Hacia")),
                    cmd("Ir a coordenadas", "Teletransporta a X Y Z", "tp {p} {x} {y} {z}", t("p", "Jugador"), n("x", "X", "0"), n("y", "Y", "100"), n("z", "Z", "0")),
                    cmd("Ir a otra dimensión", "Al Nether, al End o al mundo normal", "execute in minecraft:{d} run tp {p} 0 100 0", t("p", "Jugador"), c("d", "Dimensión", listOf("overworld", "the_nether", "the_end"))),
                    cmd("Curar", "Vida al máximo", "effect give {p} instant_health 1 10 true", t("p", "Jugador")),
                    cmd("Alimentar", "Hambre al máximo", "effect give {p} saturation 2 20 true", t("p", "Jugador")),
                    cmd("Dar objeto", "Da cualquier objeto", "give {p} minecraft:{i} {n}", t("p", "Jugador"), c("i", "Objeto", ITEMS), n("n", "Cantidad", "1")),
                    cmd("Dar experiencia", "Niveles de experiencia", "xp add {p} {n} levels", t("p", "Jugador"), n("n", "Niveles", "10")),
                    cmd("Quitar experiencia", "Deja los niveles en 0", "xp set {p} 0 levels", t("p", "Jugador")),
                    cmd("Dar efecto", "Poción o efecto", "effect give {p} {e} {s} {a}", t("p", "Jugador"), c("e", "Efecto", EFFECTS), n("s", "Segundos", "300"), n("a", "Nivel (0 = I)", "0")),
                    cmd("Quitar efectos", "Quita todos los efectos", "effect clear {p}", t("p", "Jugador")),
                    cmd("Encantar lo que tiene en la mano", "Encanta el objeto de la mano", "enchant {p} {e} {n}", p("p", "Jugador"), c("e", "Encantamiento", ENCHANTS), n("n", "Nivel", "1")),
                    cmd("Vaciar inventario", "Borra todo su inventario", "clear {p}", p("p", "Jugador"), danger = true),
                    cmd("Quitar un objeto", "Borra un objeto del inventario", "clear {p} minecraft:{i}", p("p", "Jugador"), c("i", "Objeto", ITEMS)),
                    cmd("Punto de reaparición", "Su cama/spawn donde está ahora", "spawnpoint {p}", p("p", "Jugador")),
                    cmd("Tamaño del jugador", "Gigante o pequeñito (1 = normal)", { "attribute {p} ${Mc.attr("scale")} base set {n}" }, listOf(p("p", "Jugador"), n("n", "Escala", "1"))),
                    cmd("Congelar jugador", "No se puede mover", { "attribute {p} ${Mc.attr("movement_speed")} base set 0" }, listOf(p("p", "Jugador"))),
                    cmd("Descongelar jugador", "Velocidad normal", { "attribute {p} ${Mc.attr("movement_speed")} base set 0.1" }, listOf(p("p", "Jugador"))),
                    cmd("Ver posición", "Muestra X Y Z en la consola", "data get entity {p} Pos", p("p", "Jugador")),
                    cmd("Matar", "Lo mata (reaparece)", "kill {p}", p("p", "Jugador"), danger = true),
                ),
            ),
            CmdCategory(
                "Admin", "ShieldHalf", listOf(
                    cmd("Dar admin (OP)", "Puede usar todos los comandos", "op {p}", p("p", "Jugador")),
                    cmd("Quitar admin", "", "deop {p}", p("p", "Jugador")),
                    cmd("Expulsar", "Lo saca del servidor", "kick {p} {r}", p("p", "Jugador"), txt("r", "Motivo", "Expulsado")),
                    cmd("Banear", "No puede volver a entrar", "ban {p} {r}", p("p", "Jugador"), txt("r", "Motivo", "Baneado"), danger = true),
                    cmd("Banear IP", "Banea su dirección IP", "ban-ip {p} {r}", p("p", "Jugador"), txt("r", "Motivo", "Baneado"), danger = true),
                    cmd("Desbanear", "Le quita el baneo", "pardon {p}", txt("p", "Nombre")),
                    cmd("Desbanear IP", "", "pardon-ip {ip}", txt("ip", "IP")),
                    cmd("Lista de baneados", "Se muestra en la consola", "banlist"),
                    cmd("Lista blanca: agregar (Java)", "", "whitelist add {p}", txt("p", "Nombre")),
                    cmd("Lista blanca: agregar (Bedrock)", "Por gamertag, con Floodgate", "fwhitelist add {p}", txt("p", "Gamertag")),
                    cmd("Lista blanca: quitar", "", "whitelist remove {p}", txt("p", "Nombre")),
                    cmd("Activar lista blanca", "Solo entran los permitidos", "whitelist on"),
                    cmd("Desactivar lista blanca", "Entra cualquiera", "whitelist off"),
                    cmd("Ver lista blanca", "", "whitelist list"),
                    cmd("Recargar lista blanca", "", "whitelist reload"),
                    cmd("Jugadores conectados", "", "list"),
                    cmd("Expulsar inactivos (AFK)", "Saca a quien no se mueva por un tiempo", "setidletimeout {n}", n("n", "Minutos AFK antes de expulsar (0 = nunca)", "0")),
                ),
            ),
            CmdCategory(
                "Chat y pantallas", "Chat", listOf(
                    cmd("Anuncio", "Mensaje para todos", "say {m}", txt("m", "Mensaje")),
                    cmd("Mensaje privado", "", "msg {p} {m}", p("p", "Jugador"), txt("m", "Mensaje")),
                    cmd("Título en pantalla", "Texto grande en la pantalla", "title {p} title {\"text\":\"{m}\",\"color\":\"gold\"}", t("p", "A quién"), txt("m", "Texto")),
                    cmd("Subtítulo", "Texto debajo del título", "title {p} subtitle {\"text\":\"{m}\"}\ntitle {p} title {\"text\":\"\"}", t("p", "A quién"), txt("m", "Texto")),
                    cmd("Texto sobre la barra", "Mensaje encima de la barra de objetos", "title {p} actionbar {\"text\":\"{m}\",\"color\":\"aqua\"}", t("p", "A quién"), txt("m", "Texto")),
                    cmd("Mensaje de color", "Mensaje con color en el chat", "tellraw {p} {\"text\":\"{m}\",\"color\":\"{c}\"}", t("p", "A quién"), txt("m", "Texto"), c("c", "Color", listOf("gold", "aqua", "green", "red", "light_purple", "yellow", "white", "gray"))),
                    cmd("Limpiar títulos", "", "title {p} clear", t("p", "A quién")),
                ),
            ),
            CmdCategory(
                "Mobs y entidades", "Cow", listOf(
                    cmd("Invocar", "Aparece un mob junto a un jugador", "execute at {p} run summon minecraft:{m} ~ ~ ~", p("p", "Junto a"), c("m", "Mob", MOBS)),
                    cmd("Invocar varios", "Varios mobs a la vez", { "execute at {p} run summon minecraft:{m} ~ ~ ~\n".repeat(5) }, listOf(p("p", "Junto a"), c("m", "Mob", MOBS))),
                    cmd("Rayo", "Cae un rayo junto al jugador", "execute at {p} run summon lightning_bolt ~ ~ ~", p("p", "Jugador")),
                    cmd("Fuegos artificiales", "", "execute at {p} run summon firework_rocket ~ ~1 ~ {LifeTime:20}", p("p", "Jugador")),
                    cmd("Borrar objetos tirados", "Quita lo que hay en el suelo (ayuda al lag)", "kill @e[type=item]"),
                    cmd("Borrar orbes y flechas", "", "kill @e[type=experience_orb]\nkill @e[type=arrow]"),
                    cmd("Borrar un tipo de mob", "Elimina todos los de ese tipo", "kill @e[type=minecraft:{m}]", c("m", "Mob", MOBS), danger = true),
                    cmd("Borrar mobs hostiles", "Zombis, esqueletos, creepers, arañas…", "kill @e[type=zombie]\nkill @e[type=skeleton]\nkill @e[type=creeper]\nkill @e[type=spider]\nkill @e[type=enderman]\nkill @e[type=witch]\nkill @e[type=slime]\nkill @e[type=phantom]\nkill @e[type=drowned]\nkill @e[type=husk]\nkill @e[type=stray]", danger = true),
                ),
            ),
            CmdCategory(
                "Construcción", "Brick", listOf(
                    cmd("Poner bloque", "Bajo los pies de un jugador", "execute at {p} run setblock ~ ~-1 ~ minecraft:{b}", p("p", "Jugador"), txt("b", "Bloque", "diamond_block")),
                    cmd("Rellenar zona", "Cubo alrededor de un jugador", "execute at {p} run fill ~-{r} ~-1 ~-{r} ~{r} ~-1 ~{r} minecraft:{b}", p("p", "Jugador"), n("r", "Radio", "3"), txt("b", "Bloque", "stone")),
                    cmd("Limpiar zona (aire)", "Borra bloques alrededor", "execute at {p} run fill ~-{r} ~ ~-{r} ~{r} ~{h} ~{r} air", p("p", "Jugador"), n("r", "Radio", "5"), n("h", "Alto", "5"), danger = true),
                    cmd("Plataforma de vidrio", "Debajo del jugador", "execute at {p} run fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 glass", p("p", "Jugador")),
                    cmd("Colocar estructura", "Genera una estructura junto al jugador", "execute at {p} run place structure minecraft:{s} ~ ~ ~", p("p", "Jugador"), c("s", "Estructura", STRUCTURES)),
                    cmd("Árbol", "Planta un árbol", "execute at {p} run place feature minecraft:{f} ~2 ~ ~", p("p", "Jugador"), c("f", "Tipo", listOf("oak", "birch", "spruce", "jungle_tree", "acacia", "dark_oak", "cherry", "mangrove", "fancy_oak"))),
                ),
            ),
            CmdCategory(
                "Servidor", "Server", listOf(
                    cmd("TPS (rendimiento)", "20 es perfecto", "tps"),
                    cmd("MSPT", "Milisegundos por tick (Paper)", "mspt"),
                    cmd("Versión", "", "version"),
                    cmd("Plugins", "Lista de plugins", "plugins"),
                    cmd("Jugadores de Geyser", "Quién está conectado desde Bedrock", "geyser list"),
                    cmd("Versión de Geyser", "", "geyser version"),
                    cmd("Estado de NetherNet", "Direcciones que anuncia Geyser", "geyser nethernet"),
                    cmd("Recargar Geyser", "", "geyser reload"),
                    cmd("Informe de Geyser", "Genera un enlace para pedir ayuda", "geyser dump"),
                    cmd("Rendimiento con spark", "Necesita spark", "spark tps", needs = "spark"),
                    cmd("Perfil de 30 s (spark)", "Encuentra qué causa lag", "spark profiler start --timeout 30", needs = "spark"),
                    cmd("Pregenerar mundo (Chunky)", "Genera el mapa para que no haya lag al explorar", "chunky radius {r}\nchunky start", n("r", "Radio en bloques", "1000"), needs = "chunky"),
                    cmd("Pausar pregeneración", "", "chunky pause", needs = "chunky"),
                    cmd("Continuar pregeneración", "", "chunky continue", needs = "chunky"),
                    cmd("Cancelar pregeneración", "", "chunky cancel\nchunky confirm", needs = "chunky"),
                    cmd("Apagar el servidor", "Guarda y se apaga", "stop", danger = true),
                ),
            ),
            CmdCategory(
                "Skins", "Palette", listOf(
                    cmd("Recargar skin (Bedrock)", "Con Bedrock Skin Restorer", "execute as {p} run bedrockskin", p("p", "Jugador"), needs = "bedrockskins"),
                    cmd("Recargar skin (SkinsRestorer)", "", "skin update {p}", p("p", "Jugador"), needs = "skinsrestorer"),
                    cmd("Volver a aplicar skin", "", "sr applyskin {p}", p("p", "Jugador"), needs = "skinsrestorer"),
                    cmd("Skin de una cuenta Java", "Le pone la skin de otro usuario de Java", "skin set {s} {p}", txt("s", "Usuario de Java", "Notch"), p("p", "Jugador"), needs = "skinsrestorer"),
                    cmd("Quitar skin puesta", "", "skin clear {p}", p("p", "Jugador"), needs = "skinsrestorer"),
                ),
            ),
        )
    }

    val all get() = categories.flatMap { cat -> cat.cmds.map { cat to it } }
}
