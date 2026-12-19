package com.lalocf.cubehost.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.LogLevel
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.components.EmptyState
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.stateColor
import com.lalocf.cubehost.ui.theme.Mono
import com.lalocf.cubehost.ui.theme.Palette

private val QUICK = listOf(
    "list", "tps", "save-all", "time set day", "weather clear", "difficulty normal",
    "gamerule keepInventory true", "gamerule playersSleepingPercentage 0", "whitelist list", "geyser version", "plugins",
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

@Composable
fun ConsoleScreen() {
    val ctx = LocalContext.current
    val logs by ServerManager.logs.collectAsState()
    val state by ServerManager.state.collectAsState()
    val settings by Settings.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var onlyProblems by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(true) }
    val history = remember { mutableStateListOf<String>() }
    var historyIdx by remember { mutableIntStateOf(-1) }
    val list = rememberLazyListState()

    val shown by remember(logs, search, onlyProblems) {
        derivedStateOf {
            logs.filter { l ->
                (!onlyProblems || l.level == LogLevel.WARN || l.level == LogLevel.ERROR) &&
                    (search.isBlank() || l.text.contains(search, ignoreCase = true))
            }
        }
    }
    val atBottom by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 2
        }
    }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging, atBottom) { if (dragging) autoScroll = atBottom }
    LaunchedEffect(shown.size, autoScroll) {
        if (autoScroll && shown.isNotEmpty()) list.scrollToItem(shown.size - 1)
    }

    fun submit() {
        val c = input.trim()
        if (c.isEmpty()) return
        ServerManager.send(c)
        history.remove(c); history.add(c)
        historyIdx = -1
        input = ""
        autoScroll = true
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("Consola", subtitle = "${logs.size} líneas") {
            Pill(state.label, color = stateColor(state))
            IconButton(onClick = { showSearch = !showSearch }) { Icon(Icons.Rounded.Search, "Buscar") }
            IconButton(onClick = {
                val text = logs.takeLast(400).joinToString("\n") { it.text }
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Compartir registro"))
            }) { Icon(Icons.Rounded.Share, "Compartir") }
            IconButton(onClick = { ServerManager.clearLogs() }) { Icon(Icons.Rounded.ClearAll, "Limpiar") }
        }
        AnimatedVisibility(showSearch, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    search, { search = it }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Buscar en la consola") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Rounded.Close, null) } },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                FilterChip(
                    onlyProblems, { onlyProblems = !onlyProblems }, label = { Text("Errores") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Bad.copy(alpha = 0.2f), selectedLabelColor = Palette.Bad),
                )
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Palette.Terminal)
                .border(1.dp, Palette.Edge.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
        ) {
            if (shown.isEmpty()) {
                EmptyState(
                    Icons.Rounded.Terminal,
                    if (logs.isEmpty()) "La consola está vacía" else "Sin resultados",
                    if (logs.isEmpty()) "Inicia el servidor y aquí verás todo lo que pasa en tiempo real." else "Prueba con otra búsqueda.",
                    Modifier.align(Alignment.Center),
                )
            } else {
                SelectionContainer {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        items(shown, key = { it.id }) { l ->
                            Text(
                                l.text,
                                color = levelColor(l.level),
                                fontFamily = Mono,
                                fontSize = settings.consoleFontSize.sp,
                                lineHeight = (settings.consoleFontSize + 4).sp,
                                modifier = Modifier.padding(vertical = 1.dp),
                            )
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                !autoScroll && shown.isNotEmpty(),
                enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = { autoScroll = true },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = Palette.OnAccent,
                ) { Icon(Icons.Rounded.VerticalAlignBottom, "Al final") }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QUICK.forEach { q ->
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                        .clickable { input = q }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(q, color = MaterialTheme.colorScheme.primary, fontFamily = Mono, fontSize = 12.sp)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 96.dp)
                .navigationBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                IconButton(onClick = {
                    if (history.isNotEmpty()) {
                        historyIdx = if (historyIdx < 0) history.size - 1 else (historyIdx - 1).coerceAtLeast(0)
                        input = history[historyIdx]
                    }
                }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, "Anterior") }
                IconButton(onClick = {
                    if (historyIdx >= 0) {
                        historyIdx++
                        if (historyIdx >= history.size) {
                            historyIdx = -1; input = ""
                        } else input = history[historyIdx]
                    }
                }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, "Siguiente") }
            }
            OutlinedTextField(
                input, { input = it }, Modifier.weight(1f),
                singleLine = true,
                enabled = state == ServerState.RUNNING || state == ServerState.STARTING,
                placeholder = { Text(if (state == ServerState.RUNNING || state == ServerState.STARTING) "Escribe un comando…" else "Servidor apagado") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.Card, focusedContainerColor = Palette.Card),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { submit() },
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary),
            ) { Icon(Icons.AutoMirrored.Rounded.Send, "Enviar", tint = Palette.OnAccent) }
        }
    }
}
