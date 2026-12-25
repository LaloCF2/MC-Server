package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.Mc
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class QuickRule(val modern: String, val legacy: String, val label: String, val help: String, val icon: ImageVector)

private val QUICK_RULES = listOf(
    QuickRule("keep_inventory", "keepInventory", "Conservar inventario", "No se pierde nada al morir", Icons.Rounded.Inventory2),
    QuickRule("advance_time", "doDaylightCycle", "La hora avanza", "Apágalo para congelar la hora", Icons.Rounded.WbSunny),
    QuickRule("advance_weather", "doWeatherCycle", "El clima cambia", "Apágalo para dejar el clima fijo", Icons.Rounded.Cloud),
    QuickRule("mob_griefing", "mobGriefing", "Los mobs rompen bloques", "Creepers y Endermen", Icons.Rounded.Whatshot),
    QuickRule("spawn_mobs", "doMobSpawning", "Aparecen mobs", "Animales y monstruos", Icons.Rounded.Pets),
    QuickRule("spawn_phantoms", "doInsomnia", "Aparecen phantoms", "Si no duermes", Icons.Rounded.Bedtime),
    QuickRule("pvp", "pvp", "PvP entre jugadores", "Pelear entre amigos", Icons.Rounded.SportsMma),
    QuickRule("fall_damage", "fallDamage", "Daño por caída", "", Icons.Rounded.ArrowDownward),
)

private val valueRx = Regex("""(?:currently set to|is set to)[:\s]+(\S+)""", RegexOption.IGNORE_CASE)

/** Tick del día (0 = 6:00 a. m.) a hora de 12 horas. */
fun mcClock(ticks: Long): String {
    val t = ((ticks % 24000) + 24000) % 24000
    val h24 = ((t / 1000 + 6) % 24).toInt()
    val m = ((t % 1000) * 60 / 1000).toInt()
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    return "%d:%02d %s".format(h12, m, if (h24 < 12) "a. m." else "p. m.")
}

private fun hourToTicks(h24: Int) = ((h24 - 6 + 24) % 24) * 1000

private data class Place(val id: String, val name: String, val icon: String, val desc: String, val biome: Boolean = false)

private val PLACES = listOf(
    Place("#minecraft:village", "Aldea", "HomeGroup", "Aldeanos para comerciar"),
    Place("minecraft:stronghold", "Fortaleza", "Portal", "Tiene el portal al End"),
    Place("minecraft:trial_chambers", "Cámaras de desafío", "Key", "Retos con premios"),
    Place("minecraft:ancient_city", "Ciudad antigua", "Bat", "Hogar del Warden"),
    Place("minecraft:mansion", "Mansión del bosque", "Castle", "Tótems de la inmortalidad"),
    Place("minecraft:monument", "Monumento oceánico", "Church", "Guardianes y esponjas"),
    Place("minecraft:desert_pyramid", "Templo del desierto", "Pyramid", "Cofres con trampa"),
    Place("minecraft:jungle_pyramid", "Templo de la jungla", "Leaf", "Palancas y flechas"),
    Place("#minecraft:shipwreck", "Barco hundido", "Ship", "Mapas del tesoro"),
    Place("#minecraft:ruined_portal", "Portal en ruinas", "NetherPortal", "Oro y obsidiana"),
    Place("minecraft:pillager_outpost", "Puesto de saqueadores", "Tower", "Ballesteros"),
    Place("minecraft:igloo", "Iglú", "IglooHouse", "A veces tiene sótano"),
    Place("minecraft:cherry_grove", "Bosque de cerezos", "Flower", "", true),
    Place("minecraft:mushroom_fields", "Isla de champiñones", "Mushroom", "", true),
    Place("minecraft:pale_garden", "Jardín pálido", "Fog", "", true),
    Place("minecraft:badlands", "Badlands", "Terrain", "", true),
    Place("minecraft:ice_spikes", "Picos de hielo", "IcePeak", "", true),
    Place("minecraft:jungle", "Jungla", "Palm", "", true),
    Place("minecraft:desert", "Desierto", "Cactus", "", true),
    Place("minecraft:dark_forest", "Bosque oscuro", "Pine", "", true),
)

@Composable
fun WorldControlScreen(nav: Nav, onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val players by ServerManager.players.collectAsState()
    val running = state == ServerState.RUNNING
    val rules = remember { mutableStateMapOf<String, Boolean>() }
    var border by remember { mutableFloatStateOf(5000f) }
    var tick by remember { mutableFloatStateOf(20f) }
    var diff by remember { mutableIntStateOf(2) }
    var clock by remember { mutableStateOf<String?>(null) }
    var ticksNow by remember { mutableStateOf<Long?>(null) }
    var dayCount by remember { mutableStateOf<Long?>(null) }
    var hour by remember { mutableFloatStateOf(12f) }
    var weatherTime by remember { mutableIntStateOf(1) }
    var who by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Pair<String, String>?>(null) }
    var searching by remember { mutableStateOf<String?>(null) }
    var pickPlace by remember { mutableStateOf(false) }
    LaunchedEffect(players) { if (who != null && players.none { it.name == who }) who = null }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        QUICK_RULES.forEach { r ->
            val out = ServerManager.sendAndCapture(listOf("gamerule ${Mc.rule(r.modern, r.legacy)}"), 400)
            out.firstNotNullOfOrNull { valueRx.find(it)?.groupValues?.get(1) }?.let { rules[r.modern] = it.trim('.').toBoolean() }
        }
        val d = ServerManager.sendAndCapture(listOf("difficulty"), 500).joinToString(" ").lowercase()
        diff = when {
            "peaceful" in d -> 0
            "easy" in d -> 1
            "hard" in d -> 3
            else -> 2
        }
        while (true) {
            // 26.x usa líneas de tiempo ("Timeline minecraft:day is at N tick(s)"); antes era "The time is N"
            val out = ServerManager.sendAndCapture(listOf("time query day", "time query daytime"), 800)
            val timeline = out.firstNotNullOfOrNull { Regex("""Timeline minecraft:day is at (\d+)""").find(it)?.groupValues?.get(1)?.toLongOrNull() }
            if (timeline != null) {
                clock = mcClock(timeline); ticksNow = timeline % 24000; dayCount = null
            } else {
                val nums = out.mapNotNull { Regex("""time is (\d+)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toLongOrNull() }
                nums.getOrNull(0)?.let { dayCount = it }
                nums.getOrNull(1)?.let { clock = mcClock(it); ticksNow = it }
            }
            delay(10_000)
        }
    }

    fun run(vararg c: String) = CmdRunner.run(c.toList())
    val at = who?.let { "execute at $it run " } ?: ""
    val place = who ?: "el spawn"

    fun search(p: Place) {
        if (!running) { UiBus.toast("Enciende el servidor"); return }
        searching = p.name; found = null
        AppScope.launch {
            val cmd = "${at}locate ${if (p.biome) "biome" else "structure"} ${p.id}"
            val out = ServerManager.sendAndAwait(cmd, 25_000, 200) { it.contains("nearest", true) || it.contains("could not find", true) || it.contains("There is no", true) || it.contains("Unknown", true) }
            val m = out.firstNotNullOfOrNull { Regex("""\[(-?\d+),\s*(~|-?\d+),\s*(-?\d+)]""").find(it) }
            val dist = out.firstNotNullOfOrNull { Regex("""\((\d+) blocks? away\)""").find(it)?.groupValues?.get(1) }
            found = if (m != null) p.name to "${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}" + (dist?.let { "|$it" } ?: "") else p.name to ""
            searching = null
        }
    }

    if (pickPlace) {
        var biomes by remember { mutableStateOf(false) }
        PickerSheet("Buscar lugares", { pickPlace = false }, "Se busca el más cercano ${who?.let { "a $it" } ?: "al spawn"}", Icons.Rounded.TravelExplore, Palette.Bedrock) {
            SegmentedTabs(listOf("Estructuras", "Biomas"), if (biomes) 1 else 0, { biomes = it == 1 })
            Spacer(Modifier.height(12.dp))
            TileGrid { PLACES.filter { it.biome == biomes }.forEach { p -> ActionTile(p.name, GameIcons.of(p.icon), { pickPlace = false; search(p) }, tint = if (biomes) Palette.Ok else Palette.Bedrock) } }
            if (!biomes) {
                Spacer(Modifier.height(8.dp))
                Text("Las estructuras del Nether y del End se buscan estando en esa dimensión.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Control del mundo", subtitle = if (running) "Todo se aplica al momento" else "Enciende el servidor para usarlo", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ServerOffBanner("Enciéndelo para controlar el mundo")

            // ---------------- Ahora mismo ----------------
            GlassCard(Modifier.enterAnim(0), highlight = MaterialTheme.colorScheme.primary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val h = ticksNow?.let { ((it % 24000) / 1000 + 6) % 24 }
                    val (skyIcon, skyColor) = when (h) {
                        null -> GameIcons.Earth to Palette.TextDim
                        in 5..7 -> Icons.Rounded.WbTwilight to Palette.Warn
                        in 8..16 -> Icons.Rounded.WbSunny to Palette.Warn
                        in 17..19 -> Icons.Rounded.WbTwilight to Palette.Java
                        else -> GameIcons.Moon to Palette.Info
                    }
                    IconBadge(skyIcon, skyColor, 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(clock ?: "--:--", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Hora en el mundo" + (dayCount?.let { " · Día ${it + 1}" } ?: "") + " · " + listOf("Pacífico", "Fácil", "Normal", "Difícil")[diff],
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                PlayerPicker(who, { who = it.takeIf { n -> n != "@a" } }, label = "Aplicar las acciones de lugar en", onlineOnly = true, everyone = "El spawn del mundo", tint = MaterialTheme.colorScheme.primary)
            }

            // ---------------- Hora ----------------
            GlassCard(Modifier.enterAnim(1)) {
                CardHeader(Icons.Rounded.Schedule, "Hora del día", Palette.Warn, "Toca una hora o elige una exacta con la barra.")
                ActionGroup("") {
                    SoftButton("Amanecer\n6 a.\u00a0m.", Icons.Rounded.WbTwilight, { run("time set 0") }, tint = Palette.Warn)
                    SoftButton("Mediodía\n12 p.\u00a0m.", Icons.Rounded.LightMode, { run("time set noon") }, tint = Palette.Warn)
                    SoftButton("Atardecer\n6 p.\u00a0m.", Icons.Rounded.WbTwilight, { run("time set 12000") }, tint = Palette.Bedrock)
                    SoftButton("Noche\n7 p.\u00a0m.", Icons.Rounded.DarkMode, { run("time set night") }, tint = Palette.Info)
                    SoftButton("Medianoche\n12 a.\u00a0m.", Icons.Rounded.NightsStay, { run("time set midnight") }, tint = Palette.Info)
                }
                SettingSlider("Hora exacta", mcClock(hourToTicks(hour.toInt()).toLong()), hour, 0f..23f, steps = 22, onChange = { hour = it })
                ActionGroup("") {
                    SoftButton("Poner esta hora", Icons.Rounded.Check, { run("time set ${hourToTicks(hour.toInt())}") })
                    SoftButton("Siempre de día", Icons.Rounded.WbSunny, { run("time set noon", "gamerule ${Mc.rule("advance_time", "doDaylightCycle")} false"); rules["advance_time"] = false }, tint = Palette.Warn)
                    SoftButton("Siempre de noche", Icons.Rounded.Bedtime, { run("time set midnight", "gamerule ${Mc.rule("advance_time", "doDaylightCycle")} false"); rules["advance_time"] = false }, tint = Palette.Info)
                    SoftButton("Que vuelva a avanzar", Icons.Rounded.PlayArrow, { run("gamerule ${Mc.rule("advance_time", "doDaylightCycle")} true"); rules["advance_time"] = true }, tint = Palette.Ok)
                    SoftButton("Saltar 1 día", Icons.Rounded.SkipNext, { run("time add 24000") }, tint = Palette.TextDim)
                }
            }

            // ---------------- Clima ----------------
            GlassCard(Modifier.enterAnim(2)) {
                CardTitle(Icons.Rounded.Cloud, "Clima", Palette.Info)
                Text("¿Por cuánto tiempo?", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                val durations = listOf("5 min" to 6000, "20 min" to 24000, "1 hora" to 72000, "Para siempre" to 0)
                Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durations.forEachIndexed { i, (label, _) -> SoftChip(weatherTime == i, { weatherTime = i }, label = { Text(label) }) }
                }
                fun w(kind: String) {
                    val ticks = durations[weatherTime].second
                    if (ticks == 0) run("weather $kind", "gamerule ${Mc.rule("advance_weather", "doWeatherCycle")} false").also { rules["advance_weather"] = false }
                    else run("weather $kind ${ticks / 20}s", "gamerule ${Mc.rule("advance_weather", "doWeatherCycle")} true").also { rules["advance_weather"] = true }
                }
                ActionGroup("") {
                    SoftButton("Despejado", Icons.Rounded.WbSunny, { w("clear") }, tint = Palette.Ok)
                    SoftButton("Lluvia", Icons.Rounded.WaterDrop, { w("rain") }, tint = Palette.Info)
                    SoftButton("Tormenta", Icons.Rounded.Thunderstorm, { w("thunder") }, tint = Palette.Bad)
                    SoftButton("Rayo en $place", Icons.Rounded.Bolt, { run(if (who != null) "execute at $who run summon minecraft:lightning_bolt ~ ~ ~" else "summon minecraft:lightning_bolt 0 100 0") }, tint = Palette.Warn)
                }
            }

            // ---------------- Dificultad ----------------
            GlassCard(Modifier.enterAnim(3)) {
                CardTitle(Icons.Rounded.Shield, "Dificultad", Palette.Bad)
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(listOf("Pacífico", "Fácil", "Normal", "Difícil"), diff, {
                    diff = it
                    run("difficulty " + listOf("peaceful", "easy", "normal", "hard")[it])
                })
                Text(
                    listOf(
                        "Sin monstruos y no da hambre. Ideal para construir.",
                        "Monstruos débiles, el hambre no mata.",
                        "Como el juego normal.",
                        "Monstruos fuertes, el hambre sí mata, los zombis rompen puertas.",
                    )[diff],
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                )
            }

            // ---------------- Reglas rápidas ----------------
            GlassCard(Modifier.enterAnim(4)) {
                CardTitle(Icons.Rounded.Rule, "Reglas rápidas", Palette.Ok)
                QUICK_RULES.forEach { r ->
                    val v = rules[r.modern]
                    SettingSwitch(
                        r.label, if (v == null) "Valor desconocido" else r.help.ifEmpty { null }, v ?: false,
                        onChange = { rules[r.modern] = it; run("gamerule ${Mc.rule(r.modern, r.legacy)} $it") },
                        icon = r.icon, enabled = running,
                    )
                }
                TextButton(onClick = { nav.push(Route.GameRules) }) { Text("Ver todas las reglas y estilos de juego") }
            }

            // ---------------- Buscar lugares ----------------
            GlassCard(Modifier.enterAnim(5).animateContentSize()) {
                CardHeader(Icons.Rounded.TravelExplore, "Buscar lugares", Palette.Bedrock, "Encuentra el más cercano ${who?.let { "a $it" } ?: "al spawn"} y ve ahí al instante")
                Spacer(Modifier.height(12.dp))
                PickerField(
                    "¿Qué buscas?", searching ?: found?.first ?: "Aldeas, templos, biomas…", PLACES.firstOrNull { it.name == (searching ?: found?.first) }?.let { GameIcons.of(it.icon) } ?: GameIcons.Compass,
                    { pickPlace = true }, tint = Palette.Bedrock, busy = searching != null,
                )
                found?.let { (name, coords) ->
                    Spacer(Modifier.height(8.dp))
                    if (coords.isEmpty()) Text("No se encontró $name cerca (o no existe en esta dimensión).", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                    else {
                        val (xyz, dist) = coords.split('|').let { it[0] to it.getOrNull(1) }
                        Text("$name" + (dist?.let { " a $it bloques" } ?: ""), style = MaterialTheme.typography.titleSmall)
                        Text(xyz.split(' ').let { "X ${it[0]} · Z ${it[2]}" + if (it[1] != "~") " · altura ${it[1]}" else "" }, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                        val parts = xyz.split(' ')
                        val tpY = if (parts[1] == "~") "~" else parts[1]
                        ActionGroup("") {
                            if (who != null) SoftButton("Llevar a $who", Icons.Rounded.NearMe, { run("tp $who ${parts[0]} ${if (tpY == "~") "200" else tpY} ${parts[2]}", "effect give $who minecraft:slow_falling 30 0 true") })
                            SoftButton("Llevar a todos", Icons.Rounded.Groups, { run("tp @a ${parts[0]} ${if (tpY == "~") "200" else tpY} ${parts[2]}", "effect give @a minecraft:slow_falling 30 0 true") })
                        }
                        Text("Si la altura no se sabe, llegan desde arriba con caída lenta.", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                    }
                }
            }

            // ---------------- Spawn ----------------
            GlassCard(Modifier.enterAnim(6)) {
                CardHeader(Icons.Rounded.Home, "Punto de aparición (spawn)", Palette.Ok, if (who == null) "Primero elige un jugador arriba" else "Usa el lugar donde está $who")
                ActionGroup("") {
                    SoftButton(if (who == null) "Poner el spawn aquí" else "Poner el spawn donde está $who", Icons.Rounded.PinDrop, {
                        if (who == null) UiBus.toast("Elige un jugador arriba") else run("execute at $who run setworldspawn ~ ~ ~")
                    })
                    SoftButton(if (who == null) "Llevar a todos" else "Llevar a todos con $who", Icons.Rounded.Groups, {
                        if (who == null) UiBus.toast("Elige un jugador arriba") else run("tp @a $who")
                    }, tint = Palette.Info)
                    SoftButton("Que todos reaparezcan ahí", Icons.Rounded.Bed, {
                        if (who == null) UiBus.toast("Elige un jugador arriba") else run("execute at $who run spawnpoint @a ~ ~ ~")
                    }, tint = Palette.Bedrock)
                }
            }

            // ---------------- Velocidad ----------------
            if (Mc.hasTick) {
                GlassCard(Modifier.enterAnim(7)) {
                    CardHeader(Icons.Rounded.Speed, "Velocidad del juego", Palette.Bedrock, "Todo va más rápido o más lento: plantas, mobs, día… 20 es lo normal.")
                    SettingSlider(
                        "Velocidad", "${tick.toInt()}${if (tick.toInt() == 20) " (normal)" else " (x${"%.1f".format(tick / 20)})"}",
                        tick, 1f..100f, onChange = { tick = it },
                    )
                    ActionGroup("") {
                        SoftButton("Aplicar", Icons.Rounded.Check, { run("tick rate ${tick.toInt()}") })
                        SoftButton("Normal", Icons.Rounded.Restore, { tick = 20f; run("tick rate 20") }, tint = Palette.Ok)
                        SoftButton("Pausar el mundo", Icons.Rounded.AcUnit, { run("tick freeze") }, tint = Palette.Info)
                        SoftButton("Quitar pausa", Icons.Rounded.PlayArrow, { run("tick unfreeze") }, tint = Palette.Ok)
                        SoftButton("Avanzar 1 segundo", Icons.Rounded.SkipNext, { run("tick step 20") }, tint = Palette.TextDim)
                    }
                }
            }

            // ---------------- Borde ----------------
            GlassCard(Modifier.enterAnim(8)) {
                CardHeader(Icons.Rounded.CropFree, "Borde del mundo", Palette.Warn, "Un muro invisible: nadie puede pasar de ahí. Útil para que el mundo no crezca y el teléfono no se llene.")
                SettingSlider(
                    "Tamaño", "${border.toInt()} bloques de lado", border, 100f..30000f, steps = 0,
                    onChange = { border = (it / 100).toInt() * 100f },
                )
                ActionGroup("") {
                    SoftButton("Aplicar en $place", Icons.Rounded.Check, { run("${at}worldborder center ${if (who != null) "~ ~" else "0 0"}", "worldborder set ${border.toInt()}") })
                    SoftButton("Crecer poco a poco (1 min)", Icons.Rounded.OpenInFull, { run("worldborder set ${border.toInt()} 60") }, tint = Palette.Ok)
                    SoftButton("Quitar borde", Icons.Rounded.Close, { run("worldborder set 59999968") }, tint = Palette.Bad)
                }
            }

            // ---------------- Limpieza ----------------
            GlassCard(Modifier.enterAnim(9)) {
                CardHeader(Icons.Rounded.CleaningServices, "Limpieza y lag", Palette.Ok, "Si el servidor va lento, borra cosas sueltas.")
                ActionGroup("") {
                    SoftButton("Objetos tirados", Icons.Rounded.DeleteSweep, { run("kill @e[type=item]") }, tint = Palette.Warn)
                    SoftButton("Orbes y flechas", Icons.Rounded.DeleteOutline, { run("kill @e[type=experience_orb]", "kill @e[type=arrow]", "kill @e[type=spectral_arrow]") }, tint = Palette.Warn)
                    SoftButton("Monstruos", Icons.Rounded.BugReport, {
                        run(*listOf("zombie", "skeleton", "creeper", "spider", "cave_spider", "enderman", "witch", "slime", "phantom", "drowned", "husk", "stray", "bogged", "pillager", "vindicator", "zombie_villager", "silverfish", "breeze").map { "kill @e[type=minecraft:$it]" }.toTypedArray())
                    }, tint = Palette.Bad)
                    SoftButton("Guardar mundo", Icons.Rounded.Save, { run("save-all flush") }, tint = Palette.Ok)
                    SoftButton("Ver rendimiento", Icons.Rounded.Speed, { run("tps", "mspt") }, tint = Palette.Info)
                    SoftButton("Soltar chunks forzados", Icons.Rounded.GridOff, { run("forceload remove all") }, tint = Palette.TextDim)
                    SoftButton("Pregenerar 1000 bloques", Icons.Rounded.Map, { run("chunky radius 1000", "chunky start") }, tint = Palette.Bedrock)
                }
                Text("Pregenerar necesita el plugin Chunky.", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
            }

            GlassCard(Modifier.enterAnim(10)) {
                CardTitle(Icons.Rounded.Public, "Más del mundo", Palette.Info)
                ActionGroup("") {
                    SoftButton("Mundos y respaldos", Icons.Rounded.Backup, { nav.push(Route.Worlds) }, tint = Palette.Ok)
                    SoftButton("Mapa de la semilla", Icons.Rounded.Map, { nav.push(Route.Content()) }, tint = Palette.Bedrock)
                    SoftButton("Todos los comandos", Icons.Rounded.Terminal, { nav.push(Route.Commands) })
                    SoftButton("Convertir Java a Bedrock", Icons.Rounded.SwapHoriz, { nav.push(Route.Converter) }, tint = Palette.Bedrock)
                    SoftButton("Propiedades", Icons.Rounded.Tune, { nav.push(Route.Properties) }, tint = Palette.TextDim)
                }
            }
        }
    }
}

@Composable
fun CardTitle(icon: ImageVector, title: String, color: androidx.compose.ui.graphics.Color) {
    CardHeader(icon, title, color)
    Spacer(Modifier.height(4.dp))
}
