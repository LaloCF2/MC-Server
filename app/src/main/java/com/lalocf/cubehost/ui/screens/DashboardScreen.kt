package com.lalocf.cubehost.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.lalocf.cubehost.ui.components.ActionTile
import com.lalocf.cubehost.ui.components.GameIcons
import com.lalocf.cubehost.ui.components.TileGrid
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.Backups
import com.lalocf.cubehost.tools.NetTools
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.Tab
import com.lalocf.cubehost.ui.handleNotice
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.GradientText
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.components.Sparkline
import com.lalocf.cubehost.ui.components.StatTile
import com.lalocf.cubehost.ui.components.StatusOrb
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.components.stateColor
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.InstalledState
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun copyText(ctx: Context, text: String, label: String = "CubeHost") {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    UiBus.toast("Copiado: $text")
}

@Composable
fun DashboardScreen(nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ServerManager.state.collectAsState()
    val players by ServerManager.players.collectAsState()
    val maxPlayers by ServerManager.maxPlayers.collectAsState()
    val startedAt by ServerManager.startedAt.collectAsState()
    val javaReady by ServerManager.javaReady.collectAsState()
    val bedrockReady by ServerManager.bedrockReady.collectAsState()
    val tps by ServerManager.tps.collectAsState()
    val samples by ServerManager.samples.collectAsState()
    val settings by Settings.state.collectAsState()
    val paper by InstalledState.paper.collectAsState()
    val entries by UpdateRepository.entries.collectAsState()
    val pending by UpdateRepository.pendingIds.collectAsState()
    val newerMc by UpdateRepository.newerMinecraft.collectAsState()
    val backupBusy by Backups.busy.collectAsState()
    val resume by UiBus.resumeTick.collectAsState()
    val bedrockProblem by ServerManager.bedrockProblem.collectAsState()
    val onlineAddress by ServerManager.onlineAddress.collectAsState()
    val bootStage by ServerManager.bootStage.collectAsState()
    val cooling by ServerManager.cooling.collectAsState()
    val far = com.lalocf.cubehost.remote.RemoteStore.state.collectAsState().value.using.isNotEmpty()
    val farInfo by com.lalocf.cubehost.remote.RemoteClient.info.collectAsState()
    val natives by com.lalocf.cubehost.runtime.WebRtcNatives.state.collectAsState()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    var ips by remember { mutableStateOf(NetTools.localAddresses()) }
    val javaPort = remember(state) { PropertiesFile()["server-port"] ?: "25565" }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (i != null) {
                val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                battery = (lvl * 100 / scale.coerceAtLeast(1)) to temp
            }
            if (now / 1000 % 15 == 0L) ips = NetTools.localAddresses()
            delay(1000)
        }
    }
    LaunchedEffect(state) {
        while (state == ServerState.RUNNING) {
            ServerManager.requestTps(); delay(60_000)
        }
    }

    val wide = com.lalocf.cubehost.ui.LocalWide.current
    val partA: @Composable ColumnScope.() -> Unit = {
            if (far) FarBanner(nav)
            // Tarjeta principal
            val sc = stateColor(state)
            GlassCard(Modifier.fillMaxWidth().enterAnim(1), highlight = if (state == ServerState.RUNNING) sc else null, padding = PaddingValues(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusOrb(state, Modifier.size(92.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        AnimatedContent(state, transitionSpec = {
                            (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                        }, label = "stateLabel") { s ->
                            Text(s.label, style = MaterialTheme.typography.headlineSmall, color = stateColor(s))
                        }
                        val sub = when (state) {
                            ServerState.RUNNING, ServerState.STARTING -> if (startedAt > 0) "Encendido hace ${Fmt.duration(now - startedAt)}" else ""
                            ServerState.CRASHED -> "Mira Consola → Problemas para saber por qué"
                            ServerState.STOPPED -> "Toca iniciar cuando estés listo"
                            ServerState.STOPPING -> "Guardando el mundo…"
                        }
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (cooling) Text("Más lento para enfriar el teléfono", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (far && farInfo.version.isNotBlank()) Pill("Minecraft ${farInfo.version}", color = Palette.Java)
                            else Pill("Java :$javaPort", color = if (javaReady) Palette.Java else Palette.TextDim)
                            Pill(
                                "Bedrock :${if (far) farInfo.port else settings.bedrockPort}",
                                color = when {
                                    bedrockProblem != null -> Palette.Bad
                                    bedrockReady -> Palette.Bedrock
                                    else -> Palette.TextDim
                                },
                            )
                            if (onlineAddress != null) Pill("En línea", color = Palette.Ok)
                        }
                    }
                }
                AnimatedVisibility(state == ServerState.STARTING, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    BootProgress(bootStage, Modifier.padding(top = 14.dp))
                }
                Spacer(Modifier.height(18.dp))
                val active = state == ServerState.RUNNING || state == ServerState.STARTING
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        active, Modifier.weight(1f),
                        transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = 0.9f)) togetherWith (fadeOut(tween(150)) + scaleOut(targetScale = 0.9f)) },
                        label = "mainBtn",
                    ) { a ->
                        if (a) {
                            GradientButton(
                                "Detener", Icons.Rounded.Stop, { ServerManager.stop() }, Modifier.fillMaxWidth(),
                                colors = listOf(Palette.Bad, Color(0xFFFB923C)),
                            )
                        } else {
                            GradientButton(
                                if (state == ServerState.STOPPING) "Deteniendo…" else "Iniciar servidor", Icons.Rounded.PlayArrow,
                                { ServerManager.start(ctx) }, Modifier.fillMaxWidth(),
                                loading = state == ServerState.STOPPING,
                            )
                        }
                    }
                    AnimatedVisibility(state == ServerState.RUNNING, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                        SoftButton("", Icons.Rounded.RestartAlt, { ServerManager.restart() })
                    }
                }
            }

            // Avisos (batería, Bedrock, red, temperatura…). Se recalculan al volver a la app.
            val notices = remember(resume, state, bedrockProblem, natives, battery?.second?.toInt(), ips.size) {
                com.lalocf.cubehost.tools.Notices.compute(ctx)
            }
            if (!far) SectionTitle(if (notices.isEmpty()) "Avisos" else "Avisos (${notices.size})", Modifier.enterAnim(2))
            if (!far) com.lalocf.cubehost.ui.components.NoticeList(notices, onAction = { nav.handleNotice(ctx, it) })

            // Dirección en línea que dio Geyser
            val online = com.lalocf.cubehost.tools.NetTools.split(onlineAddress ?: "", settings.bedrockPort)
            AnimatedVisibility(onlineAddress != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), highlight = Palette.Ok) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Public, Palette.Ok, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Dirección en línea (Bedrock)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(online.first, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Puerto ${online.second}", style = MaterialTheme.typography.bodyMedium)
                            Text("Tus amigos pueden entrar desde cualquier lugar con esta dirección", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { copyText(ctx, online.first) }) { Icon(Icons.Rounded.ContentCopy, "Copiar") }
                    }
                }
            }

            // Avisos de actualizaciones
            val ups = entries.count { it.hasUpdate }
            AnimatedVisibility(!far && (ups > 0 || pending.isNotEmpty() || newerMc != null), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                GlassCard(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    onClick = { nav.pluginsSection = 1; nav.openTab(Tab.PLUGINS) },
                    highlight = Palette.Warn,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.SystemUpdate, Palette.Warn, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when {
                                    pending.isNotEmpty() -> "${pending.size} actualización(es) lista(s)"
                                    ups > 0 -> "$ups actualización(es) disponible(s)"
                                    else -> "Minecraft ${newerMc?.mcVersion} ya está disponible"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                if (pending.isNotEmpty()) "Se aplican al reiniciar el servidor" else "Toca para ver y actualizar",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (pending.isNotEmpty() && state == ServerState.RUNNING) {
                            SoftButton("Reiniciar", Icons.Rounded.RestartAlt, { ServerManager.restart() }, tint = Palette.Warn)
                        }
                    }
                }
            }
    }
    val partB: @Composable ColumnScope.() -> Unit = {
            // Estadísticas
            SectionTitle("Estado", Modifier.enterAnim(3))
            Row(Modifier.fillMaxWidth().enterAnim(3), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(Icons.Rounded.Groups, "Jugadores", "${players.size} / $maxPlayers", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile(
                    Icons.Rounded.Speed, "TPS", tps?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—",
                    when {
                        tps == null -> Palette.TextDim
                        tps!! >= 18f -> Palette.Ok
                        tps!! >= 14f -> Palette.Warn
                        else -> Palette.Bad
                    },
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            val last = samples.lastOrNull()
            Row(Modifier.fillMaxWidth().enterAnim(4), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    Icons.Rounded.Memory, "Memoria", last?.let { "${it.rssMb.toInt()} MB" } ?: "—",
                    Palette.Info, Modifier.weight(1f),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Sparkline(samples.map { it.rssMb }, Palette.Info, Modifier.fillMaxWidth().height(34.dp), maxValue = (if (far) farInfo.heapMb.coerceAtLeast(512) else settings.heapMb) * 1.4f)
                }
                StatTile(
                    Icons.Rounded.Bolt, "CPU", last?.let { "${it.cpu.toInt()} %" } ?: "—",
                    MaterialTheme.colorScheme.secondary, Modifier.weight(1f),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Sparkline(samples.map { it.cpu }, MaterialTheme.colorScheme.secondary, Modifier.fillMaxWidth().height(34.dp), maxValue = 100f)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (far) {
                if (farInfo.battery >= 0) GlassCard(Modifier.fillMaxWidth().enterAnim(5), padding = PaddingValues(14.dp)) {
                    com.lalocf.cubehost.ui.components.CardHeader(Icons.Rounded.BatteryChargingFull, "Batería ${farInfo.battery}%" + if (farInfo.temp.isNotBlank()) " · ${farInfo.temp}" else "", if (farInfo.battery < 20 && !farInfo.charging) Palette.Bad else Palette.Ok, "${farInfo.name} · " + if (farInfo.charging) "cargando" else "sin cargar")
                }
            } else battery?.let { (lvl, temp) ->
                val tColor = when {
                    temp >= 44f -> Palette.Bad
                    temp >= 39f -> Palette.Warn
                    else -> Palette.Ok
                }
                GlassCard(Modifier.fillMaxWidth().enterAnim(5), padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.BatteryChargingFull, tColor, 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Batería $lvl% · ${String.format(java.util.Locale.US, "%.1f", temp)} °C", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (temp >= 42f) "El teléfono está caliente: baja la distancia de visión o los jugadores." else "Temperatura normal",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Cómo conectarse
            SectionTitle("Cómo entrar", Modifier.enterAnim(6)) {
                Text(
                    "Ver más", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(4.dp),
                )
            }
            GlassCard(Modifier.fillMaxWidth().enterAnim(7), onClick = { if (!far) nav.push(Route.Network) }) {
                val ips = if (far) listOfNotNull(farInfo.address.takeIf { it.isNotBlank() }?.let { com.lalocf.cubehost.tools.LocalAddress("", it, "Dirección que da ${farInfo.name}") }) else ips
                if (ips.isEmpty()) {
                    Text(if (far) "El otro aparato todavía no dice su dirección." else "No hay red. Conéctate a Wi-Fi o activa la zona Wi-Fi.", color = Palette.Warn, style = MaterialTheme.typography.bodySmall)
                }
                ips.take(3).forEachIndexed { i, a ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Wifi, MaterialTheme.colorScheme.primary, 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.ip, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(a.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { copyText(ctx, a.ip) }) { Icon(Icons.Rounded.ContentCopy, "Copiar", Modifier.size(20.dp)) }
                    }
                }
                if (!far && settings.duckDomain.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    val name = settings.duckDomain.removeSuffix(".duckdns.org") + ".duckdns.org"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Public, MaterialTheme.colorScheme.secondary, 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Nombre personalizado", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { copyText(ctx, name) }) { Icon(Icons.Rounded.ContentCopy, "Copiar", Modifier.size(20.dp)) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Bedrock: agrega un servidor con esta IP y puerto ${if (far) farInfo.port else settings.bedrockPort}. Java: IP:$javaPort.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
    }
    val partC: @Composable ColumnScope.() -> Unit = {
            val running = state == ServerState.RUNNING
            fun cmd(vararg c: String) = com.lalocf.cubehost.ui.components.CmdRunner.run(c.toList())
            // Atajos a pantallas
            SectionTitle("Atajos", Modifier.enterAnim(8))
            val primary = MaterialTheme.colorScheme.primary
            val secondary = MaterialTheme.colorScheme.secondary
            TileGrid(Modifier.enterAnim(9), minCell = 70.dp) {
                @Composable
                fun go(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, act: () -> Unit) = ActionTile(label, icon, act, tint = tint, raised = true, badge = 38.dp)
                go("Comandos", Icons.Rounded.Terminal, primary) { nav.push(Route.Commands) }
                go("Mundo", Icons.Rounded.Landscape, Palette.Ok) { nav.push(Route.WorldControl) }
                go("A distancia", Icons.Rounded.SettingsRemote, Palette.Info) { nav.push(Route.Remote) }
                go("Chat", GameIcons.Chat, Palette.Ok) { nav.push(Route.Chat) }
                if (!far) go("Convertir", Icons.Rounded.SwapHoriz, Palette.Bedrock) { nav.push(Route.Converter) }
                go("Forja", Icons.Rounded.Construction, Palette.Warn) { nav.push(Route.Forge()) }
                go("PvP", Icons.Rounded.SportsMma, Palette.Bad) { nav.push(Route.Pvp) }
                if (!far) go("Protección", GameIcons.ShieldHalf, Palette.Ok) { nav.push(Route.Protection) }
                if (!far) go("Webs", Icons.Rounded.Public, Palette.Info) { nav.push(Route.Content()) }
                if (!far) go("Terrenos", GameIcons.Pine, Palette.Ok) { nav.push(Route.Content(1)) }
                if (!far) go("Conectar", Icons.Rounded.Router, Palette.Info) { nav.push(Route.Network) }
                go("Jugadores", Icons.Rounded.Groups, Palette.Java) { nav.openTab(Tab.PLAYERS) }
                go("Reglas", Icons.Rounded.SportsEsports, Palette.Warn) { nav.push(Route.GameRules) }
                if (!far) go("Respaldos", Icons.Rounded.Inventory2, secondary) { nav.push(Route.Worlds) }
                if (!far) go("Propiedades", Icons.Rounded.Tune, primary) { nav.push(Route.Properties) }
                if (!far) go("Archivos", Icons.Rounded.Folder, Palette.Java) { nav.push(Route.Files) }
                if (!far) go("Energía", GameIcons.Speed, Palette.Bedrock) { nav.push(Route.Settings("energia")) }
                if (!far) go("Revisar", Icons.Rounded.MedicalServices, Palette.Bad) { nav.push(Route.Diagnostics) }
            }
            Spacer(Modifier.height(8.dp))

            SectionTitle("Acciones rápidas", Modifier.enterAnim(12))
            TileGrid(Modifier.enterAnim(13), minCell = 70.dp) {
                // Apagado: se ven atenuadas y al tocarlas dicen qué falta
                @Composable
                fun quick(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, act: () -> Unit) = ActionTile(
                    label, icon, { if (running) act() else UiBus.toast("Enciende el servidor para usar \"$label\"") },
                    if (running) Modifier else Modifier.alpha(0.55f), tint = tint, raised = true, badge = 38.dp,
                )
                quick("Guardar", Icons.Rounded.Save, primary) { cmd("save-all") }
                quick("Día", Icons.Rounded.WbSunny, Palette.Warn) { cmd("time set day") }
                quick("Noche", GameIcons.Moon, Palette.Info) { cmd("time set night") }
                quick("Despejar", Icons.Rounded.Cloud, Palette.Info) { cmd("weather clear 999999") }
                quick("Lluvia", Icons.Rounded.WaterDrop, Palette.Bedrock) { cmd("weather rain") }
                quick("Curar a todos", GameIcons.HeartPulse, Palette.Ok) { cmd("effect give @a instant_health 1 10 true", "effect give @a saturation 2 20 true") }
                if (!far) quick("Recargar skins", GameIcons.Hanger, Palette.Bedrock) { UiBus.toast(com.lalocf.cubehost.tools.Skins.refreshAll()) }
                quick("No perder cosas", GameIcons.Backpack, Palette.Ok) { cmd("gamerule ${com.lalocf.cubehost.tools.Mc.rule("keep_inventory", "keepInventory")} true") }
                quick("Limpiar suelo", Icons.Rounded.DeleteSweep, Palette.Warn) { cmd("kill @e[type=item]") }
                quick("Ver TPS", GameIcons.Speed, Palette.Info) { cmd("tps") }
                quick("Quién está", Icons.Rounded.Groups, Palette.Java) { cmd("list") }
                ActionTile(if (backupBusy != null) "Respaldando" else "Respaldo", Icons.Rounded.Archive, {
                    if (far) com.lalocf.cubehost.remote.RemoteClient.order("copia", "Respaldo creado") else scope.launch {
                        try {
                            val worlds = Backups.worlds().map { it.name }
                            if (worlds.isEmpty()) UiBus.toast("Aún no hay mundos para respaldar")
                            else {
                                Backups.create(worlds, "rapido"); UiBus.toast("Respaldo creado")
                            }
                        } catch (e: Exception) {
                            UiBus.toast("Error: ${e.message}")
                        }
                    }
                }, tint = secondary, raised = true, badge = 38.dp, busy = backupBusy != null)
            }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 110.dp)
    ) {
        // Encabezado
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp).enterAnim(0), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GradientText("CubeHost", MaterialTheme.typography.headlineMedium)
                Text(
                    if (far) "A distancia" else paper?.let { "Paper ${it.versionLabel}" } ?: "Servidor sin núcleo instalado",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { nav.push(Route.Settings()) }) {
                Icon(Icons.Rounded.Tune, "Ajustes")
            }
        }

        if (wide) {
            // Tableta u horizontal: dos columnas
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1.1f)) { partA(); partC() }
                Column(Modifier.weight(1f)) { partB() }
            }
        } else {
            partA()
            partB()
            partC()
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

