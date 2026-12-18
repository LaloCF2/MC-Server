package com.lalocf.cubehost.ui.screens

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
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.Mc
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

private data class QuickRule(val modern: String, val legacy: String, val label: String, val icon: ImageVector)

private val QUICK_RULES = listOf(
    QuickRule("keep_inventory", "keepInventory", "Conservar inventario", Icons.Rounded.Inventory2),
    QuickRule("advance_time", "doDaylightCycle", "Ciclo de día y noche", Icons.Rounded.WbSunny),
    QuickRule("advance_weather", "doWeatherCycle", "Cambios de clima", Icons.Rounded.Cloud),
    QuickRule("mob_griefing", "mobGriefing", "Mobs rompen bloques", Icons.Rounded.Whatshot),
    QuickRule("spawn_mobs", "doMobSpawning", "Aparecen mobs", Icons.Rounded.Pets),
    QuickRule("spawn_phantoms", "doInsomnia", "Aparecen phantoms", Icons.Rounded.Bedtime),
    QuickRule("immediate_respawn", "doImmediateRespawn", "Reaparecer al instante", Icons.Rounded.Replay),
    QuickRule("fall_damage", "fallDamage", "Daño por caída", Icons.Rounded.ArrowDownward),
    QuickRule("show_death_messages", "showDeathMessages", "Mensajes de muerte", Icons.Rounded.ChatBubbleOutline),
)

private val valueRx = Regex("""(?:currently set to|is set to)[:\s]+(\S+)""", RegexOption.IGNORE_CASE)

@Composable
fun WorldControlScreen(nav: Nav, onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val running = state == ServerState.RUNNING
    val rules = remember { mutableStateMapOf<String, Boolean>() }
    var border by remember { mutableFloatStateOf(5000f) }
    var tick by remember { mutableFloatStateOf(20f) }
    var diff by remember { mutableIntStateOf(2) }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        QUICK_RULES.forEach { r ->
            val name = Mc.rule(r.modern, r.legacy)
            val out = ServerManager.sendAndCapture(listOf("gamerule $name"), 500)
            out.firstNotNullOfOrNull { valueRx.find(it)?.groupValues?.get(1) }?.let { rules[r.modern] = it.trim('.').toBoolean() }
        }
        val d = ServerManager.sendAndCapture(listOf("difficulty"), 500).joinToString(" ").lowercase()
        diff = when {
            "peaceful" in d -> 0
            "easy" in d -> 1
            "hard" in d -> 3
            else -> 2
        }
    }

    fun run(vararg c: String) = CmdRunner.run(c.toList())

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Control del mundo", subtitle = if (running) "Los cambios se aplican al momento" else "Enciende el servidor para usarlo", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!running) Text("El servidor está apagado.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)

            GlassCard(Modifier.enterAnim(0)) {
                CardTitle(Icons.Rounded.Schedule, "Hora del día", Palette.Warn)
                ActionGroup("") {
                    SoftButton("Amanecer", Icons.Rounded.WbTwilight, { run("time set 0") }, tint = Palette.Warn)
                    SoftButton("Día", Icons.Rounded.WbSunny, { run("time set day") }, tint = Palette.Warn)
                    SoftButton("Mediodía", Icons.Rounded.LightMode, { run("time set noon") }, tint = Palette.Warn)
                    SoftButton("Atardecer", Icons.Rounded.WbTwilight, { run("time set 12000") }, tint = Palette.Bedrock)
                    SoftButton("Noche", Icons.Rounded.DarkMode, { run("time set night") }, tint = Palette.Info)
                    SoftButton("Medianoche", Icons.Rounded.NightsStay, { run("time set midnight") }, tint = Palette.Info)
                }
            }

            GlassCard(Modifier.enterAnim(1)) {
                CardTitle(Icons.Rounded.Cloud, "Clima", Palette.Info)
                ActionGroup("") {
                    SoftButton("Despejado", Icons.Rounded.WbSunny, { run("weather clear 999999") }, tint = Palette.Ok)
                    SoftButton("Lluvia", Icons.Rounded.WaterDrop, { run("weather rain 6000") }, tint = Palette.Info)
                    SoftButton("Tormenta", Icons.Rounded.Thunderstorm, { run("weather thunder 6000") }, tint = Palette.Bad)
                }
            }

            GlassCard(Modifier.enterAnim(2)) {
                CardTitle(Icons.Rounded.Shield, "Dificultad", Palette.Bad)
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(listOf("Pacífico", "Fácil", "Normal", "Difícil"), diff, {
                    diff = it
                    run("difficulty " + listOf("peaceful", "easy", "normal", "hard")[it])
                })
            }

            GlassCard(Modifier.enterAnim(3)) {
                CardTitle(Icons.Rounded.Rule, "Reglas rápidas", Palette.Ok)
                Text("Toca para activar o desactivar", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                Spacer(Modifier.height(4.dp))
                QUICK_RULES.forEach { r ->
                    val v = rules[r.modern]
                    SettingSwitch(
                        r.label, if (v == null) "Valor desconocido" else null, v ?: false,
                        onChange = {
                            rules[r.modern] = it
                            run("gamerule ${Mc.rule(r.modern, r.legacy)} $it")
                        },
                        icon = r.icon, enabled = running,
                    )
                }
                TextButton(onClick = { nav.push(Route.GameRules) }) { Text("Más reglas del juego") }
            }

            if (Mc.hasTick) {
                GlassCard(Modifier.enterAnim(4)) {
                    CardTitle(Icons.Rounded.Speed, "Velocidad del juego", Palette.Bedrock)
                    SettingSlider(
                        "Ticks por segundo", "${tick.toInt()}${if (tick.toInt() == 20) " (normal)" else ""}",
                        tick, 1f..100f, onChange = { tick = it },
                    )
                    ActionGroup("") {
                        SoftButton("Aplicar", Icons.Rounded.Check, { run("tick rate ${tick.toInt()}") })
                        SoftButton("Normal", Icons.Rounded.Restore, { tick = 20f; run("tick rate 20") }, tint = Palette.Ok)
                        SoftButton("Congelar", Icons.Rounded.AcUnit, { run("tick freeze") }, tint = Palette.Info)
                        SoftButton("Descongelar", Icons.Rounded.PlayArrow, { run("tick unfreeze") }, tint = Palette.Ok)
                        SoftButton("Avanzar 1 s", Icons.Rounded.SkipNext, { run("tick step 20") }, tint = Palette.TextDim)
                    }
                }
            }

            GlassCard(Modifier.enterAnim(5)) {
                CardTitle(Icons.Rounded.CropFree, "Borde del mundo", Palette.Warn)
                SettingSlider(
                    "Tamaño", "${border.toInt()} bloques", border, 100f..30000f, steps = 0,
                    onChange = { border = (it / 100).toInt() * 100f },
                )
                ActionGroup("") {
                    SoftButton("Aplicar", Icons.Rounded.Check, { run("worldborder center 0 0", "worldborder set ${border.toInt()}") })
                    SoftButton("Crecer poco a poco", Icons.Rounded.OpenInFull, { run("worldborder set ${border.toInt()} 60") }, tint = Palette.Ok)
                    SoftButton("Quitar borde", Icons.Rounded.Close, { run("worldborder set 59999968") }, tint = Palette.Bad)
                }
            }

            GlassCard(Modifier.enterAnim(6)) {
                CardTitle(Icons.Rounded.CleaningServices, "Limpieza y rendimiento", Palette.Ok)
                ActionGroup("") {
                    SoftButton("Borrar objetos del suelo", Icons.Rounded.DeleteSweep, { run("kill @e[type=item]") }, tint = Palette.Warn)
                    SoftButton("Borrar orbes y flechas", Icons.Rounded.DeleteOutline, { run("kill @e[type=experience_orb]", "kill @e[type=arrow]") }, tint = Palette.Warn)
                    SoftButton("Guardar mundo", Icons.Rounded.Save, { run("save-all flush") }, tint = Palette.Ok)
                    SoftButton("Ver TPS", Icons.Rounded.Speed, { run("tps") }, tint = Palette.Info)
                    SoftButton("Soltar chunks forzados", Icons.Rounded.GridOff, { run("forceload remove all") }, tint = Palette.TextDim)
                    SoftButton("Pregenerar 1000 bloques", Icons.Rounded.Map, { run("chunky radius 1000", "chunky start") }, tint = Palette.Bedrock)
                }
                Text("Pregenerar necesita el plugin Chunky.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp))
            }

            GlassCard(Modifier.enterAnim(7)) {
                CardTitle(Icons.Rounded.Public, "Más del mundo", Palette.Info)
                ActionGroup("") {
                    SoftButton("Todos los comandos", Icons.Rounded.Terminal, { nav.push(Route.Commands) })
                    SoftButton("Mundos y respaldos", Icons.Rounded.Backup, { nav.push(Route.Worlds) }, tint = Palette.Ok)
                    SoftButton("Convertir Java ⇄ Bedrock", Icons.Rounded.SwapHoriz, { nav.push(Route.Converter) }, tint = Palette.Bedrock)
                    SoftButton("Propiedades", Icons.Rounded.Tune, { nav.push(Route.Properties) }, tint = Palette.TextDim)
                    SoftButton("Semilla", Icons.Rounded.Grass, { run("seed") }, tint = Palette.Ok)
                }
            }
        }
    }
}

@Composable
fun CardTitle(icon: ImageVector, title: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, color, 36.dp)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Suppress("unused")
private fun launchIo(block: suspend () -> Unit) = AppScope.launch { block() }
