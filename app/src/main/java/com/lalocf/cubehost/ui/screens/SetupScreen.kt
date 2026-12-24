package com.lalocf.cubehost.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.lalocf.cubehost.ui.components.SoftChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.tools.Installer
import com.lalocf.cubehost.tools.SetupChoices
import com.lalocf.cubehost.tools.StepStatus
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.GradientText
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.ProgressBar
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SettingSlider
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.PaperSource
import kotlinx.coroutines.launch

fun deviceRamMb(ctx: Context): Int {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    return (mi.totalMem / 1024 / 1024).toInt()
}

fun javaFor(mc: String?): String {
    if (mc == null) return "openjdk-25"
    if (!mc.startsWith("1.")) return "openjdk-25"
    val p = mc.removePrefix("1.").split('.')
    val minor = p.getOrNull(0)?.toIntOrNull() ?: 21
    val patch = p.getOrNull(1)?.toIntOrNull() ?: 0
    return when {
        minor > 20 || (minor == 20 && patch >= 5) -> "openjdk-21"
        else -> "openjdk-17"
    }
}

@Composable
fun SetupScreen() {
    var page by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val totalRam = remember { deviceRamMb(ctx) }

    var motd by remember { mutableStateOf("Servidor de mis amigos") }
    var mc by remember { mutableStateOf<String?>(null) }
    var ram by remember { mutableStateOf(com.lalocf.cubehost.core.Device.recommendedRam.toFloat()) }
    var maxPlayers by remember { mutableStateOf(if (com.lalocf.cubehost.core.Device.tier == com.lalocf.cubehost.core.Tier.LOW) 5f else 8f) }
    var plugins by remember { mutableStateOf(Catalog.core.filter { it.recommended }.map { it.id }.toSet()) }
    var javaPkg by remember { mutableStateOf("openjdk-25") }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        StepDots(page, 4, Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally))
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)) { dir * it / 2 } + fadeIn(tween(350))) togetherWith
                    (slideOutHorizontally(tween(300)) { -dir * it / 3 } + fadeOut(tween(200)))
            },
            label = "setupPage",
            modifier = Modifier.weight(1f),
        ) { p ->
            when (p) {
                0 -> WelcomePage { page = 1 }
                1 -> EulaPage(onBack = { page = 0 }) {
                    Settings.update { it.copy(eulaAccepted = true) }; page = 2
                }
                2 -> ConfigPage(
                    motd = motd, onMotd = { motd = it },
                    mc = mc, onMc = { mc = it; javaPkg = javaFor(it) },
                    ram = ram, onRam = { ram = it }, totalRam = totalRam,
                    maxPlayers = maxPlayers, onMaxPlayers = { maxPlayers = it },
                    plugins = plugins, onPlugins = { plugins = it },
                    javaPkg = javaPkg, onJava = { javaPkg = it },
                    onBack = { page = 1 },
                    onNext = {
                        val c = SetupChoices(motd.ifBlank { "Servidor CubeHost" }, mc, ram.toInt(), maxPlayers.toInt(), plugins, javaPkg)
                        Installer.plan(c)
                        page = 3
                    },
                )
                else -> InstallPage(
                    SetupChoices(motd.ifBlank { "Servidor CubeHost" }, mc, ram.toInt(), maxPlayers.toInt(), plugins, javaPkg),
                    onBack = { if (!Installer.running.value) page = 2 },
                )
            }
        }
    }
}

@Composable
private fun StepDots(current: Int, count: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val w by animateFloatAsState(if (i == current) 26f else 8f, spring(dampingRatio = 0.6f), label = "dot")
            val c by animateColorAsState(if (i <= current) MaterialTheme.colorScheme.primary else Palette.Line, label = "dotc")
            Box(Modifier.height(8.dp).width(w.dp).clip(CircleShape).background(c))
        }
    }
}

@Composable
private fun AnimatedCube(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val t = rememberInfiniteTransition(label = "cube")
    val float = t.animateFloat(-1f, 1f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "f")
    val glow = t.animateFloat(0.3f, 0.8f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "g")
    val ring = t.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "r")
    Canvas(modifier) {
        val s = size.minDimension
        val cx = size.width / 2
        val cy = size.height / 2 + float.value * s * 0.03f
        for (i in 0..2) {
            val p = (ring.value + i / 3f) % 1f
            drawCircle(primary.copy(alpha = (1 - p) * 0.25f), radius = s * (0.25f + 0.3f * p), center = Offset(size.width / 2, size.height / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        }
        drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = glow.value * 0.45f), Color.Transparent), Offset(cx, cy), s * 0.45f), s * 0.45f, Offset(cx, cy))
        val w = s * 0.22f
        val h = w * 0.58f
        val top = Path().apply { moveTo(cx, cy - h * 2); lineTo(cx + w, cy - h); lineTo(cx, cy); lineTo(cx - w, cy - h); close() }
        val left = Path().apply { moveTo(cx - w, cy - h); lineTo(cx, cy); lineTo(cx, cy + h * 2.1f); lineTo(cx - w, cy + h * 1.1f); close() }
        val right = Path().apply { moveTo(cx + w, cy - h); lineTo(cx, cy); lineTo(cx, cy + h * 2.1f); lineTo(cx + w, cy + h * 1.1f); close() }
        drawPath(top, primary)
        drawPath(left, primary.copy(alpha = 0.6f))
        drawPath(right, secondary)
    }
}

@Composable
private fun WelcomePage(onNext: () -> Unit) {
    var other by remember { mutableStateOf(false) }
    val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 640
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AnimatedCube(Modifier.size(if (short) 140.dp else 240.dp).enterAnim(0))
        Spacer(Modifier.height(10.dp))
        GradientText("CubeHost", MaterialTheme.typography.displaySmall, Modifier.enterAnim(1))
        Spacer(Modifier.height(10.dp))
        Text(
            "Tu servidor de Minecraft en el teléfono.\nJava y Bedrock juntos, sin pagar hosting.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.enterAnim(2),
        )
        Spacer(Modifier.height(26.dp))
        Column(Modifier.fillMaxWidth().enterAnim(3), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Feature("Java incluido", "No necesitas Termux. La app instala y usa su propio Java.")
            Feature("Bedrock + Java", "Geyser y Floodgate ya configurados para que tus amigos entren.")
            Feature("Siempre al día", "Avisa y descarga solo las nuevas versiones de Paper y plugins.")
        }
        Spacer(Modifier.height(28.dp))
        GradientButton("Empezar", Icons.Rounded.RocketLaunch, onNext, Modifier.fillMaxWidth().enterAnim(4))
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.TextButton({ other = !other }, Modifier.enterAnim(5)) { Text("Solo quiero controlar otro aparato") }
        androidx.compose.animation.AnimatedVisibility(other) { AddServerButtons(Modifier.fillMaxWidth()) }
        Spacer(Modifier.height(10.dp))
        Text("CubeHost • Hecho por LaloCF", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Feature(title: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EulaPage(onBack: () -> Unit, onAccept: () -> Unit) {
    val ctx = LocalContext.current
    var checked by remember { mutableStateOf(Settings.current.eulaAccepted) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center) {
        IconBadge(Icons.Rounded.Gavel, MaterialTheme.colorScheme.primary, 60.dp)
        Spacer(Modifier.height(18.dp))
        Text("Antes de seguir", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Para encender un servidor de Minecraft tienes que aceptar el acuerdo de licencia (EULA) de Mojang. " +
                "Básicamente: no vender ventajas del juego ni usar el servidor para cosas que la licencia no permite.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aka.ms/MinecraftEULA")))
        }) {
            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Leer el EULA completo")
        }
        Spacer(Modifier.height(8.dp))
        GlassCard(onClick = { checked = !checked }, highlight = if (checked) MaterialTheme.colorScheme.primary else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked, { checked = it }, colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary, checkmarkColor = Palette.OnAccent))
                Text("Leí y acepto el EULA de Minecraft", style = MaterialTheme.typography.titleSmall)
            }
        }
        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Atrás") }
            Spacer(Modifier.weight(1f))
            GradientButton("Continuar", null, onAccept, enabled = checked)
        }
    }
}

@Composable
private fun ConfigPage(
    motd: String, onMotd: (String) -> Unit,
    mc: String?, onMc: (String?) -> Unit,
    ram: Float, onRam: (Float) -> Unit, totalRam: Int,
    maxPlayers: Float, onMaxPlayers: (Float) -> Unit,
    plugins: Set<String>, onPlugins: (Set<String>) -> Unit,
    javaPkg: String, onJava: (String) -> Unit,
    onBack: () -> Unit, onNext: () -> Unit,
) {
    var versions by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingVersions by remember { mutableStateOf(true) }
    var versionError by remember { mutableStateOf<String?>(null) }
    var showAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun load() {
        loadingVersions = true; versionError = null
        scope.launch {
            try {
                versions = PaperSource.versions().filter { VersionCmp.isRelease(it) }
            } catch (e: Exception) {
                versionError = e.message
            }
            loadingVersions = false
        }
    }
    LaunchedEffect(Unit) { load() }
    val minRam = com.lalocf.cubehost.core.Device.minRam
    val maxRam = com.lalocf.cubehost.core.Device.maxRam

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Tune, MaterialTheme.colorScheme.primary, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Tu servidor", style = MaterialTheme.typography.headlineMedium)
                Text("Puedes cambiar todo después", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(motd, onMotd, label = { Text("Nombre / mensaje del servidor") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        SectionTitle("Versión de Minecraft")
        GlassCard {
            when {
                loadingVersions -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                    Text("Consultando versiones de Paper…", style = MaterialTheme.typography.bodySmall)
                }
                versionError != null -> Column {
                    Text("No se pudieron cargar las versiones: $versionError", style = MaterialTheme.typography.bodySmall, color = Palette.Bad)
                    TextButton(onClick = { load() }) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Reintentar") }
                    Text("Si sigues, se instalará la última versión.", style = MaterialTheme.typography.bodySmall)
                }
                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VersionChip("Última (recomendada)", mc == null) { onMc(null) }
                    val shown = if (showAll) versions else versions.take(8)
                    shown.forEach { v -> VersionChip(v, mc == v) { onMc(v) } }
                    if (versions.size > 8) VersionChip(if (showAll) "Menos" else "Más…", false) { showAll = !showAll }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Bedrock (celulares) siempre necesita la versión más nueva de Java en el servidor; si eliges una vieja activa ViaVersion.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionTitle("Rendimiento")
        GlassCard {
            SettingSlider(
                "Memoria para el servidor", "${ram.toInt()} MB", ram, minRam.toFloat()..maxRam.toFloat(),
                steps = ((maxRam - minRam) / 128 - 1).coerceAtLeast(0), onChange = onRam,
                subtitle = "Tu teléfono tiene " + String.format(java.util.Locale.US, "%.1f", totalRam / 1024f) + " GB. Ya está puesta la cantidad que le conviene: con más, Android podría cerrar el servidor.",
            )
            SettingSlider("Jugadores máximos", "${maxPlayers.toInt()}", maxPlayers, 2f..30f, steps = 27, onChange = onMaxPlayers)
        }

        SectionTitle("Plugins incluidos")
        GlassCard {
            Catalog.core.forEach { def ->
                val on = def.id in plugins
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        var n = if (on) plugins - def.id else plugins + def.id
                        if (def.id == "viabackwards" && !on) n = n + "viaversion"
                        if (def.id == "viaversion" && on) n = n - "viabackwards"
                        onPlugins(n)
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary, checkmarkColor = Palette.OnAccent))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(def.name, style = MaterialTheme.typography.titleSmall)
                            if (def.recommended) {
                                Spacer(Modifier.width(6.dp))
                                Text("recomendado", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Text(def.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        SectionTitle("Java")
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Coffee, null, tint = Palette.Java)
                Spacer(Modifier.width(10.dp))
                Text("Se elige solo según la versión. Cámbialo solo si sabes lo que haces.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.lalocf.cubehost.runtime.JavaRuntime.PACKAGES.forEach { p ->
                    VersionChip(p.removePrefix("openjdk-").let { "Java $it" }, javaPkg == p) { onJava(p) }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Atrás") }
            Spacer(Modifier.weight(1f))
            GradientButton("Instalar todo", Icons.Rounded.RocketLaunch, onNext, enabled = !loadingVersions)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun VersionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    SoftChip(
        selected = selected, onClick = onClick, label = { Text(label) },
    )
}

@Composable
private fun InstallPage(choices: SetupChoices, onBack: () -> Unit) {
    val steps by Installer.steps.collectAsState()
    val running by Installer.running.collectAsState()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun go() {
        failed = false
        scope.launch {
            val ok = Installer.run(choices)
            failed = !ok
        }
    }
    LaunchedEffect(Unit) { if (!running && steps.any { it.status != StepStatus.DONE }) go() }

    val done = steps.count { it.status == StepStatus.DONE }
    val overall = if (steps.isEmpty()) 0f else done.toFloat() / steps.size

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("Instalando", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Esto descarga unos 150–250 MB. Usa Wi-Fi y no cierres la app.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        ProgressBar(if (running || done > 0) overall else -1f)
        Spacer(Modifier.height(18.dp))
        steps.forEachIndexed { i, s ->
            val color by animateColorAsState(
                when (s.status) {
                    StepStatus.DONE, StepStatus.SKIPPED -> Palette.Ok
                    StepStatus.FAILED -> Palette.Bad
                    StepStatus.RUNNING -> MaterialTheme.colorScheme.primary
                    StepStatus.WAITING -> Palette.Line
                }, label = "stepc",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .enterAnim(i)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (s.status == StepStatus.RUNNING) color.copy(alpha = 0.08f) else Color.Transparent)
                    .border(1.dp, color.copy(alpha = if (s.status == StepStatus.WAITING) 0.4f else 0.35f), RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                    when (s.status) {
                        StepStatus.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = color)
                        StepStatus.DONE, StepStatus.SKIPPED -> Icon(Icons.Rounded.CheckCircle, null, tint = color)
                        StepStatus.FAILED -> Icon(Icons.Rounded.Error, null, tint = color)
                        StepStatus.WAITING -> Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall)
                    AnimatedVisibility(s.detail.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Text(
                            s.detail, style = MaterialTheme.typography.bodySmall,
                            color = if (s.status == StepStatus.FAILED) Palette.Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (s.status == StepStatus.RUNNING && s.progress >= 0f) {
                        Spacer(Modifier.height(8.dp)); ProgressBar(s.progress, color = color)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        AnimatedVisibility(failed && !running) {
            Column {
                Text(
                    "Algo falló. Revisa tu conexión y vuelve a intentar; los pasos completados no se repiten.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.Warn,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("Cambiar opciones") }
                    Spacer(Modifier.weight(1f))
                    GradientButton("Reintentar", Icons.Rounded.Refresh, { go() })
                }
            }
        }
        if (!failed && !running && steps.isNotEmpty() && steps.all { it.status == StepStatus.DONE }) {
            Text("¡Todo listo!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.Ok)
        }
    }
}
