package com.lalocf.cubehost.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.BackupInfo
import com.lalocf.cubehost.tools.Backups
import com.lalocf.cubehost.tools.Content
import com.lalocf.cubehost.tools.WorldInfo
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

@Composable
fun WorldsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val busy by Backups.busy.collectAsState()
    val settings by Settings.state.collectAsState()
    val state by ServerManager.state.collectAsState()
    val serverOn = ServerManager.isActive
    var reload by remember { mutableIntStateOf(0) }
    var worlds by remember { mutableStateOf<List<WorldInfo>>(emptyList()) }
    var backups by remember { mutableStateOf<List<BackupInfo>>(emptyList()) }
    var active by remember { mutableStateOf(Content.levelName) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var exportFile by remember { mutableStateOf<java.io.File?>(null) }
    var exportWorld by remember { mutableStateOf<WorldInfo?>(null) }
    var importName by remember { mutableStateOf<String?>(null) }
    var askImportName by remember { mutableStateOf(false) }
    var newWorld by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<WorldInfo?>(null) }
    var copying by remember { mutableStateOf<WorldInfo?>(null) }
    var backupDialog by remember { mutableStateOf(false) }

    LaunchedEffect(reload, state) {
        worlds = Backups.worldsWithSize().filter { !it.name.endsWith("_nether") && !it.name.endsWith("_the_end") }
        backups = Backups.list()
        active = Content.levelName
    }

    fun act(ok: String, block: suspend () -> Unit) {
        AppScope.launch {
            try {
                block(); UiBus.toast(ok)
            } catch (e: Exception) {
                UiBus.toast("Error: ${e.message}")
            }
            reload++
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val name = importName
        if (uri != null && name != null) act("Mundo \"$name\" agregado. Toca \"Jugar en este\" para usarlo") { Backups.importWorld(ctx, uri, name) }
        importName = null
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) {
            exportFile?.let { f -> act("Exportado") { Backups.exportTo(ctx, f, uri) } }
            exportWorld?.let { w -> act("Mundo exportado") { Backups.exportWorld(ctx, w, uri) } }
        }
        exportFile = null; exportWorld = null
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Mundos", subtitle = "${worlds.size} mundo(s) · ${backups.size} respaldo(s)", onBack = onBack)
        AnimatedVisibility(busy != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(busy ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp)); ProgressBar(-1f)
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                GlassCard(highlight = Palette.Ok) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.SportsEsports, Palette.Ok)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Se juega en", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                            Text(active, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        if (serverOn) "Para cambiar de mundo, apaga el servidor. Respaldar sí se puede con el servidor encendido."
                        else "Elige abajo en qué mundo jugar. Los demás se quedan guardados.",
                        style = MaterialTheme.typography.bodySmall, color = if (serverOn) Palette.Warn else Palette.TextDim,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientButton("Mundo nuevo", Icons.Rounded.AddCircle, { newWorld = true }, enabled = !serverOn && busy == null)
                        SoftButton("Agregar desde .zip", Icons.Rounded.FileUpload, { askImportName = true }, enabled = busy == null)
                    }
                }
            }

            item { SectionTitle("Tus mundos") }
            if (worlds.isEmpty()) item { EmptyState(Icons.Rounded.Public, "Sin mundos todavía", "Se crea uno la primera vez que inicias el servidor.") }
            items(worlds, key = { "w-" + it.name }) { w ->
                val isActive = w.name == active
                GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp), highlight = if (isActive) Palette.Ok else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Public, if (isActive) Palette.Ok else Palette.Info)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(w.name, style = MaterialTheme.typography.titleSmall)
                                if (isActive) { Spacer(Modifier.width(6.dp)); Pill("En uso", color = Palette.Ok) }
                            }
                            Text("${Fmt.bytes(w.size)} · última vez ${Fmt.date(w.modified)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isActive) GradientButton("Jugar en este", Icons.Rounded.PlayArrow, {
                            runCatching { Content.switchTo(w.name); active = w.name; UiBus.toast("Listo: al encender se juega en \"${w.name}\"") }
                                .onFailure { UiBus.toast(it.message ?: "Error") }
                        }, enabled = !serverOn && busy == null)
                        SoftButton("Respaldar", Icons.Rounded.Archive, { act("Respaldo de ${w.name} creado") { Backups.create(listOf(w.name, "${w.name}_nether", "${w.name}_the_end").filter { java.io.File(w.dir.parentFile, it).exists() }, w.name) } }, enabled = busy == null, tint = Palette.Ok)
                        SoftButton("Exportar", Icons.Rounded.FileDownload, { exportWorld = w; exporter.launch("${w.name}.zip") }, enabled = busy == null, tint = Palette.Info)
                        SoftButton("Copiar", Icons.Rounded.ContentCopy, { copying = w }, enabled = busy == null, tint = Palette.Bedrock)
                        SoftButton("Renombrar", Icons.Rounded.Edit, { renaming = w }, enabled = !serverOn && busy == null)
                        SoftButton("Borrar", Icons.Rounded.DeleteForever, {
                            confirm = "Se borrará \"${w.name}\" para siempre${if (isActive) " y se creará uno nuevo al encender" else ""}. Haz un respaldo antes si lo quieres guardar. ¿Seguro?" to {
                                act("Mundo borrado") { Backups.deleteWorldAll(w.name) }
                            }
                        }, enabled = !serverOn && busy == null, tint = Palette.Bad)
                    }
                }
            }

            item { SectionTitle("Respaldos") }
            item {
                GlassCard {
                    CardTitle(Icons.Rounded.Schedule, "Respaldos automáticos", Palette.Info)
                    Text("Se hacen solos mientras el servidor está encendido.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    Spacer(Modifier.height(6.dp))
                    Text("Cada:", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Apagado", 1 to "1 h", 3 to "3 h", 6 to "6 h", 12 to "12 h", 24 to "1 día").forEach { (h, l) ->
                            FilterChip(settings.autoBackupHours == h, { Settings.update { it.copy(autoBackupHours = h) } }, label = { Text(l) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Guardar como máximo:", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(3, 5, 10, 20, 0).forEach { k ->
                            FilterChip(settings.backupKeep == k, { Settings.update { it.copy(backupKeep = k) } }, label = { Text(if (k == 0) "Todos" else "$k") })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientButton("Respaldar ahora", Icons.Rounded.Archive, { backupDialog = true }, enabled = busy == null && worlds.isNotEmpty())
                        if (settings.backupKeep > 0 && backups.size > settings.backupKeep) SoftButton("Borrar los más viejos", Icons.Rounded.DeleteSweep, {
                            confirm = "Se dejarán solo los ${settings.backupKeep} respaldos más nuevos. ¿Continuar?" to { Backups.pruneKeep(settings.backupKeep); reload++; Unit }
                        }, tint = Palette.Warn)
                    }
                    val total = backups.sumOf { it.size }
                    if (backups.isNotEmpty()) Text("Ocupan ${Fmt.bytes(total)} en total.", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, modifier = Modifier.padding(top = 6.dp))
                }
            }
            if (backups.isEmpty()) item { EmptyState(Icons.Rounded.Inventory2, "Sin respaldos", "Crea uno antes de cambios grandes, como actualizar la versión.") }
            items(backups, key = { "b-" + it.file.name }) { b ->
                GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(if (b.label.contains("automatico")) Icons.Rounded.Schedule else Icons.Rounded.Inventory2, MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.label.ifEmpty { "Respaldo" }.replaceFirstChar { it.uppercase() }.replace("automatico", "Automático"), style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(Fmt.date(b.time), b.worlds.filter { !it.endsWith("_nether") && !it.endsWith("_the_end") }.joinToString().ifEmpty { null }, Fmt.bytes(b.size)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton("Restaurar", Icons.Rounded.Restore, {
                            confirm = "Los mundos de este respaldo (${b.worlds.joinToString()}) reemplazarán a los actuales. Antes se hará un respaldo de lo que hay ahora. ¿Continuar?" to {
                                act("Respaldo restaurado") {
                                    val now = b.worlds.filter { java.io.File(com.lalocf.cubehost.core.AppPaths.serverDir, it).exists() }
                                    if (now.isNotEmpty()) Backups.create(now, "antes de restaurar")
                                    Backups.restore(b)
                                }
                            }
                        }, enabled = !serverOn && busy == null)
                        SoftButton("Exportar", Icons.Rounded.FileDownload, { exportFile = b.file; exporter.launch(b.file.name) }, enabled = busy == null, tint = Palette.Info)
                        SoftButton("Borrar", Icons.Rounded.Delete, { confirm = "¿Borrar este respaldo?" to { Backups.delete(b); reload++; Unit } }, tint = Palette.Bad)
                    }
                }
            }
        }
    }

    confirm?.let { (text, action) ->
        ConfirmDialog("Confirmar", text, confirm = "Sí", danger = true, onConfirm = action, onDismiss = { confirm = null })
    }
    if (askImportName) InputDialog("Agregar mundo", "Nombre para el mundo (sin espacios)", initial = "mundo_" + (worlds.size + 1), extra = {
        Text("Elige un .zip con un mundo de Java. Para uno de Bedrock (.mcworld) usa el Convertidor.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    }, onConfirm = {
        val n = it.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        when {
            n.isEmpty() -> UiBus.toast("Pon un nombre")
            worlds.any { w -> w.name == n } -> UiBus.toast("Ya hay un mundo con ese nombre")
            else -> { importName = n; importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
        }
        askImportName = false
    }, onDismiss = { askImportName = false })
    renaming?.let { w ->
        InputDialog("Renombrar ${w.name}", "Nombre nuevo", initial = w.name, onConfirm = { n ->
            act("Renombrado") { Backups.renameWorld(w.name, n) }; renaming = null
        }, onDismiss = { renaming = null })
    }
    copying?.let { w ->
        InputDialog("Copiar ${w.name}", "Nombre de la copia", initial = w.name + "_copia", onConfirm = { n ->
            act("Copia creada") { Backups.duplicateWorld(w.name, n) }; copying = null
        }, onDismiss = { copying = null })
    }
    if (backupDialog) {
        var label by remember { mutableStateOf("") }
        var all by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { backupDialog = false },
            containerColor = Palette.CardHi,
            title = { Text("Respaldar ahora") },
            text = {
                Column {
                    OutlinedTextField(label, { label = it.take(40) }, label = { Text("Nombre (opcional)") }, placeholder = { Text("Ej. antes de la pelea") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SettingSwitch("Todos los mundos", if (all) "${worlds.size} mundos" else "Solo \"$active\"", all, { all = it })
                }
            },
            confirmButton = {
                TextButton({
                    val names = Backups.worlds().map { it.name }.filter { n -> all || n == active || n == "${active}_nether" || n == "${active}_the_end" }
                    if (names.isEmpty()) UiBus.toast("No hay mundo que respaldar")
                    else act("Respaldo creado") {
                        Backups.create(names, label.ifBlank { null })
                        if (settings.backupKeep > 0) Backups.pruneKeep(settings.backupKeep)
                    }
                    backupDialog = false
                }) { Text("Respaldar") }
            },
            dismissButton = { TextButton({ backupDialog = false }) { Text("Cancelar") } },
        )
    }
    if (newWorld) {
        var name by remember { mutableStateOf("mundo_" + (worlds.size + 1)) }
        var seed by remember { mutableStateOf("") }
        var packs by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { newWorld = false },
            containerColor = Palette.CardHi,
            title = { Text("Mundo nuevo") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(32) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(seed, { seed = it.take(40) }, label = { Text("Semilla (vacío = al azar)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    SettingSwitch("Con los terrenos del mundo actual", "Copia sus datapacks (Terralith, etc.)", packs, { packs = it })
                    Text("Se crea al encender el servidor. Tu mundo actual se queda guardado.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            },
            confirmButton = {
                TextButton({
                    runCatching { UiBus.toast(Content.createWorld(name, seed, packs)) }.onFailure { UiBus.toast(it.message ?: "Error") }
                    newWorld = false; reload++
                }) { Text("Crear") }
            },
            dismissButton = { TextButton({ newWorld = false }) { Text("Cancelar") } },
        )
    }
}
