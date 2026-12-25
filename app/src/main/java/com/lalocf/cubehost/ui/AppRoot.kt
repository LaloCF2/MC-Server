package com.lalocf.cubehost.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerEvent
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.components.AuroraBackground
import com.lalocf.cubehost.ui.screens.ConsoleScreen
import com.lalocf.cubehost.ui.screens.DashboardScreen
import com.lalocf.cubehost.ui.screens.EditorScreen
import com.lalocf.cubehost.ui.screens.FilesScreen
import com.lalocf.cubehost.ui.screens.HelpScreen
import com.lalocf.cubehost.ui.screens.NetworkScreen
import com.lalocf.cubehost.ui.screens.PlayersScreen
import com.lalocf.cubehost.ui.screens.PluginsScreen
import com.lalocf.cubehost.ui.screens.PropertiesScreen
import com.lalocf.cubehost.ui.screens.SettingsScreen
import com.lalocf.cubehost.ui.screens.SetupScreen
import com.lalocf.cubehost.ui.screens.ToolsScreen
import com.lalocf.cubehost.ui.screens.WorldsScreen
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.launch

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Rounded.Dashboard),
    CONSOLE("Consola", Icons.Rounded.Terminal),
    PLAYERS("Jugadores", Icons.Rounded.Groups),
    PLUGINS("Plugins", Icons.Rounded.Extension),
    TOOLS("Más", Icons.Rounded.Widgets),
}

sealed interface Route {
    data object Properties : Route
    data object Worlds : Route
    data object Files : Route
    data class Editor(val path: String) : Route
    data object Network : Route
    data class Settings(val section: String? = null) : Route
    data object Help : Route
    data object Diagnostics : Route
    data object GameRules : Route
    data object Commands : Route
    data object WorldControl : Route
    data object Converter : Route
    data class Forge(val tab: Int = 0) : Route
    data object Pvp : Route
    data object Protection : Route
    data object Remote : Route
    data object Chat : Route
    data object Visits : Route
    data class Player(val name: String) : Route
    data class Content(val tab: Int = 0) : Route
    data class Browser(val url: String, val title: String, val seed: String? = null) : Route
}

/** Qué hacer cuando el usuario toca el botón de un aviso. */
fun Nav.handleNotice(ctx: android.content.Context, action: com.lalocf.cubehost.tools.NoticeAction) {
    when (action) {
        com.lalocf.cubehost.tools.NoticeAction.BATTERY,
        com.lalocf.cubehost.tools.NoticeAction.BACKGROUND,
        com.lalocf.cubehost.tools.NoticeAction.APP_SETTINGS -> com.lalocf.cubehost.tools.Notices.open(ctx, action)
        com.lalocf.cubehost.tools.NoticeAction.NATIVES -> com.lalocf.cubehost.core.AppScope.launch {
            try {
                UiBus.toast(com.lalocf.cubehost.runtime.WebRtcNatives.ensure(force = true))
                if (ServerManager.isActive) UiBus.toast("Reinicia el servidor para que Bedrock pueda entrar")
            } catch (e: Exception) {
                UiBus.toast(e.message ?: "Error")
            }
        }
        com.lalocf.cubehost.tools.NoticeAction.CONNECTION -> push(Route.Network)
        com.lalocf.cubehost.tools.NoticeAction.PLUGINS -> { pluginsSection = 2; openTab(Tab.PLUGINS) }
        com.lalocf.cubehost.tools.NoticeAction.PROBLEMS -> { consoleTab = 1; openTab(Tab.CONSOLE) }
        com.lalocf.cubehost.tools.NoticeAction.RESTART -> ServerManager.restart()
        com.lalocf.cubehost.tools.NoticeAction.DIAGNOSTICS -> push(Route.Diagnostics)
        com.lalocf.cubehost.tools.NoticeAction.WHITELIST_OFF -> {
            com.lalocf.cubehost.server.Whitelist.disable()
            UiBus.toast("Lista blanca desactivada: ahora puede entrar cualquiera")
        }
        com.lalocf.cubehost.tools.NoticeAction.ALLOW_LAST -> ServerManager.whitelistKick.value?.let {
            UiBus.toast(com.lalocf.cubehost.server.Whitelist.allow(it))
        }
        com.lalocf.cubehost.tools.NoticeAction.NONE -> {}
    }
}

/** Pantallas que necesitan los archivos del servidor: a distancia no se pueden usar. */
private fun fileScreen(r: Route?): String? = when (r) {
    Route.Properties -> "Propiedades"; Route.Worlds -> "Mundos"; Route.Files, is Route.Editor -> "Archivos"; Route.Network -> "Formas de jugar"
    Route.Diagnostics -> "Diagnóstico"; Route.Protection -> "Protección"; Route.Converter -> "Convertidor"; is Route.Content, is Route.Browser -> "Webs y contenido"
    is Route.Settings -> when (r.section) { "energia", "servidor", "automatico", "nombre", "fino", "bedrock", "control", "version", "horario" -> "Ajustes del servidor"; else -> null }
    else -> null
}

/** Un lugar de la app: una pestaña, o una pantalla abierta desde esa pestaña. */
data class Place(val tab: Tab, val route: Route?, val id: Int)

/**
 * Navegación con historial de verdad: "atrás" siempre regresa al lugar exacto desde donde se entró
 * (Inicio, Jugadores, la ficha de alguien…) y cada lugar recuerda hasta dónde se había deslizado.
 */
class Nav {
    private var ids = 0
    val history = mutableStateListOf(Place(Tab.HOME, null, 0))
    /** Lugares que ya se cerraron: su memoria se borra después de la animación. */
    val closed = mutableStateListOf<Int>()
    var pluginsSection by mutableStateOf(0)
    /** 0 = en vivo, 1 = problemas. */
    var consoleTab by mutableStateOf(0)

    val current: Place get() = history.last()
    val canGoBack get() = history.size > 1

    /** Abre una pantalla encima de donde estás. */
    fun push(r: Route) {
        // Un doble toque no debe abrir la misma pantalla dos veces
        if (current.route == r) return
        history.add(Place(current.tab, r, ++ids))
    }

    /** Pasa a otra pestaña desde un atajo; "atrás" regresa a donde estabas. */
    fun openTab(t: Tab) {
        if (current.tab == t && current.route == null) return
        history.add(Place(t, null, ++ids))
    }

    /** Toque en el menú de abajo: empieza de cero en esa pestaña. */
    fun selectTab(t: Tab) {
        if (current.tab == t && current.route == null) return
        while (history.size > 1) closed.add(history.removeAt(history.size - 1).id)
        if (t != Tab.HOME) history.add(Place(t, null, ++ids))
    }

    /** Inicio desde cero, arriba del todo (al cambiar de servidor). */
    fun restart() {
        closed.addAll(history.map { it.id }); history.clear(); history.add(Place(Tab.HOME, null, ++ids))
    }

    fun pop(): Boolean {
        if (history.size <= 1) return false
        closed.add(history.removeAt(history.size - 1).id)
        return true
    }
}

private data class Screen(val place: Place, val depth: Int) {
    val tab get() = place.tab
    val route get() = place.route
}

@Composable
fun AppRoot() {
    val settings by Settings.state.collectAsState()
    AuroraBackground {
        AnimatedContent(
            targetState = settings.setupDone,
            transitionSpec = {
                (fadeIn(tween(600)) + scaleIn(initialScale = 0.94f, animationSpec = tween(600))) togetherWith
                    (fadeOut(tween(300)) + scaleOut(targetScale = 1.04f, animationSpec = tween(300)))
            },
            label = "setup",
        ) { done ->
            if (done) MainScaffold() else SetupScreen()
        }
        val setup = settings.setupDone
        if (!setup) com.lalocf.cubehost.ui.screens.RemoteInboxDialog {}
    }
}

@Composable
private fun MainScaffold() {
    val nav = remember { Nav() }
    val snack = remember { SnackbarHostState() }
    val state by ServerManager.state.collectAsState()
    val settings by Settings.state.collectAsState()
    val entries by UpdateRepository.entries.collectAsState()
    val pending by UpdateRepository.pendingIds.collectAsState()
    var killedDialog by remember { mutableStateOf<Int?>(null) }
    var wlDialog by remember { mutableStateOf<com.lalocf.cubehost.server.WhitelistKick?>(null)}

    BackHandler(enabled = nav.canGoBack) { nav.pop() }
    com.lalocf.cubehost.ui.screens.RemoteInboxDialog {}
    val far = com.lalocf.cubehost.remote.RemoteStore.state.collectAsState().value.using.isNotEmpty()
    val using = com.lalocf.cubehost.remote.RemoteStore.state.collectAsState().value.using
    var shownFor by remember { mutableStateOf(using) }
    LaunchedEffect(using) { if (using != shownFor) { shownFor = using; nav.restart() } }
    val resumed by UiBus.resumeTick.collectAsState()
    LaunchedEffect(resumed) { com.lalocf.cubehost.remote.RemoteClient.wake() }

    // Mantener pantalla encendida si el usuario lo pidió y el servidor está activo
    val view = LocalView.current
    LaunchedEffect(settings.keepScreenOn, state) {
        view.keepScreenOn = settings.keepScreenOn && state != ServerState.STOPPED && state != ServerState.CRASHED
    }

    LaunchedEffect(Unit) { UiBus.messages.collect { snack.showSnackbar(it) } }
    LaunchedEffect(Unit) {
        ServerManager.events.collect { e ->
            when (e) {
                is ServerEvent.Message -> snack.showSnackbar(e.text)
                is ServerEvent.Killed -> killedDialog = e.code
                is ServerEvent.WhitelistBlocked -> wlDialog = e.kick
                is ServerEvent.PlayerJoined -> snack.showSnackbar("${e.name} entró al servidor")
                is ServerEvent.PlayerLeft -> {}
            }
        }
    }
    // La primera vez que se enciende, preguntar directo por la batería (Permitir o Rechazar)
    LaunchedEffect(state) {
        // Si ya volvió a encender, el aviso de que Android lo cerró sobra
        if (state == ServerState.RUNNING) killedDialog = null
        if (state == ServerState.STARTING && !Settings.current.batteryAsked && !ServerManager.remote) {
            Settings.update { it.copy(batteryAsked = true) }
            if (!com.lalocf.cubehost.tools.Notices.power(view.context).ignoringOptimizations) com.lalocf.cubehost.tools.Notices.askBattery(view.context)
        }
    }
    // Encender al abrir la app (si el usuario lo activó)
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        if (Settings.current.autoStartOnOpen && !ServerManager.remote && !ServerManager.isActive && ServerManager.readiness() == null) {
            ServerManager.start(appCtx)
        }
    }
    // Revisión de actualizaciones al abrir la app (máximo cada 3 h)
    LaunchedEffect(Unit) {
        if (settings.autoCheckUpdates && System.currentTimeMillis() - settings.lastUpdateCheck > 3 * 3600_000L) {
            try {
                UpdateRepository.checkAll()
            } catch (_: Exception) {
            }
        } else if (entries.isEmpty()) {
            try {
                UpdateRepository.checkAll()
            } catch (_: Exception) {
            }
        }
    }

    val screen = Screen(nav.current, nav.history.size)
    // Guarda el estado (deslizamiento, pestaña, texto) de cada pantalla mientras hay otra encima
    val memory = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect(nav.closed.size) {
        if (nav.closed.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        nav.closed.toList().forEach { memory.removeState(it) }
        nav.closed.clear()
    }
    // Tableta o teléfono en horizontal: menú lateral y pantallas en columnas
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val playersCount = ServerManager.players.collectAsState().value.size
    val badges = mapOf(Tab.PLUGINS to (if (far) 0 else entries.count { it.hasUpdate } + pending.size), Tab.PLAYERS to playersCount)
    androidx.compose.runtime.CompositionLocalProvider(LocalWide provides wide) {
    Row(Modifier.fillMaxSize()) {
    if (wide) SideRail(nav.current.tab, badges, state == ServerState.RUNNING) { nav.selectTab(it) }
    Box(Modifier.weight(1f).fillMaxSize()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = { transitionFor(initialState, targetState) },
            contentKey = { it.place.id },
            label = "nav",
            modifier = Modifier.fillMaxSize(),
        ) { s ->
            memory.SaveableStateProvider(s.place.id) { Box(Modifier.fillMaxSize()) {
                val blocked = if (far) fileScreen(s.route) else null
                if (blocked != null) com.lalocf.cubehost.ui.screens.NotFromHere(blocked) { nav.pop() }
                else when (val r = s.route) {
                    null -> when (s.tab) {
                        Tab.HOME -> DashboardScreen(nav)
                        Tab.CONSOLE -> ConsoleScreen(nav)
                        Tab.PLAYERS -> PlayersScreen(nav)
                        Tab.PLUGINS -> if (far) com.lalocf.cubehost.ui.screens.NotFromHere("Plugins", null) else PluginsScreen(nav)
                        Tab.TOOLS -> ToolsScreen(nav)
                    }
                    Route.Properties -> PropertiesScreen(onBack = { nav.pop() })
                    Route.Worlds -> WorldsScreen(onBack = { nav.pop() })
                    Route.Files -> FilesScreen(onBack = { nav.pop() }, onEdit = { nav.push(Route.Editor(it)) })
                    is Route.Editor -> EditorScreen(r.path, onBack = { nav.pop() })
                    Route.Network -> NetworkScreen(onBack = { nav.pop() })
                    is Route.Settings -> SettingsScreen(nav, r.section, onBack = { nav.pop() })
                    Route.Help -> HelpScreen(onBack = { nav.pop() })
                    Route.Diagnostics -> com.lalocf.cubehost.ui.screens.DiagnosticsScreen(nav, onBack = { nav.pop() })
                    Route.GameRules -> com.lalocf.cubehost.ui.screens.GameRulesScreen(onBack = { nav.pop() })
                    Route.Commands -> com.lalocf.cubehost.ui.screens.CommandsScreen(onBack = { nav.pop() })
                    Route.WorldControl -> com.lalocf.cubehost.ui.screens.WorldControlScreen(nav, onBack = { nav.pop() })
                    Route.Converter -> com.lalocf.cubehost.ui.screens.ConverterScreen(onBack = { nav.pop() })
                    is Route.Forge -> com.lalocf.cubehost.ui.screens.ForgeScreen(onBack = { nav.pop() }, initialTab = r.tab)
                    is Route.Content -> com.lalocf.cubehost.ui.screens.ContentScreen(
                        onBack = { nav.pop() }, onOpenUrl = { u, t, sd -> nav.push(Route.Browser(u, t, sd)) }, initialTab = r.tab,
                    )
                    is Route.Browser -> com.lalocf.cubehost.ui.screens.BrowserScreen(r.url, r.title, r.seed, onBack = { nav.pop() })
                    Route.Remote -> com.lalocf.cubehost.ui.screens.RemoteScreen(nav, onBack = { nav.pop() })
                    Route.Chat -> com.lalocf.cubehost.ui.screens.ChatScreen(onBack = { nav.pop() })
                    Route.Visits -> com.lalocf.cubehost.ui.screens.VisitsScreen(onBack = { nav.pop() })
                    Route.Protection -> com.lalocf.cubehost.ui.screens.ProtectionScreen(onBack = { nav.pop() })
                    Route.Pvp -> com.lalocf.cubehost.ui.screens.PvpScreen(onBack = { nav.pop() }, onForge = { nav.push(Route.Forge(0)) })
                    is Route.Player -> com.lalocf.cubehost.ui.screens.PlayerScreen(r.name, nav, onBack = { nav.pop() })
                }
            } }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = nav.current.route == null && !wide,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            BottomBar(
                current = nav.current.tab,
                badges = badges,
                running = state == ServerState.RUNNING,
                onSelect = { nav.selectTab(it) },
            )
        }

        SnackbarHost(
            snack,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (nav.current.route == null && !wide) 90.dp else 16.dp),
        ) { data ->
            Snackbar(data, containerColor = Palette.CardHi, contentColor = Palette.Text, shape = RoundedCornerShape(16.dp))
        }
    }

    }
    }

    wlDialog?.let { k ->
        AlertDialog(
            onDismissRequest = { wlDialog = null },
            containerColor = Palette.CardHi,
            title = { Text("${k.name} intentó entrar") },
            text = {
                Text(
                    "El servidor lo sacó porque la lista blanca está activa (\"You are not whitelisted on this server!\").\n\n" +
                        "• Permitir: solo ${k.name} podrá entrar además de los que ya están en la lista.\n" +
                        "• Desactivar lista blanca: puede entrar cualquiera que tenga tu IP." +
                        if (k.bedrock) "\n\nEs jugador de Bedrock, se agrega con Floodgate." else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { UiBus.toast(com.lalocf.cubehost.server.Whitelist.allow(k)); wlDialog = null }) { Text("Permitir a ${k.name}") }
            },
            dismissButton = {
                TextButton(onClick = {
                    com.lalocf.cubehost.server.Whitelist.disable()
                    UiBus.toast("Lista blanca desactivada")
                    wlDialog = null
                }) { Text("Desactivar lista blanca") }
            },
        )
    }

    killedDialog?.let { code ->
        AlertDialog(
            onDismissRequest = { killedDialog = null },
            containerColor = Palette.CardHi,
            title = { Text("Android cerró el servidor") },
            text = {
                Text(
                    "El proceso terminó con código $code, que normalmente significa que Android lo mató " +
                        "(poca RAM libre, límite de procesos o ahorro de batería).\n\n" +
                        "1. Toca \"Permitir batería\" aquí abajo y acepta.\n" +
                        "2. Android 12+: en Opciones de desarrollador activa \"Desactivar restricciones de procesos secundarios\".\n" +
                        "3. Si no aparece, conecta a una PC y ejecuta:\n" +
                        "adb shell settings put global settings_enable_monitor_phantom_procs false",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = { TextButton(onClick = { killedDialog = null }) { Text("Entendido") } },
            dismissButton = {
                if (!com.lalocf.cubehost.tools.Notices.power(view.context).ignoringOptimizations) TextButton(onClick = {
                    com.lalocf.cubehost.tools.Notices.askBattery(view.context); killedDialog = null
                }) { Text("Permitir batería") }
            },
        )
    }
}

private fun androidx.compose.animation.AnimatedContentTransitionScope<Screen>.transitionFor(from: Screen, to: Screen): ContentTransform {
    val spec = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
    return when {
        to.depth > from.depth ->
            (slideInHorizontally(spec) { it / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(spec) { -it / 8 } + fadeOut(tween(200)))
        to.depth < from.depth ->
            (slideInHorizontally(spec) { -it / 8 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(spec) { it / 3 } + fadeOut(tween(200)))
        else -> {
            val dir = if (to.tab.ordinal > from.tab.ordinal) 1 else -1
            (slideInHorizontally(spec) { dir * it / 5 } + fadeIn(tween(280))) togetherWith
                (slideOutHorizontally(spec) { -dir * it / 8 } + fadeOut(tween(180)))
        }
    }
}

/** true en tabletas y en horizontal (ancho de 600 dp o más). */
val LocalWide = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Menú lateral para pantallas anchas. */
@Composable
private fun SideRail(current: Tab, badges: Map<Tab, Int>, running: Boolean, onSelect: (Tab) -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
            .width(92.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Palette.CardHi.copy(alpha = 0.97f), Palette.Card.copy(alpha = 0.97f))))
            .border(1.dp, Palette.Edge.copy(alpha = 0.08f), RoundedCornerShape(28.dp))
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Dashboard, null, tint = Palette.OnAccent) }
        Spacer(Modifier.height(10.dp))
        Tab.entries.forEach { t ->
            val selected = t == current
            val primary = MaterialTheme.colorScheme.primary
            val scale by animateFloatAsState(if (selected) 1f else 0.94f, spring(dampingRatio = 0.6f), label = "rail")
            androidx.compose.foundation.layout.Column(
                Modifier
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) primary.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, null) { onSelect(t) }
                    .padding(horizontal = 6.dp, vertical = 10.dp)
                    .width(72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Icon(t.icon, t.label, tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                    val n = badges[t] ?: 0
                    if (n > 0) {
                        Badge(
                            Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = 14f; translationY = -10f },
                            containerColor = if (t == Tab.PLUGINS) Palette.Warn else primary, contentColor = Palette.OnAccent,
                        ) { Text(n.toString()) }
                    }
                    if (t == Tab.HOME && running) {
                        Box(Modifier.align(Alignment.BottomEnd).size(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Ok))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BottomBar(current: Tab, badges: Map<Tab, Int>, running: Boolean, onSelect: (Tab) -> Unit) {
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(Palette.CardHi.copy(alpha = 0.97f), Palette.Card.copy(alpha = 0.97f))))
            .border(1.dp, Palette.Edge.copy(alpha = 0.08f), RoundedCornerShape(26.dp))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Tab.entries.forEach { t ->
            val selected = t == current
            val scale by animateFloatAsState(if (selected) 1.0f else 0.92f, spring(dampingRatio = 0.6f), label = "tabScale")
            val primary = MaterialTheme.colorScheme.primary
            Row(
                Modifier
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selected) primary.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, null) { onSelect(t) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Icon(
                        t.icon, t.label,
                        tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    val n = badges[t] ?: 0
                    if (n > 0) {
                        Badge(
                            Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = 14f; translationY = -10f },
                            containerColor = if (t == Tab.PLUGINS) Palette.Warn else primary,
                            contentColor = Palette.OnAccent,
                        ) { Text(n.toString()) }
                    }
                    if (t == Tab.HOME && running) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Ok)
                        )
                    }
                }
                AnimatedVisibility(
                    visible = selected,
                    enter = expandHorizontally(spring(dampingRatio = 0.8f)) + fadeIn(),
                    exit = shrinkHorizontally(spring(dampingRatio = 0.9f)) + fadeOut(),
                ) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        Text(t.label, color = primary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}
