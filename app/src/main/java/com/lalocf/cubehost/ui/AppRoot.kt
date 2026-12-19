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
    data object Settings : Route
    data object Help : Route
    data object Diagnostics : Route
    data object GameRules : Route
    data object Commands : Route
    data object WorldControl : Route
    data object Converter : Route
    data class Forge(val tab: Int = 0) : Route
    data object Pvp : Route
    data object Protection : Route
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
        com.lalocf.cubehost.tools.NoticeAction.CONNECTION -> { goTab(Tab.TOOLS); push(Route.Network) }
        com.lalocf.cubehost.tools.NoticeAction.PLUGINS -> { pluginsSection = 2; goTab(Tab.PLUGINS) }
        com.lalocf.cubehost.tools.NoticeAction.RESTART -> ServerManager.restart()
        com.lalocf.cubehost.tools.NoticeAction.DIAGNOSTICS -> { goTab(Tab.TOOLS); push(Route.Diagnostics) }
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

/** Navegación sencilla con animaciones: pestañas + pila de pantallas. */
class Nav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Route>()
    var pluginsSection by mutableStateOf(0)

    fun push(r: Route) {
        stack.add(r)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeAt(stack.size - 1); return true
    }

    fun goTab(t: Tab) {
        stack.clear(); tab = t
    }
}

private data class Screen(val tab: Tab, val route: Route?, val depth: Int)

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

    BackHandler(enabled = nav.stack.isNotEmpty() || nav.tab != Tab.HOME) {
        if (!nav.pop()) nav.tab = Tab.HOME
    }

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
    // Encender al abrir la app (si el usuario lo activó)
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        if (Settings.current.autoStartOnOpen && !ServerManager.isActive && ServerManager.readiness() == null) {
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

    val screen = Screen(nav.tab, nav.stack.lastOrNull(), nav.stack.size)
    // Tableta o teléfono en horizontal: menú lateral y pantallas en columnas
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val playersCount = ServerManager.players.collectAsState().value.size
    val badges = mapOf(Tab.PLUGINS to (entries.count { it.hasUpdate } + pending.size), Tab.PLAYERS to playersCount)
    androidx.compose.runtime.CompositionLocalProvider(LocalWide provides wide) {
    Row(Modifier.fillMaxSize()) {
    if (wide) SideRail(nav.tab, badges, state == ServerState.RUNNING) { nav.goTab(it) }
    Box(Modifier.weight(1f).fillMaxSize()) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = { transitionFor(initialState, targetState) },
            contentKey = { "${it.tab}-${it.depth}-${it.route}" },
            label = "nav",
            modifier = Modifier.fillMaxSize(),
        ) { s ->
            Box(Modifier.fillMaxSize()) {
                when (val r = s.route) {
                    null -> when (s.tab) {
                        Tab.HOME -> DashboardScreen(nav)
                        Tab.CONSOLE -> ConsoleScreen()
                        Tab.PLAYERS -> PlayersScreen(onForge = { who, t ->
                            com.lalocf.cubehost.tools.ItemForge.presetTarget.value = who
                            nav.goTab(Tab.TOOLS); nav.push(Route.Forge(t))
                        }, onPvp = { nav.goTab(Tab.TOOLS); nav.push(Route.Pvp) })
                        Tab.PLUGINS -> PluginsScreen(nav)
                        Tab.TOOLS -> ToolsScreen(nav)
                    }
                    Route.Properties -> PropertiesScreen(onBack = { nav.pop() })
                    Route.Worlds -> WorldsScreen(onBack = { nav.pop() })
                    Route.Files -> FilesScreen(onBack = { nav.pop() }, onEdit = { nav.push(Route.Editor(it)) })
                    is Route.Editor -> EditorScreen(r.path, onBack = { nav.pop() })
                    Route.Network -> NetworkScreen(onBack = { nav.pop() })
                    Route.Settings -> SettingsScreen(onBack = { nav.pop() })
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
                    Route.Protection -> com.lalocf.cubehost.ui.screens.ProtectionScreen(onBack = { nav.pop() })
                    Route.Pvp -> com.lalocf.cubehost.ui.screens.PvpScreen(onBack = { nav.pop() }, onForge = { nav.push(Route.Forge(0)) })
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = nav.stack.isEmpty() && !wide,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            BottomBar(
                current = nav.tab,
                badges = badges,
                running = state == ServerState.RUNNING,
                onSelect = { nav.goTab(it) },
            )
        }

        SnackbarHost(
            snack,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (nav.stack.isEmpty() && !wide) 90.dp else 16.dp),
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
                        "(límite de procesos o ahorro de batería).\n\n" +
                        "1. En Ajustes del teléfono quita la optimización de batería a CubeHost.\n" +
                        "2. Android 12+: en Opciones de desarrollador activa \"Desactivar restricciones de procesos secundarios\".\n" +
                        "3. Si no aparece, conecta a una PC y ejecuta:\n" +
                        "adb shell settings put global settings_enable_monitor_phantom_procs false",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = { TextButton(onClick = { killedDialog = null }) { Text("Entendido") } },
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
