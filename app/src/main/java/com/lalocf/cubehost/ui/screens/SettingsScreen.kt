package com.lalocf.cubehost.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.BuildConfig
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.ProgressBar
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SettingSlider
import com.lalocf.cubehost.ui.components.SettingSwitch
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.theme.Accents
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.InstalledState
import com.lalocf.cubehost.updates.PaperSource
import com.lalocf.cubehost.updates.TaskState
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by Settings.state.collectAsState()
    val runtime by JavaRuntime.info.collectAsState()
    val paper by InstalledState.paper.collectAsState()
    val totalRam = remember { deviceRamMb(ctx) }
    var ram by remember { mutableFloatStateOf(s.ramMb.toFloat()) }
    var extra by remember { mutableStateOf(s.extraJvmArgs) }
    var versionPicker by remember { mutableStateOf(false) }
    var javaDialog by remember { mutableStateOf(false) }
    var javaProgress by remember { mutableStateOf<String?>(null) }
    var javaFraction by remember { mutableFloatStateOf(-1f) }
    var testOutput by remember { mutableStateOf<String?>(null) }
    val maxRam = (totalRam * 0.7f).toInt().coerceIn(1024, 12288)

    fun installJava(pkg: String) {
        if (ServerManager.isActive) {
            UiBus.toast("Detén el servidor primero"); return
        }
        javaProgress = "Preparando…"
        AppScope.launch {
            try {
                JavaRuntime.install(pkg) { p ->
                    javaProgress = if (p.detail.isNotEmpty()) "${p.stage}: ${p.detail}" else p.stage
                    javaFraction = p.fraction
                }
                Settings.update { it.copy(javaPackage = pkg) }
                UiBus.toast("Java instalado")
            } catch (e: Exception) {
                UiBus.toast("Error: ${e.message}")
            }
            javaProgress = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Ajustes", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
        ) {
            SectionTitle("Servidor")
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                SettingSlider(
                    "Memoria RAM", "${ram.toInt()} MB", ram, 1024f..maxRam.toFloat(),
                    steps = ((maxRam - 1024) / 256 - 1).coerceAtLeast(0),
                    onChange = { ram = it }, onDone = { Settings.update { it.copy(ramMb = ram.toInt()) } },
                    subtitle = "Total del teléfono: ${totalRam} MB. Se aplica al reiniciar.",
                )
                SettingSwitch("Reinicio automático", "Si el servidor se cae, vuelve a encenderlo", s.autoRestart, { v -> Settings.update { it.copy(autoRestart = v) } }, Icons.Rounded.RestartAlt)
                SettingSwitch("Pantalla encendida", "No apagar la pantalla mientras corre el servidor", s.keepScreenOn, { v -> Settings.update { it.copy(keepScreenOn = v) } }, Icons.Rounded.ScreenLockPortrait)
                SettingSwitch("Parámetros optimizados", "Recolector de basura G1 ajustado para Minecraft", s.optimizedFlags, { v -> Settings.update { it.copy(optimizedFlags = v) } }, Icons.Rounded.Speed)
                SettingSwitch("Ajustar Geyser automáticamente", "Puerto, Floodgate y sugerencias de comandos", s.autoPatchGeyser, { v -> Settings.update { it.copy(autoPatchGeyser = v) } }, Icons.Rounded.Build)
                PortField("Puerto de Bedrock (TCP y UDP)", s.bedrockPort) { v -> Settings.update { it.copy(bedrockPort = v) } }
                SettingSlider(
                    "Tamaño de letra de la consola", "${s.consoleFontSize}", s.consoleFontSize.toFloat(), 9f..18f, steps = 8,
                    onChange = { v -> Settings.update { it.copy(consoleFontSize = v.toInt()) } },
                )
                OutlinedTextField(
                    extra, { extra = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    label = { Text("Argumentos extra de Java (avanzado)") }, singleLine = true, shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        if (extra != s.extraJvmArgs) TextButton(onClick = { Settings.update { it.copy(extraJvmArgs = extra.trim()) } }) { Text("Guardar") }
                    },
                )
            }

            SectionTitle("Automático")
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                SettingSwitch("Encender al abrir la app", "El servidor arranca solo cuando abres CubeHost", s.autoStartOnOpen, { v -> Settings.update { it.copy(autoStartOnOpen = v) } }, Icons.Rounded.PlayCircle)
                SettingSlider(
                    "Apagar si nadie juega", if (s.autoStopIdleMin == 0) "Nunca" else "${s.autoStopIdleMin} min",
                    s.autoStopIdleMin.toFloat(), 0f..120f, steps = 23,
                    onChange = { v -> Settings.update { it.copy(autoStopIdleMin = (v / 5).toInt() * 5) } },
                    subtitle = "Ahorra batería cuando el servidor se queda vacío",
                )
                SettingSwitch("Avisar cuando alguien entra o sale", "Notificación con el nombre del jugador", s.notifyPlayers, { v -> Settings.update { it.copy(notifyPlayers = v) } }, Icons.Rounded.NotificationsActive)
                SettingSwitch(
                    "Recargar skins de Bedrock al entrar", "Con un plugin de skins instalado, vuelve a pedir la skin unos segundos después de entrar",
                    s.skinFixOnJoin, { v -> Settings.update { it.copy(skinFixOnJoin = v) } }, Icons.Rounded.Face,
                )
            }

            SectionTitle("Versión de Minecraft")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Layers, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Paper ${paper?.versionLabel ?: "no instalado"}", style = MaterialTheme.typography.titleSmall)
                        Text("Cambiar de versión convierte los mundos. Haz un respaldo antes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftButton("Cambiar", null, { versionPicker = true })
                }
                SettingSwitch("Permitir builds experimentales", "Útil cuando sale una versión nueva y aún no hay build estable", s.allowExperimental, { v -> Settings.update { it.copy(allowExperimental = v) } }, Icons.Rounded.Science)
            }

            SectionTitle("Java")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Coffee, null, tint = Palette.Java)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(runtime?.let { "${it.pkg} ${it.version}" } ?: "No instalado", style = MaterialTheme.typography.titleSmall)
                        Text(
                            runtime?.versionOutput?.lineSequence()?.firstOrNull() ?: "Necesario para encender el servidor",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                javaProgress?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    ProgressBar(javaFraction)
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(if (runtime == null) "Instalar" else "Cambiar / reinstalar", Icons.Rounded.Download, { javaDialog = true }, enabled = javaProgress == null)
                    SoftButton("Probar", Icons.Rounded.Terminal, {
                        AppScope.launch {
                            testOutput = try {
                                JavaRuntime.selfTest()
                            } catch (e: Exception) {
                                "Error: ${e.message}"
                            }
                        }
                    }, enabled = runtime != null && javaProgress == null, tint = Palette.Info)
                }
            }

            SectionTitle("Actualizaciones")
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                SettingSwitch("Buscar automáticamente", "Cada 6 horas, aunque la app esté cerrada", s.autoCheckUpdates, { v -> Settings.update { it.copy(autoCheckUpdates = v) } }, Icons.Rounded.SystemUpdate)
                SettingSwitch("Descargar solas", "Paper, Geyser, Floodgate y plugins se descargan y aplican al reiniciar", s.autoDownloadUpdates, { v -> Settings.update { it.copy(autoDownloadUpdates = v) } }, Icons.Rounded.Download, enabled = s.autoCheckUpdates)
                SettingSwitch("Respaldo antes de cambiar de versión", "Copia los mundos antes de convertirlos", s.backupBeforeUpgrade, { v -> Settings.update { it.copy(backupBeforeUpgrade = v) } }, Icons.Rounded.Archive)
                SettingSlider(
                    "Respaldo automático", if (s.autoBackupHours == 0) "Apagado" else "Cada ${s.autoBackupHours} h",
                    s.autoBackupHours.toFloat(), 0f..24f, steps = 23,
                    onChange = { v -> Settings.update { it.copy(autoBackupHours = v.toInt()) } },
                    subtitle = "Mientras el servidor está encendido. Se guardan los 10 más recientes.",
                )
            }

            SectionTitle("Apariencia")
            GlassCard(Modifier.fillMaxWidth()) {
                SettingSwitch("Reducir animaciones", "Fondo quieto y sin animaciones de entrada (gasta menos batería)", s.reduceMotion, { v -> Settings.update { it.copy(reduceMotion = v) } }, Icons.Rounded.Animation)
                Spacer(Modifier.height(8.dp))
                Text("Tema", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                com.lalocf.cubehost.ui.components.SegmentedTabs(
                    listOf("Sistema", "Oscuro", "Claro"), s.themeMode, { m -> Settings.update { it.copy(themeMode = m) } },
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ColorLens, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Color de acento: ${Accents.getOrElse(s.accent) { Accents[0] }.name}", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Accents.forEachIndexed { i, a ->
                        val sel = i == s.accent
                        val scale by animateFloatAsState(if (sel) 1.15f else 1f, spring(dampingRatio = 0.5f), label = "acc")
                        val ring by animateColorAsState(if (sel) Palette.Edge else Color.Transparent, label = "ring")
                        Box(
                            Modifier
                                .size(40.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(a.primary, a.secondary)))
                                .border(2.dp, ring, CircleShape)
                                .clickable { Settings.update { it.copy(accent = i) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sel) Icon(Icons.Rounded.Check, null, tint = Palette.OnAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            SectionTitle("Batería y permisos")
            val resume by UiBus.resumeTick.collectAsState()
            val power = remember(resume) { com.lalocf.cubehost.tools.Notices.power(ctx) }
            GlassCard(Modifier.fillMaxWidth()) {
                StatusRow(
                    Icons.Rounded.BatteryAlert, "Optimización de batería",
                    if (power.ignoringOptimizations) "Quitada: Android no pausará el servidor" else "Activa: Android podría pausar o cerrar el servidor",
                    ok = power.ignoringOptimizations,
                    action = if (power.ignoringOptimizations) null else "Quitar",
                ) { com.lalocf.cubehost.tools.Notices.open(ctx, com.lalocf.cubehost.tools.NoticeAction.BATTERY) }
                Spacer(Modifier.height(12.dp))
                StatusRow(
                    Icons.Rounded.BatteryAlert, "Uso de batería en segundo plano",
                    if (power.backgroundRestricted) "Restringido: elige \"Sin restricciones\" en Batería" else "Sin restricción",
                    ok = !power.backgroundRestricted,
                    action = if (power.backgroundRestricted) "Abrir" else null,
                ) { com.lalocf.cubehost.tools.Notices.open(ctx, com.lalocf.cubehost.tools.NoticeAction.APP_SETTINGS) }
                Spacer(Modifier.height(12.dp))
                StatusRow(
                    Icons.Rounded.PhoneAndroid, "Notificaciones",
                    if (power.notificationsEnabled) "Activadas" else "Desactivadas: actívalas para ver el estado del servidor",
                    ok = power.notificationsEnabled,
                    action = if (power.notificationsEnabled) "Ajustes" else "Activar",
                ) { com.lalocf.cubehost.tools.Notices.open(ctx, com.lalocf.cubehost.tools.NoticeAction.APP_SETTINGS) }
                Spacer(Modifier.height(10.dp))
                Text(
                    "El estado se actualiza solo cuando regresas a la app después de cambiarlo.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Play Protect")
            PlayProtectCard()

            SectionTitle("Acerca de")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("CubeHost v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    com.lalocf.cubehost.ui.components.Pill("Versión completa", color = Palette.Ok)
                }
                Text("CubeHost • Hecho por LaloCF", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                AppUpdateRow()
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinkButton("Telegram", "https://t.me/lalo_cf_mods")
                    LinkButton("Web", "https://lalocf-ports.xubi.org")
                    LinkButton("Código", "https://github.com/LaloCF2/MC-Server")
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Usa Paper (PaperMC), Geyser y Floodgate (GeyserMC), plugins de Modrinth y OpenJDK compilado por Termux. " +
                        "No es un producto oficial de Minecraft ni está afiliado con Mojang o Microsoft.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (versionPicker) VersionPickerDialog(current = paper?.mcVersion, onDismiss = { versionPicker = false })

    if (javaDialog) {
        AlertDialog(
            onDismissRequest = { javaDialog = false },
            containerColor = Palette.CardHi,
            title = { Text("Versión de Java") },
            text = {
                Column {
                    Text("Minecraft 26.x usa Java 25. Versiones 1.20.5–1.21 usan Java 21. Versiones viejas, Java 17.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    JavaRuntime.PACKAGES.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { javaDialog = false; installJava(p) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Coffee, null, tint = Palette.Java)
                            Spacer(Modifier.width(10.dp))
                            Text(p.replace("openjdk-", "Java "), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (runtime?.pkg == p) Text("instalado", style = MaterialTheme.typography.labelSmall, color = Palette.Ok)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { javaDialog = false }) { Text("Cerrar") } },
        )
    }

    testOutput?.let { out ->
        AlertDialog(
            onDismissRequest = { testOutput = null },
            containerColor = Palette.CardHi,
            title = { Text("Prueba de Java") },
            text = { Text(out, fontFamily = com.lalocf.cubehost.ui.theme.Mono, style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { testOutput = null }) { Text("Cerrar") } },
        )
    }
}

@Composable
private fun LinkButton(label: String, url: String) {
    val ctx = LocalContext.current
    SoftButton(label, Icons.Rounded.OpenInNew, { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) })
}

@Composable
private fun VersionPickerDialog(current: String?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val tasks by UpdateRepository.tasks.collectAsState()
    var versions by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSnapshots by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        try {
            versions = PaperSource.versions()
        } catch (e: Exception) {
            error = e.message
        }
    }
    val task = tasks["paper"]
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text("Versión de Minecraft") },
        text = {
            Column {
                when {
                    error != null -> Text("Error: $error", color = Palette.Bad)
                    versions == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Cargando…")
                    }
                    else -> {
                        SettingSwitch("Mostrar pre-lanzamientos", null, showSnapshots, { showSnapshots = it })
                        val list = versions!!.filter { showSnapshots || VersionCmp.isRelease(it) }
                        LazyColumn(Modifier.heightIn(max = 340.dp)) {
                            items(list) { v ->
                                val sel = v == (chosen ?: current)
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent)
                                        .clickable { chosen = v }.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(v, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    if (v == current) Text("actual", style = MaterialTheme.typography.labelSmall, color = Palette.Ok)
                                }
                            }
                        }
                    }
                }
                when (task) {
                    is TaskState.Downloading -> {
                        Spacer(Modifier.height(10.dp)); ProgressBar(task.progress)
                    }
                    is TaskState.Failed -> Text(task.message, color = Palette.Bad, style = MaterialTheme.typography.bodySmall)
                    TaskState.PendingRestart -> Text("Listo: se aplicará al reiniciar el servidor.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                    TaskState.Done -> Text("Versión instalada.", color = Palette.Ok, style = MaterialTheme.typography.bodySmall)
                    else -> {}
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = chosen != null && chosen != current && task !is TaskState.Downloading,
                onClick = { chosen?.let { v -> AppScope.launch { UpdateRepository.switchMinecraft(v) } } },
            ) { Text("Instalar", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}


@Composable
private fun StatusRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, ok: Boolean, action: String?, onAction: () -> Unit) {
    val c by animateColorAsState(if (ok) Palette.Ok else Palette.Warn, label = "st")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(8.dp))
                com.lalocf.cubehost.ui.components.Pill(if (ok) "Bien" else "Revisar", color = c)
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) SoftButton(action, null, onAction, tint = c)
    }
}

@Composable
private fun PortField(label: String, value: Int, onSave: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val n = text.toIntOrNull()
    val valid = n != null && n in 1024..65535
    OutlinedTextField(
        text, { t -> text = t.filter { it.isDigit() }.take(5) }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp), isError = !valid,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        supportingText = { Text(if (valid) "Normal: 19132. Se aplica al reiniciar el servidor" else "Debe estar entre 1024 y 65535") },
        trailingIcon = {
            if (valid && n != value) TextButton(onClick = { onSave(n!!) }) { Text("Guardar") }
        },
    )
}

@Composable
private fun PlayProtectCard() {
    val ctx = LocalContext.current
    var hash by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        hash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val md = java.security.MessageDigest.getInstance("SHA-256")
                java.io.File(ctx.applicationInfo.sourceDir).inputStream().use { input ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                null
            }
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Si Play Protect marca CubeHost", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Play Protect revisa con inteligencia artificial las apps que no vienen de la Play Store. CubeHost descarga Java y lo ejecuta para correr el servidor, " +
                "y eso a veces lo confunde. Esta versión ya no pide permisos sensibles (arranque automático ni excepción directa de batería) para parecer menos sospechosa.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text("1. Al instalar, toca \"Más detalles\" → \"Instalar de todas formas\" o \"Enviar app para análisis\".", style = MaterialTheme.typography.bodySmall)
        Text("2. Si sigue saliendo, Google tiene un formulario para corregirlo; pide el SHA-256 de abajo.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        hash?.let { h ->
            Text("SHA-256 de esta APK", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            Text(h, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            hash?.let { h -> SoftButton("Copiar SHA-256", Icons.Rounded.ContentCopy, { copyText(ctx, h, "SHA-256") }) }
            LinkButton("Formulario de Google", "https://support.google.com/googleplay/android-developer/contact/protectappeals")
        }
    }
}

@Composable
private fun AppUpdateRow() {
    val rel by com.lalocf.cubehost.updates.AppUpdate.available.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    val r = rel
    if (r != null) {
        Text("Hay una versión nueva: ${r.version}", style = MaterialTheme.typography.titleSmall, color = Palette.Ok)
        if (r.notes.isNotBlank()) Text(r.notes.take(400), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        com.lalocf.cubehost.ui.components.GradientButton("Descargar ${r.version}", Icons.Rounded.SystemUpdate, {
            com.lalocf.cubehost.updates.AppUpdate.download(r)
            com.lalocf.cubehost.core.UiBus.toast("Descargando en segundo plano. Toca la notificación al terminar para instalar.")
        }, Modifier.fillMaxWidth())
    } else {
        com.lalocf.cubehost.ui.components.SoftButton(
            if (checking) "Buscando…" else if (checked) "Ya tienes la última versión" else "Buscar actualización de la app",
            Icons.Rounded.SystemUpdate, {
                checking = true
                com.lalocf.cubehost.core.AppScope.launch {
                    runCatching { com.lalocf.cubehost.updates.AppUpdate.check() }.onFailure { com.lalocf.cubehost.core.UiBus.toast("Sin conexión") }
                    checking = false; checked = true
                }
            },
        )
    }
}
