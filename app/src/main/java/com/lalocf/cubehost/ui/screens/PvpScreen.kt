package com.lalocf.cubehost.ui.screens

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.ItemForge
import com.lalocf.cubehost.tools.Mc
import com.lalocf.cubehost.tools.Texts
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Arena PvP: rondas rápidas entre amigos con kits, marcador, equipos y cuenta regresiva. */
@Composable
fun PvpScreen(onBack: () -> Unit, onForge: () -> Unit) {
    val players by ServerManager.players.collectAsState()
    val state by ServerManager.state.collectAsState()
    var host by remember { mutableStateOf(players.firstOrNull()?.name ?: "") }
    LaunchedEffect(players) { if (players.none { it.name == host }) host = players.firstOrNull()?.name ?: "" }
    var kitId by remember { mutableStateOf("guerrero") }
    var arenaSize by remember { mutableIntStateOf(40) }
    var elimination by remember { mutableStateOf(true) }
    var shrink by remember { mutableStateOf(false) }
    var prize by remember { mutableStateOf(true) }
    var spread by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(0) }
    val round by com.lalocf.cubehost.tools.Arena.round.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(round) { while (round != null) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(Unit) { ItemForge.loadKits() }
    val customs by ItemForge.customKits.collectAsState()
    val kits = customs + ItemForge.BUILTIN_KITS
    val kit = kits.firstOrNull { it.id == kitId } ?: kits.first()

    fun countdown() {
        if (state != ServerState.RUNNING) { UiBus.toast("Enciende el servidor primero"); return }
        AppScope.launch {
            ServerManager.send("title @a times 0 20 5", echo = false)
            for (n in 3 downTo 1) {
                ServerManager.send("title @a title {\"text\":\"$n\",\"color\":\"gold\",\"bold\":true}", echo = false)
                ServerManager.send("execute as @a at @s run playsound minecraft:block.note_block.pling master @s ~ ~ ~ 1 1", echo = false)
                delay(1000)
            }
            ServerManager.send("title @a title ${com.lalocf.cubehost.tools.Texts.component(com.lalocf.cubehost.tools.Texts.startText.value, "red")}", echo = false)
            ServerManager.send("execute as @a at @s run playsound minecraft:entity.ender_dragon.growl master @s ~ ~ ~ 1 1", echo = false)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Arena PvP", subtitle = "Rondas entre amigos: kits, marcador y equipos", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassCard(Modifier.enterAnim(0), highlight = Palette.Bad) {
                CardTitle(Icons.Rounded.SportsMma, "Ronda rápida", Palette.Bad)
                Text(
                    "1) Elige el kit · 2) Toca \"Empezar ronda\": vacía inventarios, cura, da el kit a todos y hace la cuenta 3, 2, 1.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    kits.forEach { k -> FilterChip(kit.id == k.id, { kitId = k.id }, label = { Text("${k.emoji} ${k.name}") }) }
                }
                Text(kit.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
                SettingSwitch("Eliminación", "Al morir pasas a espectador; el último en pie gana", elimination, { elimination = it }, icon = Icons.Rounded.PersonOff)
                SettingSwitch("Zona que se cierra", "El borde se hace chico poco a poco", shrink, { shrink = it }, icon = Icons.Rounded.CloseFullscreen)
                SettingSwitch("Premio al ganador", "5 diamantes", prize, { prize = it }, icon = Icons.Rounded.EmojiEvents)
                SettingSwitch("Repartirlos por la arena", "Cada uno aparece en un lugar distinto (elige un jugador en Arena)", spread, { spread = it }, icon = Icons.Rounded.Shuffle)
                Text("Tiempo de la ronda", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Sin límite", 2 to "2 min", 3 to "3 min", 5 to "5 min", 10 to "10 min").forEach { (m, l) ->
                        FilterChip(minutes == m, { minutes = m }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                val r = round
                if (r != null) {
                    val left = if (r.minutes > 0) r.minutes * 60 - ((now - r.startedAt) / 1000).toInt() else null
                    GlassCard(padding = PaddingValues(12.dp), highlight = Palette.Warn) {
                        Text("🔴 Ronda en curso", style = MaterialTheme.typography.titleSmall, color = Palette.Warn)
                        Text(
                            listOfNotNull(
                                left?.let { "Quedan ${it.coerceAtLeast(0) / 60}:${"%02d".format(it.coerceAtLeast(0) % 60)}" },
                                r.alive?.let { "$it en pie" },
                                if (r.elimination) "Eliminación" else null,
                            ).joinToString(" · ").ifEmpty { "Peleando…" },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GradientButton("Terminar ronda", Icons.Rounded.Stop, { com.lalocf.cubehost.tools.Arena.stop() }, Modifier.fillMaxWidth(), colors = listOf(Palette.Info, Palette.Bedrock))
                } else GradientButton("Empezar ronda", Icons.Rounded.PlayArrow, {
                    if (state != ServerState.RUNNING) { UiBus.toast("Enciende el servidor primero"); return@GradientButton }
                    CmdRunner.run(
                        listOf(
                            "gamemode survival @a", "effect clear @a", "effect give @a minecraft:instant_health 1 20 true",
                            "effect give @a minecraft:saturation 1 20 true", "xp set @a 0 levels",
                        ) + (if (spread && host.isNotBlank()) listOf("execute at $host run spreadplayers ~ ~ 4 ${(arenaSize / 2).coerceAtLeast(6)} false @a") else emptyList()) +
                            ItemForge.kitCommands("@a", kit, clearFirst = true),
                        silent = true,
                    )
                    countdown()
                    AppScope.launch {
                        delay(3500)
                        com.lalocf.cubehost.tools.Arena.start(elimination, minutes, shrink, prize, arenaSize)
                    }
                }, Modifier.fillMaxWidth(), colors = listOf(Palette.Bad, Palette.Warn))
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    SoftButton("Solo dar el kit", Icons.Rounded.CardGiftcard, { CmdRunner.run(ItemForge.kitCommands("@a", kit, clearFirst = false)) })
                    SoftButton("Cuenta 3, 2, 1", Icons.Rounded.Timer, { countdown() }, tint = Palette.Warn)
                    SoftButton("Fin y limpiar todo", Icons.Rounded.Flag, {
                        com.lalocf.cubehost.tools.Arena.stop(silent = true)
                        CmdRunner.run(
                            listOf(
                                "title @a title ${com.lalocf.cubehost.tools.Texts.component(com.lalocf.cubehost.tools.Texts.endText.value, "aqua")}", "clear @a", "effect clear @a",
                                "effect give @a minecraft:instant_health 1 20 true", "gamemode adventure @a",
                            ),
                        )
                    }, tint = Palette.Info)
                    SoftButton("Crear mi kit", Icons.Rounded.Construction, onForge, tint = Palette.Ok)
                }
            }

            GlassCard(Modifier.enterAnim(1)) {
                CardTitle(Icons.Rounded.Leaderboard, "Marcador", Palette.Warn)
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    SoftButton("Mostrar bajas", Icons.Rounded.EmojiEvents, {
                        CmdRunner.run(
                            listOf(
                                "scoreboard objectives add cubehost_bajas playerKillCount {\"text\":\"⚔ Bajas\",\"color\":\"gold\"}",
                                "scoreboard objectives setdisplay sidebar cubehost_bajas",
                            ),
                        )
                    })
                    SoftButton("Mostrar muertes", Icons.Rounded.Dangerous, {
                        CmdRunner.run(
                            listOf(
                                "scoreboard objectives add cubehost_muertes deathCount {\"text\":\"☠ Muertes\",\"color\":\"red\"}",
                                "scoreboard objectives setdisplay sidebar cubehost_muertes",
                            ),
                        )
                    })
                    SoftButton("Vida bajo el nombre", Icons.Rounded.Favorite, {
                        CmdRunner.run(
                            listOf(
                                "scoreboard objectives add cubehost_vida health {\"text\":\"❤\",\"color\":\"red\"}",
                                "scoreboard objectives setdisplay below_name cubehost_vida",
                                "scoreboard objectives setdisplay list cubehost_vida",
                            ),
                        )
                    })
                    SoftButton("Reiniciar a 0", Icons.Rounded.RestartAlt, {
                        CmdRunner.run(listOf("scoreboard players reset @a cubehost_bajas", "scoreboard players reset @a cubehost_muertes"))
                    }, tint = Palette.Info)
                    SoftButton("Quitar marcador", Icons.Rounded.VisibilityOff, {
                        CmdRunner.run(listOf("scoreboard objectives setdisplay sidebar", "scoreboard objectives setdisplay below_name", "scoreboard objectives setdisplay list"))
                    }, tint = Palette.Bad)
                }
            }

            GlassCard(Modifier.enterAnim(2)) {
                CardTitle(Icons.Rounded.Groups, "Equipos", Palette.Bedrock)
                Text("Reparte a los conectados en dos equipos. Los del mismo equipo no se pueden lastimar.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    SoftButton("Rojo vs Azul", Icons.Rounded.Shuffle, {
                        if (players.size < 2) UiBus.toast("Se necesitan al menos 2 jugadores conectados")
                        else {
                            val shuffled = players.shuffled()
                            CmdRunner.run(
                                listOf(
                                    "team add cubehost_rojo {\"text\":\"Rojo\",\"color\":\"red\"}", "team add cubehost_azul {\"text\":\"Azul\",\"color\":\"blue\"}",
                                    "team modify cubehost_rojo color red", "team modify cubehost_azul color blue",
                                    "team modify cubehost_rojo friendlyFire false", "team modify cubehost_azul friendlyFire false",
                                    "team modify cubehost_rojo prefix {\"text\":\"[R] \",\"color\":\"red\"}", "team modify cubehost_azul prefix {\"text\":\"[A] \",\"color\":\"blue\"}",
                                ) + shuffled.mapIndexed { i, p -> "team join ${if (i % 2 == 0) "cubehost_rojo" else "cubehost_azul"} ${p.name}" },
                            )
                        }
                    })
                    SoftButton("Todos contra todos", Icons.Rounded.PersonOff, {
                        CmdRunner.run(listOf("team remove cubehost_rojo", "team remove cubehost_azul"))
                    }, tint = Palette.Bad)
                }
            }

            GlassCard(Modifier.enterAnim(3)) {
                CardTitle(Icons.Rounded.CropFree, "Arena", Palette.Ok)
                Text("Pon un borde alrededor de un jugador para que nadie escape y lleva a todos ahí.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                Spacer(Modifier.height(8.dp))
                if (players.isEmpty()) Text("No hay jugadores conectados.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    players.forEach { p -> FilterChip(host == p.name, { host = p.name }, label = { Text(p.name) }) }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamaño: $arenaSize bloques", Modifier.weight(1f))
                    listOf(20, 40, 80, 150).forEach { s -> FilterChip(arenaSize == s, { arenaSize = s }, label = { Text("$s") }, modifier = Modifier.padding(start = 4.dp)) }
                }
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    SoftButton("Arena aquí", Icons.Rounded.CropFree, {
                        if (host.isBlank()) UiBus.toast("Elige un jugador") else CmdRunner.run(
                            listOf("execute at $host run worldborder center ~ ~", "worldborder set $arenaSize", "worldborder damage amount 2", "worldborder warning distance 3"),
                        )
                    })
                    SoftButton("Llevar a todos", Icons.Rounded.NearMe, { if (host.isNotBlank()) CmdRunner.run("tp @a $host") })
                    SoftButton("Repartirlos", Icons.Rounded.Shuffle, { if (host.isNotBlank()) CmdRunner.run("execute at $host run spreadplayers ~ ~ 4 ${(arenaSize / 2).coerceAtLeast(6)} false @a") })
                    SoftButton("Muro de cristal", Icons.Rounded.Window, {
                        if (host.isNotBlank()) { val r = (arenaSize / 2).coerceAtMost(40); CmdRunner.run(listOf(
                            "execute at $host run fill ~-$r ~-1 ~-$r ~$r ~6 ~-$r minecraft:glass", "execute at $host run fill ~-$r ~-1 ~$r ~$r ~6 ~$r minecraft:glass",
                            "execute at $host run fill ~-$r ~-1 ~-$r ~-$r ~6 ~$r minecraft:glass", "execute at $host run fill ~$r ~-1 ~-$r ~$r ~6 ~$r minecraft:glass",
                        )) }
                    }, tint = Palette.Info)
                    SoftButton("Reaparecer aquí", Icons.Rounded.Home, { if (host.isNotBlank()) CmdRunner.run("execute at $host run spawnpoint @a ~ ~ ~") })
                    SoftButton("Quitar arena", Icons.Rounded.OpenInFull, { CmdRunner.run("worldborder set 59999968") }, tint = Palette.Bad)
                }
            }

            GlassCard(Modifier.enterAnim(4)) {
                CardTitle(Icons.Rounded.Tune, "Reglas de la pelea", MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                ActionGroup("PvP") {
                    SoftButton("Activar PvP", Icons.Rounded.SportsMma, { CmdRunner.run("gamerule pvp true") }, tint = Palette.Ok)
                    SoftButton("Desactivar PvP", Icons.Rounded.Block, { CmdRunner.run("gamerule pvp false") }, tint = Palette.Bad)
                }
                ActionGroup("Al morir") {
                    SoftButton("Se cae todo", Icons.Rounded.Inventory2, { CmdRunner.run("gamerule ${Mc.rule("keep_inventory", "keepInventory")} false") })
                    SoftButton("Se queda todo", Icons.Rounded.Lock, { CmdRunner.run("gamerule ${Mc.rule("keep_inventory", "keepInventory")} true") })
                    SoftButton("Reaparecer al instante", Icons.Rounded.Bolt, { CmdRunner.run("gamerule ${Mc.rule("immediate_respawn", "doImmediateRespawn")} true") })
                }
                ActionGroup("Más locura") {
                    SoftButton("Todos brillan", Icons.Rounded.Lightbulb, { CmdRunner.run("effect give @a minecraft:glowing infinite 0 true") })
                    SoftButton("Muerte súbita", Icons.Rounded.HeartBroken, {
                        CmdRunner.run(
                            listOf(
                                "title @a title {\"text\":\"MUERTE SÚBITA\",\"color\":\"dark_red\",\"bold\":true}",
                                "effect give @a minecraft:wither 600 1 true",
                            ),
                        )
                    }, tint = Palette.Bad)
                    SoftButton("Lluvia de rayos", Icons.Rounded.Thunderstorm, {
                        CmdRunner.run("execute as @a at @s run summon minecraft:lightning_bolt ~3 ~ ~3")
                    }, tint = Palette.Warn)
                    SoftButton("Revivir y curar a todos", Icons.Rounded.Healing, {
                        CmdRunner.run(listOf("gamemode survival @a", "effect give @a minecraft:instant_health 1 20 true", "effect give @a minecraft:saturation 1 20 true"))
                    }, tint = Palette.Ok)
                }
            }
            MyTextsCard()
            Text(
                "Los niveles altos funcionan en Bedrock y en Java. Si algo no pasa, revisa la Consola: ahí sale la respuesta del servidor.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun MyTextsCard() {
    val T = com.lalocf.cubehost.tools.Texts
    val phrases by T.phrases.collectAsState()
    val start by T.startText.collectAsState()
    val end by T.endText.collectAsState()
    val auto by T.autoOn.collectAsState()
    val minutes by T.autoMinutes.collectAsState()
    var where by remember { mutableStateOf(Texts.Where.TITLE) }
    var editing by remember { mutableStateOf<com.lalocf.cubehost.tools.Texts.Phrase?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editStart by remember { mutableStateOf(false) }
    var editEnd by remember { mutableStateOf(false) }

    GlassCard(Modifier.enterAnim(5)) {
        CardTitle(Icons.Rounded.TextFields, "Mis textos", Palette.Info)
        Text("Toca una frase para mostrarla a todos. Mantén las tuyas aquí para cada partida.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Texts.Where.entries.forEach { w -> FilterChip(where == w, { where = w }, label = { Text(w.label) }) }
        }
        Spacer(Modifier.height(6.dp))
        phrases.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ CmdRunner.run(T.command(p, where)) }, Modifier.weight(1f)) {
                    Text(p.text, Modifier.fillMaxWidth(), color = textColor(p.color))
                }
                IconButton({ editing = p }) { Icon(Icons.Rounded.Edit, "Editar", tint = Palette.TextDim) }
            }
        }
        ActionGroup("") {
            SoftButton("Agregar frase", Icons.Rounded.Add, { adding = true }, tint = Palette.Ok)
            SoftButton("Al empezar: $start", Icons.Rounded.PlayArrow, { editStart = true })
            SoftButton("Al terminar: $end", Icons.Rounded.Flag, { editEnd = true })
        }
        SettingSwitch(
            "Mensajes automáticos", "Manda tus frases al chat, una cada $minutes min, mientras haya jugadores",
            auto, { T.setAuto(it) }, icon = Icons.Rounded.Schedule,
        )
        if (auto) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2, 5, 10, 20, 30).forEach { m ->
                FilterChip(minutes == m, { T.autoMinutes.value = m; T.save(); T.startAuto() }, label = { Text("$m min") })
            }
        }
    }

    if (adding || editing != null) PhraseDialog(editing, onDismiss = { adding = false; editing = null })
    if (editStart) InputDialog("Texto al empezar", "Lo que sale después de 3, 2, 1", initial = start, onConfirm = { T.startText.value = it.ifBlank { "¡A PELEAR!" }; T.save(); editStart = false }, onDismiss = { editStart = false })
    if (editEnd) InputDialog("Texto al terminar", "Lo que sale al terminar la ronda", initial = end, onConfirm = { T.endText.value = it.ifBlank { "¡Fin de la ronda!" }; T.save(); editEnd = false }, onDismiss = { editEnd = false })
}

private fun textColor(c: String) = when (c) {
    "red", "dark_red" -> Palette.Bad
    "gold", "yellow" -> Palette.Warn
    "aqua", "blue" -> Palette.Info
    "green", "dark_green" -> Palette.Ok
    "light_purple", "dark_purple" -> Palette.Bedrock
    else -> Palette.Text
}

@Composable
private fun PhraseDialog(p: com.lalocf.cubehost.tools.Texts.Phrase?, onDismiss: () -> Unit) {
    val T = com.lalocf.cubehost.tools.Texts
    var text by remember { mutableStateOf(p?.text ?: "") }
    var color by remember { mutableStateOf(p?.color ?: "gold") }
    var bold by remember { mutableStateOf(p?.bold ?: true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text(if (p == null) "Nueva frase" else "Editar frase") },
        text = {
            Column {
                OutlinedTextField(text, { text = it.take(80) }, label = { Text("Frase (puedes usar emojis)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ItemForge.COLORS.forEach { (id, n) -> FilterChip(color == id, { color = id }, label = { Text(n) }) }
                }
                SettingSwitch("Negritas", "", bold, { bold = it })
            }
        },
        confirmButton = {
            TextButton({
                if (text.isNotBlank()) T.upsert(com.lalocf.cubehost.tools.Texts.Phrase(p?.id ?: ("f" + System.currentTimeMillis()), text.trim(), color, bold))
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (p != null) TextButton({ T.remove(p.id); onDismiss() }) { Text("Borrar", color = Palette.Bad) }
                TextButton(onDismiss) { Text("Cancelar") }
            }
        },
    )
}
