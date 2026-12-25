package com.lalocf.cubehost.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.CmdDef
import com.lalocf.cubehost.tools.CmdParam
import com.lalocf.cubehost.tools.ParamKind
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

/** Ejecuta comandos en el servidor y muestra la respuesta en un aviso. */
object CmdRunner {
    val history = mutableListOf<String>()

    fun run(lines: List<String>, silent: Boolean = false, onResult: (List<String>) -> Unit = {}) {
        if (lines.isEmpty()) return
        if (ServerManager.state.value != ServerState.RUNNING) {
            UiBus.toast("Enciende el servidor para usar comandos")
            return
        }
        lines.forEach { l -> history.remove(l); history.add(0, l) }
        while (history.size > 40) history.removeAt(history.size - 1)
        AppScope.launch {
            val out = ServerManager.sendAndCapture(lines)
            onResult(out)
            if (!silent) UiBus.toast(out.lastOrNull { it.length > 2 }?.take(160) ?: "Hecho: /${lines.first()}")
        }
    }

    fun run(command: String, silent: Boolean = false) = run(listOf(command.trim().removePrefix("/")), silent)
}

@Composable
fun CommandDialog(def: CmdDef, preset: Map<String, String> = emptyMap(), onDismiss: () -> Unit) {
    val values = remember { mutableStateMapOf<String, String>().apply { def.params.forEach { put(it.key, preset[it.key] ?: it.default) } } }
    var confirmDanger by remember { mutableStateOf(false) }
    val preview = def.preview(values)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text(def.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (def.desc.isNotEmpty()) {
                    Text(def.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    Spacer(Modifier.height(10.dp))
                }
                def.params.filter { it.key !in preset.keys || it.kind != ParamKind.PLAYER }.forEach { p ->
                    ParamField(p, values[p.key] ?: "") { values[p.key] = it }
                    Spacer(Modifier.height(10.dp))
                }
                Text("Se ejecutará:", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                Spacer(Modifier.height(4.dp))
                Text(
                    preview,
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Palette.Text,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Terminal)
                        .padding(10.dp).horizontalScroll(rememberScrollState()),
                )
                if (def.needs != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("Necesita el plugin ${def.needs} (Plugins → Explorar)", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (def.danger && !confirmDanger) confirmDanger = true
                else {
                    CmdRunner.run(def.build(values)); onDismiss()
                }
            }) {
                Text(
                    if (def.danger && !confirmDanger) "Ejecutar" else if (def.danger) "Sí, ejecutar" else "Ejecutar",
                    fontWeight = FontWeight.Bold, color = if (def.danger) Palette.Bad else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ParamField(p: CmdParam, value: String, onChange: (String) -> Unit) {
    val players by ServerManager.players.collectAsState()
    when (p.kind) {
        ParamKind.PLAYER, ParamKind.TARGET -> {
            val opts = (if (p.kind == ParamKind.TARGET) listOf("@a", "@p", "@r") else emptyList()) + players.map { it.name }
            Column {
                OutlinedTextField(value, onChange, label = { Text(p.label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (opts.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        opts.forEach { o ->
                            SoftChip(
                                selected = value == o, onClick = { onChange(o) },
                                label = { Text(targetLabel(o)) },
                            )
                        }
                    }
                } else {
                    Text("No hay jugadores conectados: escribe el nombre", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            }
        }
        ParamKind.NUMBER -> OutlinedTextField(
            value, { v -> onChange(v.filter { it.isDigit() || it == '.' || it == '-' || it == '~' }) },
            label = { Text(p.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        ParamKind.TEXT -> OutlinedTextField(value, onChange, label = { Text(p.label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        ParamKind.CHOICE -> ChoiceField(p.label, value, p.options, onChange)
    }
}

private fun targetLabel(o: String) = when (o) {
    "@a" -> "Todos"
    "@p" -> "El más cercano"
    "@r" -> "Al azar"
    else -> o
}

/** Lista desplegable con búsqueda (se puede escribir para filtrar o poner otro valor). */
@Composable
fun ChoiceField(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf(false) }
    val filtered = if (!typed || value.isBlank()) options else options.filter { it.contains(value.trim(), true) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value, { onChange(it); typed = true; open = true },
            label = { Text(label) }, singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = open && filtered.isNotEmpty(), onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 300.dp)) {
            filtered.take(80).forEach { o ->
                DropdownMenuItem(text = { Text(o.replace('_', ' ')) }, onClick = { onChange(o); typed = false; open = false })
            }
        }
    }
}

/** Grupo de acciones: los [SoftButton] de adentro se dibujan como cuadros con icono, en cuadrícula pareja. */
@Composable
fun ActionGroup(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = if (title.isEmpty()) 10.dp else 14.dp)) {
        if (title.isNotEmpty()) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
        TileGrid { CompositionLocalProvider(LocalTiles provides true, content = content) }
    }
}
