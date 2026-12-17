package com.lalocf.cubehost.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.BackupInfo
import com.lalocf.cubehost.tools.Backups
import com.lalocf.cubehost.tools.WorldInfo
import com.lalocf.cubehost.ui.components.ConfirmDialog
import com.lalocf.cubehost.ui.components.EmptyState
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.ProgressBar
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

@Composable
fun WorldsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by Backups.busy.collectAsState()
    val serverOn = ServerManager.isActive
    var reload by remember { mutableIntStateOf(0) }
    var worlds by remember { mutableStateOf<List<WorldInfo>>(emptyList()) }
    var backups by remember { mutableStateOf<List<BackupInfo>>(emptyList()) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var exportFile by remember { mutableStateOf<java.io.File?>(null) }
    var exportWorld by remember { mutableStateOf<WorldInfo?>(null) }

    LaunchedEffect(reload) {
        worlds = Backups.worldsWithSize()
        backups = Backups.list()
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

    val levelName = remember { PropertiesFile()["level-name"] ?: "world" }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) act("Mundo importado como \"$levelName\"") { Backups.importWorld(ctx, uri, levelName) }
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton("Respaldar todo", Icons.Rounded.Archive, {
                        if (worlds.isEmpty()) UiBus.toast("Aún no hay mundos") else act("Respaldo creado") { Backups.create(worlds.map { it.name }) }
                    }, enabled = busy == null)
                    SoftButton("Importar mundo (.zip)", Icons.Rounded.FileUpload, { importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, enabled = !serverOn && busy == null)
                }
                if (serverOn) {
                    Spacer(Modifier.height(6.dp))
                    Text("Puedes respaldar con el servidor encendido. Para restaurar, importar o borrar, apágalo.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                }
            }
            item { SectionTitle("Mundos") }
            if (worlds.isEmpty()) item { EmptyState(Icons.Rounded.Public, "Sin mundos todavía", "Se crean la primera vez que inicias el servidor.") }
            items(worlds, key = { "w-" + it.name }) { w ->
                GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(
                            when {
                                w.name.endsWith("_nether") -> Icons.Rounded.Whatshot
                                w.name.endsWith("_the_end") -> Icons.Rounded.AutoAwesome
                                else -> Icons.Rounded.Public
                            },
                            when {
                                w.name.endsWith("_nether") -> Palette.Bad
                                w.name.endsWith("_the_end") -> Color2.End
                                else -> Palette.Ok
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(w.name, style = MaterialTheme.typography.titleSmall)
                            Text("${w.kind} · ${Fmt.bytes(w.size)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton("Exportar", Icons.Rounded.FileDownload, {
                            exportWorld = w; exporter.launch("${w.name}.zip")
                        }, enabled = busy == null)
                        SoftButton("Borrar", Icons.Rounded.DeleteForever, {
                            confirm = "Se borrará \"${w.name}\" para siempre y se generará uno nuevo al iniciar. ¿Seguro?" to {
                                act("Mundo borrado") { Backups.deleteWorld(w) }
                            }
                        }, enabled = !serverOn && busy == null, tint = Palette.Bad)
                    }
                }
            }
            item { SectionTitle("Respaldos") }
            if (backups.isEmpty()) item { EmptyState(Icons.Rounded.Inventory2, "Sin respaldos", "Crea uno antes de cambios grandes como actualizar la versión.") }
            items(backups, key = { "b-" + it.file.name }) { b ->
                GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Inventory2, MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Fmt.date(b.time), style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(b.label.ifEmpty { null }, b.worlds.joinToString().ifEmpty { null }, Fmt.bytes(b.size)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton("Restaurar", Icons.Rounded.Restore, {
                            confirm = "Los mundos actuales se reemplazarán por los de este respaldo. ¿Continuar?" to {
                                act("Respaldo restaurado") { Backups.restore(b) }
                            }
                        }, enabled = !serverOn && busy == null)
                        SoftButton("", Icons.Rounded.FileDownload, { exportFile = b.file; exporter.launch(b.file.name) }, enabled = busy == null, tint = Palette.Info)
                        SoftButton("", Icons.Rounded.Delete, {
                            confirm = "¿Borrar este respaldo?" to { Backups.delete(b); reload++; Unit }
                        }, tint = Palette.Bad)
                    }
                }
            }
        }
    }

    confirm?.let { (text, action) ->
        ConfirmDialog("Confirmar", text, confirm = "Sí", danger = true, onConfirm = action, onDismiss = { confirm = null })
    }
}

private object Color2 {
    val End = androidx.compose.ui.graphics.Color(0xFFC084FC)
}
