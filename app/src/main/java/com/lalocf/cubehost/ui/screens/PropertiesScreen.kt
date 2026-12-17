package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SegmentedTabs
import com.lalocf.cubehost.ui.components.SettingSlider
import com.lalocf.cubehost.ui.components.SettingSwitch
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.theme.Palette

sealed class PropField(val key: String, val label: String, val help: String? = null) {
    class TextF(key: String, label: String, help: String? = null) : PropField(key, label, help)
    class BoolF(key: String, label: String, help: String? = null) : PropField(key, label, help)
    class IntF(key: String, label: String, val min: Int, val max: Int, help: String? = null) : PropField(key, label, help)
    class ChoiceF(key: String, label: String, val options: List<Pair<String, String>>, help: String? = null) : PropField(key, label, help)
}

private val SECTIONS: List<Pair<String, List<PropField>>> = listOf(
    "General" to listOf(
        PropField.TextF("motd", "Mensaje del servidor (MOTD)", "Lo que ven en la lista de servidores"),
        PropField.IntF("max-players", "Jugadores máximos", 1, 50),
        PropField.BoolF("online-mode", "Modo online (cuentas oficiales)", "Desactívalo solo si tus amigos de Java no tienen cuenta original"),
        PropField.BoolF("white-list", "Lista blanca", "Solo pueden entrar los jugadores permitidos"),
        PropField.BoolF("enforce-whitelist", "Expulsar a quien no esté en la lista"),
        PropField.BoolF("hide-online-players", "Ocultar jugadores en la lista"),
    ),
    "Jugabilidad" to listOf(
        PropField.ChoiceF("gamemode", "Modo de juego", listOf("survival" to "Supervivencia", "creative" to "Creativo", "adventure" to "Aventura", "spectator" to "Espectador")),
        PropField.ChoiceF("difficulty", "Dificultad", listOf("peaceful" to "Pacífico", "easy" to "Fácil", "normal" to "Normal", "hard" to "Difícil")),
        PropField.BoolF("hardcore", "Extremo (hardcore)", "Si mueres, quedas como espectador"),
        PropField.BoolF("pvp", "PvP (pelear entre jugadores)"),
        PropField.BoolF("allow-flight", "Permitir volar", "Evita expulsiones falsas con plugins de vuelo"),
        PropField.BoolF("force-gamemode", "Forzar modo de juego al entrar"),
        PropField.BoolF("enable-command-block", "Bloques de comandos"),
        PropField.IntF("spawn-protection", "Protección del spawn (bloques)", 0, 64),
        PropField.IntF("player-idle-timeout", "Expulsar inactivos (minutos, 0 = nunca)", 0, 120),
    ),
    "Mundo" to listOf(
        PropField.TextF("level-name", "Nombre de la carpeta del mundo"),
        PropField.TextF("level-seed", "Semilla", "Vacío = aleatoria. Solo afecta mundos nuevos"),
        PropField.ChoiceF("level-type", "Tipo de mundo", listOf("minecraft:normal" to "Normal", "minecraft:flat" to "Plano", "minecraft:large_biomes" to "Biomas grandes", "minecraft:amplified" to "Amplificado")),
        PropField.BoolF("generate-structures", "Generar estructuras (aldeas, templos…)"),
        PropField.BoolF("allow-nether", "Permitir el Nether"),
        PropField.IntF("max-world-size", "Tamaño máximo del mundo (radio)", 1000, 29999984),
    ),
    "Rendimiento" to listOf(
        PropField.IntF("view-distance", "Distancia de visión (chunks)", 2, 32, "Lo que más afecta al rendimiento. 4–8 en teléfono"),
        PropField.IntF("simulation-distance", "Distancia de simulación", 2, 32, "Hasta dónde se mueven mobs y crecen cultivos"),
        PropField.IntF("network-compression-threshold", "Compresión de red", -1, 1024),
        PropField.BoolF("sync-chunk-writes", "Escritura segura de chunks", "Desactivar acelera, pero es más riesgoso si se apaga de golpe"),
    ),
    "Red" to listOf(
        PropField.IntF("server-port", "Puerto Java", 1024, 65535),
        PropField.BoolF("enable-status", "Mostrar el servidor en la lista"),
        PropField.BoolF("enforce-secure-profile", "Perfil seguro (chat firmado)", "Desactivado ayuda a que Bedrock chatee sin problemas"),
        PropField.TextF("resource-pack", "Paquete de recursos (URL)"),
        PropField.BoolF("require-resource-pack", "Obligar paquete de recursos"),
    ),
)

@Composable
fun PropertiesScreen(onBack: () -> Unit) {
    val file = remember { PropertiesFile() }
    val values = remember { mutableStateMapOf<String, String>().apply { file.entries().forEach { (k, v) -> put(k, v) } } }
    var dirty by remember { mutableStateOf(false) }
    var section by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("") }

    fun set(k: String, v: String) {
        values[k] = v; dirty = true
    }

    fun preset(vd: Int, sd: Int, players: Int) {
        set("view-distance", vd.toString()); set("simulation-distance", sd.toString()); set("max-players", players.toString())
        UiBus.toast("Preset aplicado, no olvides guardar")
    }

    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Propiedades", subtitle = if (file.exists) "server.properties" else "Se crearán al primer arranque", onBack = onBack)
            SegmentedTabs(listOf("Fácil", "Todas"), section, { section = it }, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            if (section == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        SectionTitle("Ajuste rápido para teléfono")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftButton("Ahorro", Icons.Rounded.BatterySaver, { preset(4, 3, 5) }, tint = Palette.Ok)
                            SoftButton("Equilibrado", Icons.Rounded.Balance, { preset(6, 4, 8) }, tint = Palette.Info)
                            SoftButton("Potente", Icons.Rounded.Bolt, { preset(10, 6, 12) }, tint = Palette.Warn)
                        }
                    }
                    SECTIONS.forEach { (title, fields) ->
                        item(key = "t-$title") { SectionTitle(title) }
                        item(key = "c-$title") {
                            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                                fields.forEach { f -> FieldEditor(f, values[f.key]) { set(f.key, it) } }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(
                        filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Filtrar propiedades") },
                        shape = RoundedCornerShape(14.dp),
                    )
                }
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(values.keys.sorted().filter { filter.isBlank() || it.contains(filter, true) }, key = { it }) { k ->
                        OutlinedTextField(
                            values[k] ?: "", { set(k, it) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(k) }, shape = RoundedCornerShape(14.dp),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            dirty, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    values.forEach { (k, v) -> file[k] = v }
                    file.save()
                    dirty = false
                    UiBus.toast(if (ServerManager.isActive) "Guardado. Reinicia el servidor para aplicar." else "Guardado")
                },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = Palette.OnAccent,
                icon = { Icon(Icons.Rounded.Save, null) }, text = { Text("Guardar") },
            )
        }
    }
}

@Composable
private fun FieldEditor(f: PropField, value: String?, onChange: (String) -> Unit) {
    when (f) {
        is PropField.BoolF -> SettingSwitch(f.label, f.help, (value ?: "false") == "true", { onChange(it.toString()) })
        is PropField.IntF -> {
            val v = value?.toIntOrNull() ?: f.min
            if (f.max - f.min <= 128) {
                SettingSlider(
                    f.label, v.toString(), v.toFloat().coerceIn(f.min.toFloat(), f.max.toFloat()), f.min.toFloat()..f.max.toFloat(),
                    steps = (f.max - f.min - 1).coerceAtLeast(0), onChange = { onChange(it.toInt().toString()) }, subtitle = f.help,
                )
            } else {
                OutlinedTextField(
                    value ?: "", { s -> onChange(s.filter { it.isDigit() || it == '-' }) }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    label = { Text(f.label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                    supportingText = helpText(f.help),
                )
            }
        }
        is PropField.TextF -> OutlinedTextField(
            value ?: "", onChange, Modifier.fillMaxWidth().padding(vertical = 6.dp),
            label = { Text(f.label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            supportingText = helpText(f.help),
        )
        is PropField.ChoiceF -> Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
            Text(f.label, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                f.options.forEach { (k, l) ->
                    FilterChip(
                        selected = value == k, onClick = { onChange(k) }, label = { Text(l) },
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }
    }
}

private fun helpText(h: String?): (@Composable () -> Unit)? {
    if (h == null) return null
    return { Text(h) }
}
