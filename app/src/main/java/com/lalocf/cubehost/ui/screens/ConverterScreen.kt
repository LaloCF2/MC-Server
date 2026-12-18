package com.lalocf.cubehost.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.tools.Backups
import com.lalocf.cubehost.tools.Edition
import com.lalocf.cubehost.tools.WorldConverter
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ConverterScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val st by WorldConverter.state.collectAsState()
    val java by JavaRuntime.info.collectAsState()
    val settings by Settings.state.collectAsState()
    var installed by remember { mutableStateOf(WorldConverter.installed) }
    var downloading by remember { mutableStateOf(false) }

    var sourceTab by remember { mutableIntStateOf(0) }
    val worlds = remember { Backups.worlds().filter { !it.name.endsWith("_nether") && !it.name.endsWith("_the_end") } }
    var serverWorld by remember { mutableStateOf(worlds.firstOrNull()?.name) }
    var fileUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }

    var target by remember { mutableStateOf(Edition.BEDROCK) }
    var formats by remember { mutableStateOf<List<String>>(emptyList()) }
    var format by remember { mutableStateOf<String?>(null) } // null = la más reciente
    var loadingFormats by remember { mutableStateOf(false) }

    var results by remember { mutableStateOf(WorldConverter.results()) }
    var exportTarget by remember { mutableStateOf<File?>(null) }
    var useTarget by remember { mutableStateOf<File?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }

    // Origen de Java → destino Bedrock por defecto y al revés
    LaunchedEffect(sourceTab, serverWorld) { if (sourceTab == 0) target = Edition.BEDROCK }

    LaunchedEffect(target, installed) {
        if (!installed || java == null) return@LaunchedEffect
        loadingFormats = true
        formats = try {
            WorldConverter.formats(target)
        } catch (e: Exception) {
            emptyList()
        }
        format = if (target == Edition.JAVA) WorldConverter.serverFormat(formats) else null
        loadingFormats = false
    }
    LaunchedEffect(st.running) { if (!st.running) results = WorldConverter.results() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileUri = uri
            fileName = ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            } ?: "mundo"
            target = if (fileName.endsWith(".mcworld", true)) Edition.JAVA else Edition.BEDROCK
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val f = exportTarget
        if (uri != null && f != null) AppScope.launch {
            try {
                WorldConverter.export(ctx, f, uri); UiBus.toast("Guardado")
            } catch (e: Exception) {
                UiBus.toast(e.message ?: "Error")
            }
        }
        exportTarget = null
    }

    fun startDownload() {
        downloading = true
        AppScope.launch {
            try {
                WorldConverter.ensureChunker(force = true); installed = WorldConverter.installed
                UiBus.toast("Convertidor listo")
            } catch (e: Exception) {
                UiBus.toast(e.message ?: "Error")
            }
            downloading = false
            WorldConverter.state.value = WorldConverter.state.value.copy(stage = "")
        }
    }

    fun convert() {
        val fmt = format ?: (if (target == Edition.JAVA) WorldConverter.serverFormat(formats) else null) ?: formats.firstOrNull()
        if (fmt == null) {
            UiBus.toast("Aún no se cargan las versiones"); return
        }
        val source = if (sourceTab == 0) {
            WorldConverter.Source.ServerWorld(serverWorld ?: return)
        } else {
            WorldConverter.Source.Imported(fileUri ?: return, fileName)
        }
        AppScope.launch {
            try {
                com.lalocf.cubehost.core.Downloads.keepAlive("Convirtiendo mundo") {
                    WorldConverter.convert(ctx, source, fmt, settings.converterMaps)
                }
                UiBus.toast("¡Mundo convertido!")
            } catch (e: Exception) {
                UiBus.toast(e.message ?: "Error al convertir")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Convertidor", subtitle = "Mundos de Java ⇄ Bedrock sin tocar el original", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassCard(Modifier.enterAnim(0), highlight = Palette.Bedrock) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.SwapHoriz, Palette.Bedrock, 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Java ⇄ Bedrock", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Usa Chunker (de Hive Games), el convertidor que recomienda Mojang. Siempre trabaja sobre una copia: tu mundo original queda intacto.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when {
                    java == null -> Text("Primero instala Java en Ajustes.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                    !installed -> GradientButton("Descargar convertidor", Icons.Rounded.Download, { startDownload() }, Modifier.fillMaxWidth(), loading = downloading)
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill("Listo", Icons.Rounded.CheckCircle, Palette.Ok)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { startDownload() }, enabled = !downloading) { Text(if (downloading) "Actualizando…" else "Actualizar") }
                    }
                }
                if (downloading && st.progress >= 0f) {
                    Spacer(Modifier.height(8.dp)); ProgressBar(st.progress)
                }
            }

            GlassCard(Modifier.enterAnim(1)) {
                CardTitle(Icons.Rounded.Input, "1. ¿Qué mundo?", MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(listOf("Del servidor (Java)", "Desde un archivo"), sourceTab, { sourceTab = it })
                Spacer(Modifier.height(10.dp))
                if (sourceTab == 0) {
                    if (worlds.isEmpty()) Text("Aún no hay mundos en el servidor.", color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        worlds.forEach { w ->
                            FilterChip(serverWorld == w.name, { serverWorld = w.name }, label = { Text(w.name) }, leadingIcon = { Icon(Icons.Rounded.Public, null, Modifier.size(16.dp)) })
                        }
                    }
                    Text(
                        "Se incluyen el Nether y el End. Si el servidor está encendido, se guarda primero para copiarlo sin errores.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                    )
                } else {
                    SoftButton(if (fileUri == null) "Elegir .mcworld o .zip" else fileName, Icons.Rounded.FolderOpen, { picker.launch(arrayOf("*/*")) })
                    Text(
                        ".mcworld = mundo de Bedrock. .zip = mundo de Java (o de Bedrock comprimido). Se detecta solo.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            GlassCard(Modifier.enterAnim(2)) {
                CardTitle(Icons.Rounded.Output, "2. ¿A qué edición y versión?", Palette.Ok)
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(listOf("Bedrock", "Java"), if (target == Edition.BEDROCK) 0 else 1, { target = if (it == 0) Edition.BEDROCK else Edition.JAVA })
                Spacer(Modifier.height(10.dp))
                when {
                    !installed -> Text("Descarga el convertidor para ver las versiones.", color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    loadingFormats -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp)); Text("Cargando versiones…", style = MaterialTheme.typography.bodySmall)
                    }
                    formats.isEmpty() -> Text("No se pudieron leer las versiones. Revisa que Java funcione.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                    else -> {
                        val latest = formats.first()
                        val serverFmt = if (target == Edition.JAVA) WorldConverter.serverFormat(formats) else null
                        val first = if (serverFmt != null) "Igual que tu servidor (${WorldConverter.label(serverFmt)})" else "Más reciente (${WorldConverter.label(latest)})"
                        fun optLabel(f: String) = WorldConverter.label(f) + if (WorldConverter.newerThanServer(f)) " · más nueva que tu servidor" else ""
                        val options = listOf(first) + formats.map { optLabel(it) }
                        ChoiceField("Versión", if (format == null || format == serverFmt) options.first() else optLabel(format!!), options) { picked ->
                            format = if (picked == options.first()) serverFmt else formats.firstOrNull { optLabel(it) == picked }
                        }
                        val chosen = format ?: serverFmt ?: latest
                        val tooNew = target == Edition.JAVA && WorldConverter.newerThanServer(chosen)
                        Text(
                            when {
                                tooNew -> "⚠️ Tu servidor es ${WorldConverter.serverMc()}. Un mundo de ${WorldConverter.label(chosen)} NO se podrá usar en él: Paper borraría el terreno y crearía uno nuevo. Úsala solo para llevar el mundo a otra PC."
                                serverFmt != null -> "Se eligió ${WorldConverter.label(serverFmt)}, igual a tu servidor, para poder jugarlo en él con todo lo que construiste."
                                else -> "Recomendado: la más reciente. Elige una más vieja solo si tu juego no está actualizado."
                            },
                            style = MaterialTheme.typography.bodySmall, color = if (tooNew) Palette.Warn else Palette.TextDim,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                SettingSwitch(
                    "Convertir mapas", "Los mapas de papel dibujados (puede tardar más)", settings.converterMaps,
                    onChange = { v -> Settings.update { it.copy(converterMaps = v) } }, icon = Icons.Rounded.Map,
                )
            }

            val ready = installed && java != null && !st.running && formats.isNotEmpty() &&
                ((sourceTab == 0 && serverWorld != null) || (sourceTab == 1 && fileUri != null))
            GradientButton(
                if (st.running) "Convirtiendo…" else "Convertir a ${if (target == Edition.BEDROCK) "Bedrock" else "Java"}",
                Icons.Rounded.AutoFixHigh, { convert() }, Modifier.fillMaxWidth(), enabled = ready, loading = st.running,
            )

            AnimatedVisibility(st.running || st.error != null || st.log.isNotEmpty()) {
                GlassCard(highlight = if (st.error != null) Palette.Bad else null) {
                    Text(st.error ?: st.stage.ifEmpty { "Listo" }, style = MaterialTheme.typography.titleSmall, color = if (st.error != null) Palette.Bad else Palette.Text)
                    if (st.running) {
                        Spacer(Modifier.height(8.dp))
                        ProgressBar(if (st.progress < 0f) -1f else st.progress)
                        if (st.progress >= 0f) Text("${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                    }
                    if (st.log.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Terminal).padding(10.dp)) {
                            st.log.takeLast(8).forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }

            SectionTitle("Mundos convertidos")
            if (results.isEmpty()) {
                Text("Aquí aparecerán tus mundos convertidos.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            results.forEachIndexed { i, f ->
                val ed = remember(f) { WorldConverter.detect(f) }
                var size by remember(f) { mutableLongStateOf(0L) }
                LaunchedEffect(f) { size = withContext(Dispatchers.IO) { Fmt.dirSize(f) } }
                GlassCard(Modifier.enterAnim(i)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(if (ed == Edition.BEDROCK) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer, if (ed == Edition.BEDROCK) Palette.Bedrock else Palette.Java, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val ver = remember(f) { WorldConverter.version(f) }
                            Text("${ed?.label ?: "?"}${ver?.let { " $it" } ?: ""} · ${Fmt.bytes(size)}", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                        }
                    }
                    val spot = remember(f) { if (ed == Edition.JAVA) WorldConverter.lastSpot(f) else null }
                    if (ed == Edition.JAVA && WorldConverter.version(f)?.let { v -> WorldConverter.newerThanServer("JAVA_" + v.replace('.', '_')) } == true) {
                        Text(
                            "⚠️ Es más nuevo que tu servidor (${WorldConverter.serverMc()}): conviértelo otra vez con \"Igual que tu servidor\" para usarlo.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (spot != null) {
                        val dimName = when {
                            spot.dimension.endsWith("nether") -> "el Nether"
                            spot.dimension.endsWith("end") -> "el End"
                            else -> "el mundo normal"
                        }
                        Text(
                            "📍 Donde estabas: ${spot.x}, ${spot.y}, ${spot.z} en $dimName. Al entrar por primera vez apareces en el spawn; usa estos botones para ir a tus construcciones.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                        )
                        ActionGroup("") {
                            SoftButton("Llevar a todos ahí", Icons.Rounded.NearMe, {
                                CmdRunner.run("execute in ${spot.dimension} run tp @a ${spot.x} ${spot.y} ${spot.z}")
                            })
                            if (spot.dimension.endsWith("overworld")) SoftButton("Poner el spawn ahí", Icons.Rounded.Home, {
                                CmdRunner.run(listOf("setworldspawn ${spot.x} ${spot.y} ${spot.z}", "spawnpoint @a ${spot.x} ${spot.y} ${spot.z}"))
                            })
                        }
                    }
                    ActionGroup("") {
                        SoftButton(if (ed == Edition.BEDROCK) "Guardar .mcworld" else "Guardar .zip", Icons.Rounded.SaveAlt, {
                            exportTarget = f
                            exporter.launch(f.name + if (ed == Edition.BEDROCK) ".mcworld" else ".zip")
                        })
                        if (ed == Edition.JAVA) SoftButton("Usar en el servidor", Icons.Rounded.Dns, { useTarget = f }, tint = Palette.Ok)
                        SoftButton("Borrar", Icons.Rounded.Delete, { deleteTarget = f }, tint = Palette.Bad)
                    }
                    if (ed == Edition.BEDROCK) {
                        Text(
                            "Abre el .mcworld en tu celular o consola y Minecraft Bedrock lo importa solo.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }

    useTarget?.let { f ->
        val level = PropertiesFile()["level-name"] ?: "world"
        ConfirmDialog(
            "Usar en el servidor",
            "Se hará un respaldo de los mundos actuales y \"${f.name}\" será el nuevo mundo \"$level\". El servidor debe estar apagado.",
            confirm = "Usar este mundo",
            onConfirm = {
                AppScope.launch {
                    try {
                        WorldConverter.installAsServerWorld(f, level)
                        UiBus.toast("Listo. Al encender, Paper acomoda el mundo y espera unos 30 s antes de abrir: es normal.")
                    } catch (e: Exception) {
                        UiBus.toast(e.message ?: "Error")
                    }
                }
            },
            onDismiss = { useTarget = null },
        )
    }
    deleteTarget?.let { f ->
        ConfirmDialog("Borrar", "¿Borrar \"${f.name}\"? (no afecta a tus otros mundos)", confirm = "Borrar", danger = true, onConfirm = {
            WorldConverter.delete(f); results = WorldConverter.results()
        }, onDismiss = { deleteTarget = null })
    }
}
