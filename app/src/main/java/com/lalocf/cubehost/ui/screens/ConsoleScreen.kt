package com.lalocf.cubehost.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.Issue
import com.lalocf.cubehost.server.IssueFix
import com.lalocf.cubehost.server.IssueLevel
import com.lalocf.cubehost.server.LogDoctor
import com.lalocf.cubehost.server.LogLevel
import com.lalocf.cubehost.server.LogLine
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.Tab
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.handleNotice
import com.lalocf.cubehost.ui.theme.Mono
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.delay

private data class Quick(val label: String, val cmd: String, val icon: ImageVector)

private val QUICK = listOf(
    Quick("Quién está", "list", GameIcons.AccountGroup), Quick("Rendimiento", "tps", GameIcons.Speed), Quick("Guardar", "save-all", Icons.Rounded.Save),
    Quick("Plugins", "plugins", GameIcons.Puzzle), Quick("De día", "time set day", Icons.Rounded.WbSunny), Quick("Despejar", "weather clear", Icons.Rounded.Cloud),
    Quick("Geyser", "geyser version", Icons.Rounded.PhoneAndroid), Quick("Lista blanca", "whitelist list", Icons.Rounded.VerifiedUser),
)

fun levelColor(l: LogLevel): Color = if (Palette.isDark) when (l) {
    LogLevel.INFO -> Color(0xFFCFD8E3)
    LogLevel.WARN -> Color(0xFFFBBF24)
    LogLevel.ERROR -> Color(0xFFF87171)
    LogLevel.CMD -> Color(0xFFA78BFA)
    LogLevel.SYSTEM -> Color(0xFF34D399)
    LogLevel.BEDROCK -> Color(0xFF22D3EE)
} else when (l) {
    LogLevel.INFO -> Color(0xFF1F2933)
    LogLevel.WARN -> Color(0xFFB45309)
    LogLevel.ERROR -> Color(0xFFDC2626)
    LogLevel.CMD -> Color(0xFF7C3AED)
    LogLevel.SYSTEM -> Color(0xFF047857)
    LogLevel.BEDROCK -> Color(0xFF0E7490)
}

private enum class Filter(val label: String) { ALL("Todo"), ERRORS("Errores"), WARNS("Avisos"), PLAYERS("Jugadores"), BEDROCK("Bedrock"), MINE("Mis comandos") }

private val playerRx = Regex("""joined the game|left the game|logged in with|lost connection|: <[^>]+>|issued server command""")

private fun matches(f: Filter, l: LogLine) = when (f) {
    Filter.ALL -> true
    Filter.ERRORS -> l.level == LogLevel.ERROR
    Filter.WARNS -> l.level == LogLevel.WARN
    Filter.PLAYERS -> playerRx.containsMatchIn(l.text)
    Filter.BEDROCK -> l.level == LogLevel.BEDROCK
    Filter.MINE -> l.level == LogLevel.CMD
}

private val headRx = Regex("""^\[(\d{2}:\d{2}):\d{2} [A-Z]+]:?\s*""")
private val srcRx = Regex("""^\[([^\]]{1,90})]\s*""")

/** Separa la hora y el plugin del mensaje, para que lo importante se lea primero. */
private fun split(l: LogLine): Triple<String, String?, String> {
    val h = headRx.find(l.text)
    val body = if (h != null) l.text.substring(h.range.last + 1) else l.text
    val s = if (h != null) srcRx.find(body) else null
    return Triple(h?.groupValues?.get(1) ?: "", s?.groupValues?.get(1)?.substringAfterLast('.'), if (s != null) body.substring(s.range.last + 1) else body)
}

fun issueColor(l: IssueLevel) = when (l) {
    IssueLevel.FATAL, IssueLevel.ERROR -> Palette.Bad
    IssueLevel.WARN -> Palette.Warn
    IssueLevel.NOTE -> Palette.Info
}

@Composable
fun ConsoleScreen(nav: Nav) {
    val logs by ServerManager.logs.collectAsState()
    val state by ServerManager.state.collectAsState()
    val issues by LogDoctor.issues.collectAsState()
    val tab = nav.consoleTab
    /** Línea a la que hay que saltar cuando se toca "Ver en la consola". */
    var jumpTo by remember { mutableStateOf<Long?>(null) }
    val real = issues.count { it.level != IssueLevel.NOTE }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("Consola", subtitle = "${logs.size} líneas" + if (real > 0) " · $real por revisar" else "") {
            Pill(state.label, color = stateColor(state))
            Spacer(Modifier.width(8.dp))
        }
        SegmentedTabs(listOf("En vivo", if (real > 0) "Problemas ($real)" else "Problemas"), tab, { nav.consoleTab = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        if (tab == 0) LiveTab(logs, state, jumpTo, { jumpTo = null })
        else ProblemsTab(issues, nav) { jumpTo = it.lineId; nav.consoleTab = 0 }
    }
}

@Composable
private fun ColumnScope.LiveTab(logs: List<LogLine>, state: ServerState, jumpTo: Long?, onJumped: () -> Unit) {
    val ctx = LocalContext.current
    val settings by Settings.state.collectAsState()
    val stage by ServerManager.bootStage.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var autoScroll by remember { mutableStateOf(jumpTo == null) }
    var marked by remember { mutableStateOf<Long?>(null) }
    val history = CmdRunner.history
    var historyIdx by remember { mutableIntStateOf(-1) }
    val list = rememberLazyListState()

    val shown = remember(logs, search, filter) {
        if (filter == Filter.ALL && search.isBlank()) logs else logs.filter { matches(filter, it) && (search.isBlank() || it.text.contains(search, true)) }
    }
    val atBottom by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
        }
    }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging, atBottom) { if (dragging) autoScroll = atBottom }
    LaunchedEffect(shown.lastOrNull()?.id, autoScroll) {
        if (autoScroll && shown.isNotEmpty()) list.scrollToItem(shown.size - 1)
    }
    LaunchedEffect(jumpTo) {
        if (jumpTo == null) return@LaunchedEffect
        autoScroll = false; filter = Filter.ALL; search = ""
        val i = logs.indexOfFirst { it.id == jumpTo }
        if (i >= 0) {
            marked = jumpTo
            delay(120)
            list.scrollToItem((i - 3).coerceAtLeast(0))
        } else com.lalocf.cubehost.core.UiBus.toast("Esa línea ya se borró de la consola")
        onJumped()
    }

    fun submit() {
        val c = input.trim().removePrefix("/")
        if (c.isEmpty()) return
        ServerManager.send(c)
        history.remove(c); history.add(0, c)
        historyIdx = -1; input = ""; autoScroll = true
    }

    // Filtros y herramientas
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Filter.entries.forEach { f ->
                SoftChip(
                    filter == f, { filter = f; autoScroll = true }, { Text(f.label) },
                    tint = when (f) { Filter.ERRORS -> Palette.Bad; Filter.WARNS -> Palette.Warn; Filter.BEDROCK -> Palette.Bedrock; Filter.PLAYERS -> Palette.Ok; else -> MaterialTheme.colorScheme.primary },
                )
            }
        }
        IconButton({ showSearch = !showSearch; if (!showSearch) search = "" }) { Icon(Icons.Rounded.Search, "Buscar", tint = if (showSearch) MaterialTheme.colorScheme.primary else Palette.TextDim) }
        IconButton({
            val text = shown.takeLast(400).joinToString("\n") { it.text }
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Compartir registro"))
        }) { Icon(Icons.Rounded.Share, "Compartir", tint = Palette.TextDim) }
        IconButton({ ServerManager.clearLogs() }) { Icon(Icons.Rounded.ClearAll, "Limpiar", tint = Palette.TextDim) }
    }
    AnimatedVisibility(showSearch, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        SearchField(search, { search = it }, Modifier.padding(horizontal = 12.dp).padding(top = 6.dp), "Buscar en la consola")
    }
    AnimatedVisibility(state == ServerState.STARTING, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        BootProgress(stage, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
    }
    Spacer(Modifier.height(8.dp))

    Box(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp))
            .background(Palette.Terminal).border(1.dp, Palette.Edge.copy(alpha = 0.08f), RoundedCornerShape(20.dp)),
    ) {
        if (shown.isEmpty()) EmptyState(
            Icons.Rounded.Terminal, if (logs.isEmpty()) "La consola está vacía" else "Nada por aquí",
            if (logs.isEmpty()) "Enciende el servidor y aquí verás todo lo que pasa en tiempo real." else "Prueba con otro filtro u otra búsqueda.",
            Modifier.align(Alignment.Center),
        ) else SelectionContainer {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(shown, key = { it.id }) { l -> LogRow(l, settings.consoleFontSize, l.id == marked) }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            !autoScroll && shown.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
        ) {
            SmallFloatingActionButton(
                onClick = { autoScroll = true; marked = null }, containerColor = MaterialTheme.colorScheme.primary, contentColor = Palette.OnAccent,
            ) { Icon(Icons.Rounded.VerticalAlignBottom, "Ir al final") }
        }
    }

    val on = state == ServerState.RUNNING || state == ServerState.STARTING
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QUICK.forEach { q -> SoftChip(false, { if (on) { ServerManager.send(q.cmd); autoScroll = true; filter = Filter.ALL } }, { Text(q.label) }, leadingIcon = { Icon(q.icon, null, Modifier.size(16.dp)) }, enabled = on) }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = if (com.lalocf.cubehost.ui.LocalWide.current) 12.dp else 88.dp).navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            input, { input = it }, Modifier.weight(1f), singleLine = true, enabled = on,
            placeholder = { Text(if (on) "Escribe un comando" else "Servidor apagado") },
            leadingIcon = { Text("/", fontFamily = Mono, fontSize = 18.sp, color = if (on) MaterialTheme.colorScheme.primary else Palette.TextDim) },
            trailingIcon = {
                IconButton({
                    if (history.isNotEmpty()) {
                        historyIdx = (historyIdx + 1) % history.size
                        input = history[historyIdx]
                    }
                }, enabled = on && history.isNotEmpty()) { Icon(Icons.Rounded.History, "Comandos anteriores") }
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { submit() }),
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.Card, focusedContainerColor = Palette.Card, disabledContainerColor = Palette.Card),
        )
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = { submit() }, enabled = on && input.isNotBlank(),
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = if (on && input.isNotBlank()) 1f else 0.3f)),
        ) { Icon(Icons.AutoMirrored.Rounded.Send, "Enviar", tint = Palette.OnAccent) }
    }
}

/** Barra de "qué está haciendo" mientras enciende. */
@Composable
fun BootProgress(stage: String, modifier: Modifier = Modifier) {
    val stuck by ServerManager.bootStuck.collectAsState()
    val pct = Regex("""(\d+) %""").find(stage)?.groupValues?.get(1)?.toFloatOrNull()
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stage.ifBlank { "Encendiendo" }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 1)
            if (stuck) Text("Va lento", style = MaterialTheme.typography.labelMedium, color = Palette.Warn)
        }
        Spacer(Modifier.height(6.dp))
        ProgressBar(pct?.div(100f) ?: -1f, color = if (stuck) Palette.Warn else MaterialTheme.colorScheme.primary)
        if (stuck) Text(
            "Lleva rato sin avanzar. Cierra otras apps para liberar RAM; si no avanza, la app lo reinicia sola con menos memoria.",
            style = MaterialTheme.typography.bodySmall, color = Palette.Warn, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun LogRow(l: LogLine, size: Int, marked: Boolean) {
    val c = levelColor(l.level)
    val strong = l.level == LogLevel.ERROR || l.level == LogLevel.WARN
    val (time, src, body) = remember(l.id) { split(l) }
    val markColor = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth()
            .background(if (marked) markColor.copy(alpha = 0.22f) else if (strong) c.copy(alpha = 0.07f) else Color.Transparent)
            .drawBehind { if (strong || l.level != LogLevel.INFO) drawRect(c, Offset.Zero, Size(3.dp.toPx(), this.size.height)) }
            .padding(start = 8.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Text(
            "${l.num}", Modifier.width((size * 2.6f).dp).padding(end = 6.dp), textAlign = TextAlign.End, fontFamily = Mono,
            fontSize = (size - 2).sp, lineHeight = (size + 5).sp, color = Palette.TextDim.copy(alpha = 0.6f), maxLines = 1,
        )
        Text(
            buildAnnotatedString {
                if (time.isNotEmpty()) withStyle(SpanStyle(color = Palette.TextDim.copy(alpha = 0.75f))) { append("$time ") }
                if (src != null) withStyle(SpanStyle(color = if (strong) c else Palette.Info, fontWeight = FontWeight.Bold)) { append("$src ") }
                append(body)
            },
            color = c, fontFamily = Mono, fontSize = size.sp, lineHeight = (size + 5).sp, modifier = Modifier.weight(1f),
        )
    }
}

// ----------------------------- Problemas -----------------------------

@Composable
private fun ColumnScope.ProblemsTab(issues: List<Issue>, nav: Nav, onSeeLine: (Issue) -> Unit) {
    var showNotes by rememberSaveable { mutableStateOf(false) }
    val sorted = issues.sortedWith(compareBy<Issue> { it.level.ordinal }.thenByDescending { it.time })
    val real = sorted.filter { it.level != IssueLevel.NOTE }
    val notes = sorted.filter { it.level == IssueLevel.NOTE }
    val bad = real.count { it.level == IssueLevel.FATAL || it.level == IssueLevel.ERROR }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "resumen") {
            GlassCard(Modifier.fillMaxWidth(), highlight = if (bad > 0) Palette.Bad else if (real.isNotEmpty()) Palette.Warn else Palette.Ok) {
                CardHeader(
                    if (real.isEmpty()) Icons.Rounded.CheckCircle else GameIcons.Alert,
                    when {
                        bad > 0 -> if (bad == 1) "1 error" else "$bad errores"
                        real.isNotEmpty() -> "Solo advertencias"
                        else -> "Todo en orden"
                    },
                    if (bad > 0) Palette.Bad else if (real.isNotEmpty()) Palette.Warn else Palette.Ok,
                    if (real.isEmpty()) "Aquí se explican los errores del servidor en cuanto aparecen." else "Toca un problema para ver qué significa y cómo se arregla.",
                )
            }
        }
        if (real.isNotEmpty()) item(key = "informe") {
            val ctx = LocalContext.current
            SoftButton("Compartir informe completo", Icons.Rounded.Share, { com.lalocf.cubehost.tools.Report.share(ctx) }, Modifier.fillMaxWidth())
        }
        items(real, key = { it.key }) { i -> IssueCard(i, nav) { onSeeLine(i) } }
        if (notes.isNotEmpty()) {
            item(key = "normales") {
                SoftButton(
                    if (showNotes) "Ocultar avisos normales" else "Ver ${notes.size} aviso${if (notes.size == 1) "" else "s"} que puedes ignorar",
                    if (showNotes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, { showNotes = !showNotes }, Modifier.fillMaxWidth(), tint = Palette.Info,
                )
            }
            if (showNotes) items(notes, key = { it.key }) { i -> IssueCard(i, nav) { onSeeLine(i) } }
        }
    }
}

@Composable
private fun IssueCard(i: Issue, nav: Nav, onSeeLine: () -> Unit) {
    val ctx = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val c = issueColor(i.level)
    GlassCard(Modifier.fillMaxWidth().animateContentSize(), onClick = { open = !open }, padding = PaddingValues(14.dp), highlight = if (open) c else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(when (i.level) { IssueLevel.FATAL -> GameIcons.Alert; IssueLevel.ERROR -> Icons.Rounded.Error; IssueLevel.WARN -> Icons.Rounded.Warning; IssueLevel.NOTE -> Icons.Rounded.Info }, c, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(i.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "Línea ${i.line}" + (if (i.count > 1) " · se repitió ${i.count} veces" else "") + " · ${i.source}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                )
            }
            if (i.count > 1) Box(Modifier.clip(CircleShape).background(c.copy(alpha = 0.18f)).padding(horizontal = 9.dp, vertical = 4.dp)) { Text("${i.count}", color = c, style = MaterialTheme.typography.labelMedium) }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Palette.TextDim)
        }
        if (open) {
            Spacer(Modifier.height(12.dp))
            Text("Qué pasa", style = MaterialTheme.typography.labelMedium, color = c)
            Text(i.meaning, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text("Qué hacer", style = MaterialTheme.typography.labelMedium, color = Palette.Ok)
            Text(i.solution, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Terminal).border(1.dp, Palette.Edge.copy(alpha = 0.08f), RoundedCornerShape(12.dp)).padding(10.dp)) {
                Text("Línea ${i.line} · ${Fmt.time12(i.time)}", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                Text(i.text, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp, color = c, maxLines = 6)
                i.detail.filter { it.contains("Caused by") || !it.startsWith("at ") }.take(3).forEach { Text(it, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp, color = Palette.TextDim, maxLines = 3) }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("Ver en la consola", Icons.Rounded.Terminal, onSeeLine)
                if (i.fix != IssueFix.NONE) SoftButton(i.fix.label, Icons.Rounded.Build, { runFix(i.fix, nav, ctx) }, tint = Palette.Ok)
                SoftButton("Copiar", Icons.Rounded.ContentCopy, { copyText(ctx, (listOf("[Línea ${i.line}] ${i.text}") + i.detail).joinToString("\n"), "Error") }, tint = Palette.TextDim)
            }
        }
    }
}

private fun runFix(f: IssueFix, nav: Nav, ctx: android.content.Context) {
    when (f) {
        IssueFix.RAM -> nav.push(Route.Settings("energia"))
        IssueFix.PLUGINS -> { nav.pluginsSection = 0; nav.openTab(Tab.PLUGINS) }
        IssueFix.UPDATES -> { nav.pluginsSection = 1; nav.openTab(Tab.PLUGINS) }
        IssueFix.DIAGNOSE -> nav.push(Route.Diagnostics)
        IssueFix.BATTERY -> nav.handleNotice(ctx, com.lalocf.cubehost.tools.NoticeAction.BATTERY)
        IssueFix.WORLDS -> nav.push(Route.Worlds)
        IssueFix.PROPS -> nav.push(Route.Properties)
        IssueFix.RESTART -> ServerManager.restart()
        IssueFix.PROTECTION -> nav.push(Route.Protection)
        IssueFix.NONE -> {}
    }
}
