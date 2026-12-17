package com.lalocf.cubehost.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.components.ConfirmDialog
import com.lalocf.cubehost.ui.components.EmptyState
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.ProgressBar
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SegmentedTabs
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.InstalledState
import com.lalocf.cubehost.updates.ModrinthHit
import com.lalocf.cubehost.updates.ModrinthSource
import com.lalocf.cubehost.updates.PluginDef
import com.lalocf.cubehost.updates.TaskState
import com.lalocf.cubehost.updates.UpdateEntry
import com.lalocf.cubehost.updates.UpdateKind
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class JarFile(val file: File, val enabled: Boolean) {
    val baseName get() = file.name.removeSuffix(".disabled")
}

private fun listJars(): List<JarFile> =
    AppPaths.pluginsDir.listFiles { f -> f.isFile && (f.name.endsWith(".jar") || f.name.endsWith(".jar.disabled")) }
        ?.map { JarFile(it, it.name.endsWith(".jar")) }
        ?.sortedBy { it.baseName.lowercase() } ?: emptyList()

@Composable
fun PluginsScreen(nav: Nav) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Plugins", subtitle = "Paper, Geyser, Floodgate y más")
        SegmentedTabs(listOf("Instalados", "Actualizaciones", "Explorar"), nav.pluginsSection, { nav.pluginsSection = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(10.dp))
        AnimatedContent(nav.pluginsSection, label = "plugTab", modifier = Modifier.weight(1f)) { t ->
            when (t) {
                0 -> InstalledTab()
                1 -> UpdatesTab()
                else -> ExploreTab()
            }
        }
    }
}

@Composable
private fun TaskIndicator(task: TaskState?) {
    when (task) {
        is TaskState.Downloading -> Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            ProgressBar(task.progress)
            Spacer(Modifier.height(4.dp))
            Text(
                if (task.progress >= 0) "Descargando ${(task.progress * 100).toInt()}%" else "Descargando…",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TaskState.Installing -> Text("Instalando…", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
        TaskState.PendingRestart -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Schedule, null, tint = Palette.Warn, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Se aplicará al reiniciar el servidor", style = MaterialTheme.typography.labelSmall, color = Palette.Warn)
        }
        is TaskState.Failed -> Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = Palette.Bad, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(task.message, style = MaterialTheme.typography.labelSmall, color = Palette.Bad)
        }
        else -> {}
    }
}

@Composable
private fun InstalledTab() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed by InstalledState.plugins.collectAsState()
    val paper by InstalledState.paper.collectAsState()
    val state by ServerManager.state.collectAsState()
    var jars by remember { mutableStateOf(listJars()) }
    var toDelete by remember { mutableStateOf<JarFile?>(null) }
    fun reload() {
        jars = listJars()
    }
    LaunchedEffect(installed) { reload() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) AppScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    var name = "plugin.jar"
                    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) name = c.getString(idx)
                    }
                    if (!name.endsWith(".jar")) name += ".jar"
                    AppPaths.pluginsDir.mkdirs()
                    ctx.contentResolver.openInputStream(uri)?.use { ins -> File(AppPaths.pluginsDir, name).outputStream().use { ins.copyTo(it) } }
                }
                reload()
                UiBus.toast("Plugin agregado. Reinicia el servidor para cargarlo.")
            } catch (e: Exception) {
                UiBus.toast("No se pudo copiar: ${e.message}")
            }
        }
    }
    val managedByFile = installed.values.associateBy { it.file }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            GlassCard(Modifier.fillMaxWidth(), highlight = MaterialTheme.colorScheme.primary) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Layers, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Paper (núcleo)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            paper?.versionLabel ?: if (AppPaths.paperJar.exists()) "Instalado manualmente" else "No instalado",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Pill("Servidor", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Plugins (${jars.size})", Modifier.weight(1f))
                SoftButton("Añadir .jar", Icons.Rounded.Add, { picker.launch(arrayOf("*/*")) })
            }
            if (state == ServerState.RUNNING) {
                Text("Los cambios se aplican al reiniciar el servidor.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
            }
        }
        if (jars.isEmpty()) item { EmptyState(Icons.Rounded.Extension, "Sin plugins", "Instala Geyser y Floodgate desde la pestaña Explorar.") }
        items(jars, key = { it.file.name }) { j ->
            val managed = managedByFile[j.baseName]
            GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PluginIcon(managed?.iconUrl, if (j.enabled) MaterialTheme.colorScheme.primary else Palette.TextDim)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(managed?.name ?: j.baseName.removeSuffix(".jar"), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (managed?.versionLabel?.let { "v$it · " } ?: "") + Fmt.bytes(j.file.length()) +
                                if (managed != null) " · se actualiza solo" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        j.enabled,
                        { on ->
                            val target = File(j.file.parentFile, if (on) j.baseName else j.baseName + ".disabled")
                            if (j.file.renameTo(target)) reload()
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = Palette.OnAccent),
                    )
                    IconButton(onClick = { toDelete = j }) { Icon(Icons.Rounded.Delete, "Borrar", tint = Palette.Bad.copy(alpha = 0.8f)) }
                }
            }
        }
    }

    toDelete?.let { j ->
        ConfirmDialog(
            "¿Borrar ${j.baseName}?", "Se eliminará el archivo del plugin. Su carpeta de configuración se queda por si lo vuelves a instalar.",
            confirm = "Borrar", danger = true,
            onConfirm = {
                j.file.delete()
                installed.values.firstOrNull { it.file == j.baseName }?.let { InstalledState.removePlugin(it.id) }
                reload()
            },
            onDismiss = { toDelete = null },
        )
    }
}

@Composable
private fun PluginIcon(url: String?, tint: Color, fallback: ImageVector = Icons.Rounded.Extension) {
    if (url != null) {
        AsyncImage(url, null, Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Palette.CardHi))
    } else IconBadge(fallback, tint)
}

@Composable
private fun UpdatesTab() {
    val scope = rememberCoroutineScope()
    val entries by UpdateRepository.entries.collectAsState()
    val tasks by UpdateRepository.tasks.collectAsState()
    val checking by UpdateRepository.checking.collectAsState()
    val pending by UpdateRepository.pendingIds.collectAsState()
    val newerMc by UpdateRepository.newerMinecraft.collectAsState()
    val settings by Settings.state.collectAsState()
    val state by ServerManager.state.collectAsState()
    var confirmMc by remember { mutableStateOf(false) }
    var confirmJava by remember { mutableStateOf<UpdateEntry?>(null) }

    fun check() = AppScope.launch {
        try {
            UpdateRepository.checkAll()
        } catch (e: Exception) {
            UiBus.toast("No se pudo revisar: ${e.message}")
        }
    }
    val available = entries.count { it.hasUpdate && it.kind != UpdateKind.RUNTIME }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.SystemUpdate, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                checking -> "Buscando actualizaciones…"
                                available > 0 -> "$available actualización(es) disponible(s)"
                                else -> "Todo está al día"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Última revisión: ${Fmt.ago(settings.lastUpdateCheck)}" +
                                if (settings.autoDownloadUpdates) " · descarga automática" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (checking) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = { check() }) { Icon(Icons.Rounded.Refresh, "Revisar") }
                }
                AnimatedVisibility(available > 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    GradientButton(
                        "Actualizar todo", Icons.Rounded.Download,
                        { AppScope.launch { UpdateRepository.updateAll() } },
                        Modifier.fillMaxWidth().padding(top = 14.dp),
                    )
                }
                AnimatedVisibility(pending.isNotEmpty() && state == ServerState.RUNNING) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${pending.size} lista(s) para aplicar", style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.weight(1f))
                        SoftButton("Reiniciar ahora", Icons.Rounded.RestartAlt, { ServerManager.restart() }, tint = Palette.Warn)
                    }
                }
            }
        }
        newerMc?.let { n ->
            item {
                GlassCard(Modifier.fillMaxWidth(), highlight = Palette.Info) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.NewReleases, Palette.Info)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Minecraft ${n.mcVersion} disponible", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Los jugadores de Bedrock con la app actualizada necesitan la versión nueva.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SoftButton("Actualizar a ${n.mcVersion}", Icons.Rounded.CloudDownload, { confirmMc = true }, tint = Palette.Info)
                    TaskIndicator(tasks["paper"])
                }
            }
        }
        if (entries.isEmpty() && !checking) {
            item { EmptyState(Icons.Rounded.SystemUpdate, "Sin información", "Toca el botón de actualizar para revisar.") }
        }
        items(entries, key = { it.id }) { e ->
            val task = tasks[e.id]
            val isPending = e.id in pending
            GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp), highlight = if (e.hasUpdate) Palette.Warn else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        when (e.kind) {
                            UpdateKind.PAPER -> Icons.Rounded.Layers
                            UpdateKind.RUNTIME -> Icons.Rounded.Coffee
                            UpdateKind.PLUGIN -> Icons.Rounded.Extension
                            UpdateKind.NATIVE -> Icons.Rounded.SystemUpdate
                        },
                        when {
                            e.error != null -> Palette.Bad
                            e.hasUpdate -> Palette.Warn
                            else -> Palette.Ok
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.titleSmall)
                        val line = when {
                            e.error != null -> "No se pudo revisar: ${e.error}"
                            e.hasUpdate -> "${e.current ?: "no instalado"} → ${e.remote?.versionLabel}"
                            else -> e.current ?: e.remote?.versionLabel ?: ""
                        }
                        Text(
                            line, style = MaterialTheme.typography.bodySmall,
                            color = if (e.error != null) Palette.Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    when {
                        task is TaskState.Downloading || task == TaskState.Installing -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        isPending -> Icon(Icons.Rounded.Schedule, null, tint = Palette.Warn)
                        e.hasUpdate && e.remote != null -> SoftButton("Actualizar", null, {
                            if (e.kind == UpdateKind.RUNTIME) confirmJava = e
                            else AppScope.launch { UpdateRepository.install(e.remote, e.kind) }
                        }, tint = Palette.Warn)
                        e.error == null -> Icon(Icons.Rounded.CheckCircle, "Al día", tint = Palette.Ok)
                    }
                }
                TaskIndicator(task)
                if (e.hasUpdate && !e.remote?.changelog.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(e.remote?.changelog ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (confirmMc) newerMc?.let { n ->
        ConfirmDialog(
            "Actualizar a Minecraft ${n.mcVersion}",
            "Los mundos se convierten a la versión nueva y no se pueden regresar. " +
                (if (settings.backupBeforeUpgrade) "Se hará un respaldo automático antes. " else "Te recomendamos hacer un respaldo antes. ") +
                "Algunos plugins podrían necesitar actualizarse también.",
            confirm = "Actualizar",
            onConfirm = { AppScope.launch { UpdateRepository.switchMinecraft(n.mcVersion ?: return@launch) } },
            onDismiss = { confirmMc = false },
        )
    }
    confirmJava?.let { e ->
        ConfirmDialog(
            "Actualizar Java", "Se descargará e instalará Java ${e.remote?.versionLabel}. El servidor debe estar apagado.",
            confirm = "Actualizar",
            onConfirm = { e.remote?.let { r -> AppScope.launch { UpdateRepository.install(r, UpdateKind.RUNTIME) } } },
            onDismiss = { confirmJava = null },
        )
    }
}

@Composable
private fun ExploreTab() {
    val scope = rememberCoroutineScope()
    val tasks by UpdateRepository.tasks.collectAsState()
    val installed by InstalledState.plugins.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ModrinthHit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableIntStateOf(0) }

    fun search() {
        loading = true; error = null
        AppScope.launch {
            try {
                results = ModrinthSource.search(query.trim())
            } catch (e: Exception) {
                error = e.message
            }
            loading = false; searched++
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Buscar plugins en Modrinth") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else if (query.isNotEmpty()) IconButton(onClick = { query = ""; results = emptyList(); searched = 0 }) { Icon(Icons.Rounded.Close, null) }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                shape = RoundedCornerShape(16.dp),
            )
            error?.let { Text(it, color = Palette.Bad, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
        }
        if (searched == 0) {
            item { SectionTitle("Esenciales para Bedrock") }
            items(Catalog.core, key = { "c-" + it.id }) { def -> CatalogCard(def, installed.containsKey(def.id), tasks[def.id]) { AppScope.launch { UpdateRepository.installPlugin(def) } } }
            item { SectionTitle("Populares y útiles en teléfono") }
            items(Catalog.popular, key = { "p-" + it.id }) { def -> CatalogCard(def, installed.containsKey(def.id), tasks[def.id]) { AppScope.launch { UpdateRepository.installPlugin(def) } } }
        } else {
            if (results.isEmpty() && !loading) item { EmptyState(Icons.Rounded.Search, "Sin resultados", "Prueba con otras palabras (en inglés funciona mejor).") }
            items(results, key = { it.projectId }) { hit ->
                val id = hit.slug.ifEmpty { hit.projectId }
                val isInstalled = installed.containsKey(id) || installed.values.any { it.projectId == hit.projectId }
                GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        PluginIcon(hit.iconUrl, MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(hit.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "por ${hit.author} · ${compact(hit.downloads)} descargas",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(hit.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        InstallButton(isInstalled, tasks[id]) { AppScope.launch { UpdateRepository.installModrinth(hit) } }
                    }
                    TaskIndicator(tasks[id])
                }
            }
        }
    }
}

private fun compact(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(java.util.Locale.US, "%.0fK", n / 1_000.0)
    else -> n.toString()
}

@Composable
private fun InstallButton(installed: Boolean, task: TaskState?, onInstall: () -> Unit) {
    Box(Modifier.size(width = 92.dp, height = 40.dp), contentAlignment = Alignment.Center) {
        when {
            task is TaskState.Downloading || task == TaskState.Installing -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            installed || task == TaskState.Done || task == TaskState.PendingRestart -> Pill("Instalado", Icons.Rounded.CheckCircle, Palette.Ok)
            else -> SoftButton("Instalar", Icons.Rounded.Download, onInstall)
        }
    }
}

@Composable
private fun CatalogCard(def: PluginDef, installed: Boolean, task: TaskState?, onInstall: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Extension, if (def.recommended) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(def.name, style = MaterialTheme.typography.titleSmall)
                    if (def.recommended) {
                        Spacer(Modifier.width(6.dp)); Pill("recomendado", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(def.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            InstallButton(installed, task, onInstall)
        }
        TaskIndicator(task)
    }
}
