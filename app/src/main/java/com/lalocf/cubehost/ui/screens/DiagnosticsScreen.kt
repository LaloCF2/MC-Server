package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.WebRtcNatives
import com.lalocf.cubehost.server.GeyserConfig
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.server.YamlPatch
import com.lalocf.cubehost.tools.NetTools
import com.lalocf.cubehost.tools.NoticeAction
import com.lalocf.cubehost.tools.NoticeLevel
import com.lalocf.cubehost.tools.Notices
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.components.noticeColor
import com.lalocf.cubehost.ui.handleNotice
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private data class Check(
    val title: String,
    val level: NoticeLevel,
    val detail: String,
    val fixLabel: String? = null,
    val action: NoticeAction = NoticeAction.NONE,
    val fix: (suspend () -> String)? = null,
)

/** Revisa todo lo necesario para que tus amigos entren y ofrece arreglarlo. */
private suspend fun runChecks(ctx: android.content.Context): List<Check> {
    val out = mutableListOf<Check>()
    val running = ServerManager.state.value == ServerState.RUNNING
    val s = Settings.current

    val rt = JavaRuntime.info.value
    out += if (rt != null) Check("Java instalado", NoticeLevel.OK, "${rt.pkg} ${rt.version}")
    else Check("Java no está instalado", NoticeLevel.BAD, "Sin Java el servidor no enciende.", action = NoticeAction.DIAGNOSTICS)

    out += if (AppPaths.paperJar.exists()) Check("Núcleo Paper", NoticeLevel.OK, "paper.jar listo")
    else Check("Falta Paper", NoticeLevel.BAD, "Instálalo desde Plugins → Actualizaciones.", "Instalar") {
        val r = com.lalocf.cubehost.updates.PaperSource.newest(s.allowExperimental)
        UpdateRepository.install(r, com.lalocf.cubehost.updates.UpdateKind.PAPER); "Paper instalado"
    }

    val geyserJar = File(AppPaths.pluginsDir, "Geyser-Spigot.jar")
    val geyserOff = File(AppPaths.pluginsDir, "Geyser-Spigot.jar.disabled")
    out += when {
        geyserJar.exists() -> Check("Geyser (entrada de Bedrock)", NoticeLevel.OK, "Instalado y activo")
        geyserOff.exists() -> Check("Geyser está desactivado", NoticeLevel.BAD, "Bedrock no puede entrar con Geyser apagado.", "Activar") {
            geyserOff.renameTo(geyserJar); "Geyser activado"
        }
        else -> Check("Geyser no está instalado", NoticeLevel.BAD, "Sin Geyser solo entran jugadores de Java.", "Instalar") {
            UpdateRepository.installPlugin(Catalog.find("geyser")!!); "Geyser instalado"
        }
    }
    val fg = File(AppPaths.pluginsDir, "floodgate-spigot.jar")
    val fgOff = File(AppPaths.pluginsDir, "floodgate-spigot.jar.disabled")
    out += when {
        fg.exists() -> Check("Floodgate", NoticeLevel.OK, "Bedrock entra sin cuenta de Java")
        fgOff.exists() -> Check("Floodgate desactivado", NoticeLevel.WARN, "Los de Bedrock necesitarían cuenta de Java.", "Activar") { fgOff.renameTo(fg); "Floodgate activado" }
        else -> Check("Floodgate no está instalado", NoticeLevel.WARN, "Los de Bedrock necesitarían cuenta de Java.", "Instalar") {
            UpdateRepository.installPlugin(Catalog.find("floodgate")!!); "Floodgate instalado"
        }
    }

    out += if (WebRtcNatives.installed) Check("Librería WebRTC (NetherNet)", NoticeLevel.OK, "Versión ${WebRtcNatives.state.value?.version ?: "?"}", "Volver a descargar") {
        WebRtcNatives.ensure(force = true)
    }
    else Check(
        "Falta la librería WebRTC", NoticeLevel.BAD,
        "Bedrock 26.60 o más nuevo solo entra por NetherNet, que necesita esta librería.", "Descargar",
    ) { WebRtcNatives.ensure(force = true) }

    val cfg = GeyserConfig.file
    if (cfg.exists()) {
        val transport = YamlPatch.get(cfg, "bedrock.transport") ?: "nethernet"
        val port = YamlPatch.get(cfg, "bedrock.port")
        out += Check(
            "Configuración de Geyser", if (port == null || port == s.bedrockPort.toString()) NoticeLevel.OK else NoticeLevel.WARN,
            "Transporte: $transport · puerto: ${port ?: "?"}", "Reajustar",
        ) { GeyserConfig.patch(s.bedrockPort, s.bedrockOnline).ifEmpty { listOf("ya estaba bien") }.joinToString(", ") }
    } else {
        out += Check("Configuración de Geyser", NoticeLevel.INFO, "Se crea la primera vez que inicias el servidor con Geyser.")
    }

    out += if (running) Check("Servidor encendido", NoticeLevel.OK, "En línea")
    else Check("El servidor está apagado", NoticeLevel.WARN, "Enciéndelo para probar la conexión.", "Iniciar") { ServerManager.start(ctx); "Iniciando…" }

    val problem = ServerManager.bedrockProblem.value
    if (running) {
        out += when {
            problem != null -> Check(
                "Geyser no abrió la entrada de Bedrock", NoticeLevel.BAD, problem.take(300), "Reparar y reiniciar",
            ) {
                WebRtcNatives.ensure(force = !WebRtcNatives.installed)
                GeyserConfig.patch(s.bedrockPort, s.bedrockOnline)
                ServerManager.restart(); "Reiniciando con la librería WebRTC"
            }
            ServerManager.bedrockReady.value -> Check("Entrada de Bedrock abierta", NoticeLevel.OK, "Geyser está escuchando en el puerto ${s.bedrockPort}")
            else -> Check("Geyser aún no confirma", NoticeLevel.WARN, "Espera unos segundos después de \"Done\" o revisa la consola.")
        }
        val lan = NetTools.bestLanIp() ?: "127.0.0.1"
        val sig = NetTools.checkSignaling(lan, s.bedrockPort)
        out += if (sig.ok) Check("Bedrock responde en $lan:${s.bedrockPort}", NoticeLevel.OK, "Señalización NetherNet por TCP (${sig.latencyMs} ms)")
        else Check("Bedrock no responde en $lan:${s.bedrockPort}", NoticeLevel.BAD, sig.error ?: "", action = NoticeAction.CONNECTION)
        val javaPort = PropertiesFile()["server-port"]?.toIntOrNull() ?: 25565
        val jp = NetTools.pingJava(lan, javaPort)
        out += if (jp.ok) Check("Java responde en $lan:$javaPort", NoticeLevel.OK, "${jp.latencyMs} ms · ${jp.version}")
        else Check("Java no responde", NoticeLevel.BAD, jp.error ?: "", action = NoticeAction.CONNECTION)
    }

    out += if (com.lalocf.cubehost.server.Whitelist.enabled()) Check(
        "Lista blanca activa", NoticeLevel.WARN,
        "Solo entran los permitidos; los demás ven \"You are not whitelisted\".", "Desactivar",
    ) { com.lalocf.cubehost.server.Whitelist.disable(); "Lista blanca desactivada" }
    else Check("Lista blanca", NoticeLevel.OK, "Desactivada: puede entrar quien tenga la dirección")
    ServerManager.whitelistKick.value?.let { k ->
        out += Check("${k.name} fue rechazado por la lista blanca", NoticeLevel.BAD, "Agrégalo o desactiva la lista blanca.", "Permitir") {
            com.lalocf.cubehost.server.Whitelist.allow(k)
        }
    }
    val stun = ServerManager.stun.value
    if (stun.isNotEmpty()) {
        out += if (ServerManager.strictNat) Check(
            "NAT estricta (CG-NAT)", NoticeLevel.INFO,
            "Geyser vio: " + stun.joinToString { "${it.ip}:${it.port}" } + ". En casa funciona; fuera de casa usa una VPN.",
            action = NoticeAction.CONNECTION,
        ) else Check("NAT de tu internet", NoticeLevel.OK, "IP pública ${stun.first().ip}: el modo en línea debería funcionar")
    }

    val ips = NetTools.localAddresses()
    out += if (ips.isNotEmpty()) Check("Red", NoticeLevel.OK, ips.joinToString { "${it.kind}: ${it.ip}" })
    else Check("Sin red", NoticeLevel.BAD, "Conéctate a un Wi-Fi o activa la zona Wi-Fi.", action = NoticeAction.CONNECTION)

    val p = Notices.power(ctx)
    out += if (p.ignoringOptimizations) Check("Batería sin optimizar", NoticeLevel.OK, "Android no pausará el servidor")
    else Check("Optimización de batería activa", NoticeLevel.WARN, "Android puede cerrar el servidor.", action = NoticeAction.BATTERY)
    if (p.backgroundRestricted) out += Check("Batería restringida", NoticeLevel.BAD, "Pon \"Sin restricciones\" en Ajustes → Apps → CubeHost → Batería.", action = NoticeAction.APP_SETTINGS)
    out += if (p.notificationsEnabled) Check("Notificaciones", NoticeLevel.OK, "Activadas")
    else Check("Notificaciones desactivadas", NoticeLevel.WARN, "Actívalas para que Android respete al servidor.", action = NoticeAction.APP_SETTINGS)
    return out
}

@Composable
fun DiagnosticsScreen(nav: Nav, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val resume by UiBus.resumeTick.collectAsState()
    val state by ServerManager.state.collectAsState()
    var checks by remember { mutableStateOf<List<Check>?>(null) }
    var fixing by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableIntStateOf(0) }

    LaunchedEffect(resume, round, state) {
        checks = null
        delay(250)
        checks = runChecks(ctx)
    }

    fun fixAll() {
        val list = checks ?: return
        AppScope.launch {
            fixing = "todo"
            for (c in list.filter { it.level == NoticeLevel.BAD || it.level == NoticeLevel.WARN }) {
                val f = c.fix ?: continue
                if (c.fixLabel == "Iniciar") continue
                try {
                    UiBus.toast(f())
                } catch (e: Exception) {
                    UiBus.toast("${c.title}: ${e.message}")
                }
            }
            fixing = null
            round++
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Diagnóstico", subtitle = "Revisa por qué no pueden entrar y lo arregla", onBack = onBack) {
            IconButton(onClick = { round++ }) { Icon(Icons.Rounded.Refresh, "Revisar de nuevo") }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val list = checks
            val bad = list?.count { it.level == NoticeLevel.BAD } ?: 0
            val warn = list?.count { it.level == NoticeLevel.WARN } ?: 0
            GlassCard(Modifier.fillMaxWidth().enterAnim(0), highlight = if (list == null) null else if (bad > 0) Palette.Bad else if (warn > 0) Palette.Warn else Palette.Ok) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.MedicalServices, MaterialTheme.colorScheme.primary, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        AnimatedContent(list == null, label = "diag") { loading ->
                            Text(
                                when {
                                    loading -> "Revisando…"
                                    bad > 0 -> "$bad problema(s) importante(s)"
                                    warn > 0 -> "$warn cosa(s) por mejorar"
                                    else -> "¡Todo listo para jugar!"
                                },
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        Text(
                            "Se revisa Java, Paper, Geyser, la librería WebRTC, la red y la batería.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (list != null && list.any { (it.level == NoticeLevel.BAD || it.level == NoticeLevel.WARN) && it.fix != null && it.fixLabel != "Iniciar" }) {
                    Spacer(Modifier.height(12.dp))
                    GradientButton("Arreglar todo automáticamente", Icons.Rounded.AutoFixHigh, { fixAll() }, Modifier.fillMaxWidth(), loading = fixing != null)
                }
            }
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            list?.forEachIndexed { i, c ->
                val color by animateColorAsState(noticeColor(c.level), label = "chk")
                GlassCard(Modifier.fillMaxWidth().enterAnim(i + 1), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (c.level) {
                                NoticeLevel.OK -> Icons.Rounded.CheckCircle
                                NoticeLevel.INFO -> Icons.Rounded.Info
                                NoticeLevel.WARN -> Icons.Rounded.Warning
                                NoticeLevel.BAD -> Icons.Rounded.Error
                            },
                            null, tint = color, modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = MaterialTheme.typography.titleSmall)
                            if (c.detail.isNotBlank()) Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            fixing == c.title -> Icon(Icons.Rounded.HourglassTop, null, tint = color)
                            c.fix != null && c.fixLabel != null -> SoftButton(c.fixLabel, null, {
                                AppScope.launch {
                                    fixing = c.title
                                    try {
                                        UiBus.toast(c.fix?.invoke() ?: "")
                                    } catch (e: Exception) {
                                        UiBus.toast(e.message ?: "Error")
                                    }
                                    fixing = null
                                    round++
                                }
                            }, tint = color)
                            c.action != NoticeAction.NONE -> SoftButton("Abrir", null, { nav.handleNotice(ctx, c.action) }, tint = color)
                        }
                    }
                }
            }
        }
    }
}
