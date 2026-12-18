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
            ServerManager.send("title @a title {\"text\":\"¡A PELEAR!\",\"color\":\"red\",\"bold\":true}", echo = false)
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
                Spacer(Modifier.height(10.dp))
                GradientButton("Empezar ronda", Icons.Rounded.PlayArrow, {
                    CmdRunner.run(
                        listOf(
                            "gamemode survival @a", "effect clear @a", "effect give @a minecraft:instant_health 1 20 true",
                            "effect give @a minecraft:saturation 1 20 true", "xp set @a 0 levels",
                        ) + ItemForge.kitCommands("@a", kit, clearFirst = true),
                        silent = true,
                    )
                    countdown()
                }, Modifier.fillMaxWidth(), colors = listOf(Palette.Bad, Palette.Warn))
                Spacer(Modifier.height(8.dp))
                ActionGroup("") {
                    SoftButton("Solo dar el kit", Icons.Rounded.CardGiftcard, { CmdRunner.run(ItemForge.kitCommands("@a", kit, clearFirst = false)) })
                    SoftButton("Cuenta 3, 2, 1", Icons.Rounded.Timer, { countdown() }, tint = Palette.Warn)
                    SoftButton("Terminar ronda", Icons.Rounded.Flag, {
                        CmdRunner.run(
                            listOf(
                                "title @a title {\"text\":\"¡Fin de la ronda!\",\"color\":\"aqua\"}", "clear @a", "effect clear @a",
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
            Text(
                "Los niveles altos funcionan en Bedrock y en Java. Si algo no pasa, revisa la Consola: ahí sale la respuesta del servidor.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, fontSize = 11.sp,
            )
        }
    }
}
