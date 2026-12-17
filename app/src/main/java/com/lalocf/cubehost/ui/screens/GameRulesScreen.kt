package com.lalocf.cubehost.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SettingSlider
import com.lalocf.cubehost.ui.components.SettingSwitch
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.InstalledState
import kotlinx.coroutines.launch

/** Regla del juego. Minecraft 1.21.11+ cambió los nombres a snake_case, por eso guardamos ambos. */
private data class Rule(val name: String, val legacy: String, val label: String, val help: String, val default: String, val range: IntRange? = null)

private val RULES = listOf(
    "Jugadores" to listOf(
        Rule("keep_inventory", "keepInventory", "Conservar inventario al morir", "No pierdes tus cosas al morir", "false"),
        Rule("immediate_respawn", "doImmediateRespawn", "Reaparecer al instante", "Sin pantalla de muerte", "false"),
        Rule("natural_health_regeneration", "naturalRegeneration", "Regenerar vida", "La vida sube sola con comida", "true"),
        Rule("fall_damage", "fallDamage", "Daño por caída", "", "true"),
        Rule("show_death_messages", "showDeathMessages", "Mensajes de muerte", "", "true"),
        Rule("players_sleeping_percentage", "playersSleepingPercentage", "Jugadores que deben dormir (%)", "0 = basta con uno", "100", 0..100),
    ),
    "Mundo" to listOf(
        Rule("advance_time", "doDaylightCycle", "Ciclo de día y noche", "Apágalo para que siempre sea la misma hora", "true"),
        Rule("advance_weather", "doWeatherCycle", "Cambios de clima", "", "true"),
        Rule("fire_spread_radius_around_player", "doFireTick", "El fuego se propaga", "", "true"),
        Rule("mob_griefing", "mobGriefing", "Los mobs rompen bloques", "Creepers, Endermen…", "true"),
        Rule("spawn_mobs", "doMobSpawning", "Aparecen mobs", "", "true"),
        Rule("spawn_phantoms", "doInsomnia", "Aparecen phantoms", "Si no duermes varias noches", "true"),
    ),
)

@Composable
fun GameRulesScreen(onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val running = state == ServerState.RUNNING
    val values = remember { mutableStateMapOf<String, String>() }
    val mc = InstalledState.paper.collectAsState().value?.mcVersion ?: ""
    // Versiones 1.x anteriores a 1.21.11 usan los nombres viejos
    val legacy = mc.startsWith("1.") && VersionCmp.compare(mc, "1.21.11") < 0

    fun apply(r: Rule, v: String) {
        values[r.name] = v
        val name = if (legacy) r.legacy else r.name
        AppScope.launch { ServerManager.send("gamerule $name $v") }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Reglas del juego", subtitle = if (running) "Los cambios se aplican al momento" else "Enciende el servidor para cambiarlas", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!running) {
                Text("El servidor está apagado.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
            }
            RULES.forEach { (section, rules) ->
                SectionTitle(section)
                GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    rules.forEach { r ->
                        val v = values[r.name] ?: r.default
                        if (r.range != null) {
                            SettingSlider(
                                r.label, v, (v.toIntOrNull() ?: 100).toFloat(), r.range.first.toFloat()..r.range.last.toFloat(),
                                steps = 19, onChange = { values[r.name] = it.toInt().toString() },
                                onDone = { apply(r, values[r.name] ?: r.default) }, subtitle = r.help.ifEmpty { null },
                            )
                        } else {
                            SettingSwitch(r.label, r.help.ifEmpty { null }, v == "true", { apply(r, it.toString()) }, enabled = running)
                        }
                    }
                }
            }
            Text(
                "Los valores mostrados son los que cambiaste aquí; la consola confirma cada cambio.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
