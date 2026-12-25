package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.InstalledState

/** Regla del juego. Minecraft 1.21.11+ cambió los nombres a snake_case; se guarda el viejo para servidores 1.x. */
private data class Rule(
    val name: String, val legacy: String?, val label: String, val help: String, val default: String,
    val number: Boolean = false, val inverted: Boolean = false,
)

private val RULES: List<Pair<String, List<Rule>>> = listOf(
    "Jugadores" to listOf(
        Rule("keep_inventory", "keepInventory", "Conservar inventario al morir", "No se tiran tus cosas ni la experiencia", "false"),
        Rule("pvp", "pvp", "PvP (pelear entre jugadores)", "Apágalo para que nadie se pueda lastimar", "true"),
        Rule("immediate_respawn", "doImmediateRespawn", "Reaparecer al instante", "Sin pantalla de muerte", "false"),
        Rule("natural_health_regeneration", "naturalRegeneration", "La vida se regenera sola", "Si tienes la barra de comida llena", "true"),
        Rule("fall_damage", "fallDamage", "Daño por caída", "", "true"),
        Rule("fire_damage", "fireDamage", "Daño por fuego y lava", "", "true"),
        Rule("drowning_damage", "drowningDamage", "Daño por ahogarse", "", "true"),
        Rule("freeze_damage", "freezeDamage", "Daño por congelarse", "En la nieve polvo", "true"),
        Rule("players_sleeping_percentage", "playersSleepingPercentage", "Cuántos deben dormir (%)", "0 o 1 = basta con que duerma uno", "100", number = true),
        Rule("respawn_radius", "spawnRadius", "Radio de aparición", "Qué tan lejos del spawn apareces (bloques)", "10", number = true),
        Rule("ender_pearls_vanish_on_death", "enderPearlsVanishOnDeath", "Las perlas lanzadas desaparecen al morir", "", "true"),
        Rule("limited_crafting", "doLimitedCrafting", "Solo recetas desbloqueadas", "Solo puedes craftear lo que ya aprendiste", "false"),
        Rule("locator_bar", "locatorBar", "Barra para ubicar jugadores", "Muestra hacia dónde están los demás", "true"),
        Rule("spectators_generate_chunks", "spectatorsGenerateChunks", "Espectadores cargan el mundo", "Apágalo para ahorrar en el teléfono", "true"),
    ),
    "Mobs" to listOf(
        Rule("spawn_mobs", "doMobSpawning", "Aparecen mobs", "Animales y monstruos de forma natural", "true"),
        Rule("spawn_monsters", null, "Aparecen monstruos", "Solo los hostiles (zombis, creepers…)", "true"),
        Rule("mob_griefing", "mobGriefing", "Los mobs rompen o mueven bloques", "Creepers, Endermen, aldeanos…", "true"),
        Rule("spawn_phantoms", "doInsomnia", "Aparecen phantoms", "Si no duermes varias noches", "true"),
        Rule("spawn_patrols", "doPatrolSpawning", "Patrullas de saqueadores", "", "true"),
        Rule("spawn_wandering_traders", "doTraderSpawning", "Comerciante errante", "", "true"),
        Rule("spawn_wardens", "doWardenSpawning", "Aparece el Warden", "En la Ciudad Antigua", "true"),
        Rule("raids", "disableRaids", "Asaltos a aldeas", "Con el efecto de Mal Presagio", "true", inverted = true),
        Rule("spawner_blocks_work", "spawnerBlocksEnabled", "Los generadores de mobs funcionan", "", "true"),
        Rule("forgive_dead_players", "forgiveDeadPlayers", "Los mobs enojados te perdonan al morir", "", "true"),
        Rule("universal_anger", "universalAnger", "Enojo contra todos", "Si atacas a un mob neutral, se enoja con todos", "false"),
        Rule("max_entity_cramming", "maxEntityCramming", "Mobs amontonados antes de asfixiarse", "Bájalo si hay lag con granjas", "24", number = true),
    ),
    "Lo que se tira" to listOf(
        Rule("block_drops", "doTileDrops", "Los bloques sueltan objetos", "Al romperlos", "true"),
        Rule("mob_drops", "doMobLoot", "Los mobs sueltan objetos", "Al morir", "true"),
        Rule("entity_drops", "doEntityDrops", "Barcos, carros y marcos sueltan objetos", "", "true"),
        Rule("tnt_explodes", null, "La TNT explota", "", "true"),
        Rule("block_explosion_drop_decay", "blockExplosionDropDecay", "Explosiones de bloques pierden objetos", "", "true"),
        Rule("mob_explosion_drop_decay", "mobExplosionDropDecay", "Explosiones de mobs pierden objetos", "", "true"),
        Rule("tnt_explosion_drop_decay", "tntExplosionDropDecay", "Explosiones de TNT pierden objetos", "", "false"),
        Rule("projectiles_can_break_blocks", "projectilesCanBreakBlocks", "Los proyectiles rompen bloques", "", "true"),
    ),
    "Mundo" to listOf(
        Rule("advance_time", "doDaylightCycle", "Ciclo de día y noche", "Apágalo para que siempre sea la misma hora", "true"),
        Rule("advance_weather", "doWeatherCycle", "El clima cambia", "", "true"),
        Rule("random_tick_speed", "randomTickSpeed", "Velocidad de crecimiento", "Plantas, árboles, hielo… (3 normal, 0 nada crece)", "3", number = true),
        Rule("fire_spread_radius_around_player", null, "Distancia a la que el fuego se propaga", "0 = el fuego no se propaga", "128", number = true),
        Rule("spread_vines", "doVinesSpread", "Las enredaderas crecen", "", "true"),
        Rule("water_source_conversion", "waterSourceConversion", "Fuentes de agua infinitas", "", "true"),
        Rule("lava_source_conversion", "lavaSourceConversion", "Fuentes de lava infinitas", "", "false"),
        Rule("max_snow_accumulation_height", "snowAccumulationHeight", "Altura de la nieve al nevar", "En capas", "1", number = true),
        Rule("allow_entering_nether_using_portals", null, "Se puede ir al Nether", "", "true"),
        Rule("players_nether_portal_default_delay", "playersNetherPortalDefaultDelay", "Espera en el portal (ticks)", "80 = 4 segundos", "80", number = true),
        Rule("max_minecart_speed", "minecartMaxSpeed", "Velocidad máxima de carritos", "", "8", number = true),
        Rule("global_sound_events", null, "Sonidos que se oyen en todo el mundo", "Wither, dragón…", "true"),
    ),
    "Chat y comandos" to listOf(
        Rule("show_death_messages", "showDeathMessages", "Mensajes de muerte", "", "true"),
        Rule("show_advancement_messages", "announceAdvancements", "Anunciar logros", "", "true"),
        Rule("send_command_feedback", "sendCommandFeedback", "Mostrar respuesta de comandos", "", "true"),
        Rule("command_block_output", "commandBlockOutput", "Mensajes de bloques de comandos", "", "true"),
        Rule("command_blocks_work", "commandBlocksEnabled", "Los bloques de comandos funcionan", "", "true"),
        Rule("log_admin_commands", "logAdminCommands", "Avisar a los admins de comandos", "", "true"),
        Rule("reduced_debug_info", "reducedDebugInfo", "Ocultar coordenadas en F3", "Para Java", "false"),
    ),
    "Anti-trampas" to listOf(
        Rule("player_movement_check", "disablePlayerMovementCheck", "Revisar movimiento de jugadores", "Apágalo si a alguien lo regresa el servidor", "true", inverted = true),
        Rule("elytra_movement_check", "disableElytraMovementCheck", "Revisar vuelo con élitros", "", "true", inverted = true),
    ),
)

private data class Preset(val title: String, val desc: String, val values: Map<String, String>)

private val SECTION_ICONS = mapOf("Jugadores" to "Heart", "Mobs" to "Skull", "Lo que se tira" to "Gift", "Mundo" to "Earth", "Chat y comandos" to "Chat", "Anti-trampas" to "Shield")
private val PRESET_ICONS = mapOf("Normal" to "GamePad", "Entre amigos" to "Handshake", "Construir" to "Hammer", "Difícil" to "Skull", "PvP" to "Swords", "Ahorrar batería" to "Snail")

private val PRESETS = listOf(
    Preset("Normal", "Como el juego original", RULES.flatMap { it.second }.associate { it.name to it.default }),
    Preset(
        "Entre amigos", "No se pierde nada al morir, basta que uno duerma, sin phantoms",
        mapOf("keep_inventory" to "true", "players_sleeping_percentage" to "1", "spawn_phantoms" to "false", "mob_griefing" to "false", "immediate_respawn" to "true"),
    ),
    Preset(
        "Construir", "Siempre de día, sin clima, sin monstruos ni fuego",
        mapOf("advance_time" to "false", "advance_weather" to "false", "spawn_monsters" to "false", "spawn_phantoms" to "false", "fire_spread_radius_around_player" to "0", "mob_griefing" to "false", "fall_damage" to "false"),
    ),
    Preset(
        "Difícil", "Se pierde todo, sin regeneración natural",
        mapOf("keep_inventory" to "false", "natural_health_regeneration" to "false", "players_sleeping_percentage" to "100", "spawn_phantoms" to "true"),
    ),
    Preset("PvP", "Peleas: reaparecer rápido y se cae todo", mapOf("pvp" to "true", "keep_inventory" to "false", "immediate_respawn" to "true", "show_death_messages" to "true")),
    Preset("Ahorrar batería", "Menos cosas que procesar en el teléfono", mapOf("random_tick_speed" to "2", "max_entity_cramming" to "12", "spectators_generate_chunks" to "false", "spawn_patrols" to "false")),
)

private val ruleRx = Regex("""(?:Gamerule|Game rule)\s+(?:minecraft:)?(\w+)\s+is currently set to:?\s*(\S+)""", RegexOption.IGNORE_CASE)

@Composable
fun GameRulesScreen(onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val running = state == ServerState.RUNNING
    val values = remember { mutableStateMapOf<String, String>() }
    val mc = InstalledState.paper.collectAsState().value?.mcVersion ?: ""
    val legacy = mc.startsWith("1.") && VersionCmp.compare(mc, "1.21.11") < 0
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Preset?>(null) }

    fun cmdName(r: Rule) = if (legacy && r.legacy != null) r.legacy else r.name
    fun cmdValue(r: Rule, v: String) = if (legacy && r.inverted) (!v.toBoolean()).toString() else v
    fun visible(r: Rule) = !legacy || r.legacy != null

    suspend fun readAll() {
        loading = true
        val rules = RULES.flatMap { it.second }.filter { visible(it) }
        val out = ServerManager.sendAndCapture(rules.map { "gamerule ${cmdName(it)}" }, 3500)
        out.forEach { line ->
            ruleRx.find(line)?.let { m ->
                val r = rules.firstOrNull { it.name == m.groupValues[1] || it.legacy == m.groupValues[1] }
                if (r != null) values[r.name] = cmdValue(r, m.groupValues[2].trim('.'))
            }
        }
        loading = false
    }
    LaunchedEffect(running) { if (running) readAll() }

    fun apply(r: Rule, v: String) {
        if (!running) { UiBus.toast("Enciende el servidor para cambiar las reglas"); return }
        values[r.name] = v
        ServerManager.send("gamerule ${cmdName(r)} ${cmdValue(r, v)}")
    }

    asking?.let { p ->
        ConfirmDialog("Estilo ${p.title}", p.desc + ".\n\nCambia ${p.values.size} reglas del mundo.", confirm = "Usar", onConfirm = {
            val all = RULES.flatMap { it.second }
            p.values.forEach { (k, v) -> all.firstOrNull { it.name == k }?.takeIf { visible(it) }?.let { apply(it, v) } }
            if (running) UiBus.toast("Listo: ${p.title}")
        }, onDismiss = { asking = null })
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Reglas del juego", subtitle = if (running) "Cambian al momento en el mundo" else "Enciende el servidor para cambiarlas", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ServerOffBanner("Enciéndelo para cambiar las reglas")
            GlassCard(Modifier.enterAnim(0)) {
                CardHeader(Icons.Rounded.AutoFixHigh, "Estilos de juego", MaterialTheme.colorScheme.primary, "Cambia varias reglas de una vez.")
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    PRESETS.forEach { p -> SoftButton(p.title, GameIcons.of(PRESET_ICONS[p.title] ?: ""), { asking = p }) }
                }
            }
            OutlinedTextField(
                query, { query = it }, label = { Text("Buscar regla") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
            )
            RULES.forEachIndexed { i, (section, rules) ->
                val shown = rules.filter { visible(it) && (query.isBlank() || it.label.contains(query, true) || it.help.contains(query, true) || it.name.contains(query, true)) }
                if (shown.isEmpty()) return@forEachIndexed
                GlassCard(Modifier.enterAnim(i + 1).animateContentSize(), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    CardHeader(GameIcons.of(SECTION_ICONS[section] ?: ""), section, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    shown.forEach { r ->
                        val v = values[r.name] ?: r.default
                        val changed = v != r.default
                        if (r.number) {
                            NumberRule(r, v, changed, running) { apply(r, it) }
                        } else {
                            SettingSwitch(
                                r.label + if (changed) " •" else "",
                                r.help.ifEmpty { null }, v == "true", { apply(r, it.toString()) }, enabled = running,
                            )
                        }
                    }
                }
            }
            Text(
                "• = distinto al normal. Los valores se leen del servidor al abrir esta pantalla.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NumberRule(r: Rule, value: String, changed: Boolean, enabled: Boolean, onSet: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.label + if (changed) " •" else "", style = MaterialTheme.typography.bodyLarge)
            if (r.help.isNotEmpty()) Text(r.help, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }
        IconButton({ val n = (text.toIntOrNull() ?: 0) - 1; text = n.coerceAtLeast(0).toString(); onSet(text) }, enabled = enabled) { Icon(Icons.Rounded.Remove, "Menos") }
        OutlinedTextField(
            text, { t -> text = t.filter(Char::isDigit).take(6) }, singleLine = true, modifier = Modifier.width(84.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = enabled,
        )
        IconButton({ val n = (text.toIntOrNull() ?: 0) + 1; text = n.toString(); onSet(text) }, enabled = enabled) { Icon(Icons.Rounded.Add, "Más") }
    }
    if (text != value && text.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton({ onSet(text) }) { Text("Aplicar $text") }
            TextButton({ text = r.default; onSet(r.default) }) { Text("Normal (${r.default})") }
        }
    }
}
