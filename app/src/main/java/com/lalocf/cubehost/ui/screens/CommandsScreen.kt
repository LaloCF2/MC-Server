package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.CmdDef
import com.lalocf.cubehost.tools.CommandLibrary
import com.lalocf.cubehost.ui.components.CmdRunner
import com.lalocf.cubehost.ui.components.CommandDialog
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.SoftChip
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.theme.Palette

@Composable
fun CommandsScreen(onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val running = state == ServerState.RUNNING
    var input by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var cat by remember { mutableIntStateOf(-1) }
    var dialog by remember { mutableStateOf<CmdDef?>(null) }
    var output by remember { mutableStateOf<List<String>>(emptyList()) }
    var historyTick by remember { mutableIntStateOf(0) }
    val cats = CommandLibrary.categories

    fun runTyped() {
        val c = input.trim().removePrefix("/")
        if (c.isEmpty()) return
        CmdRunner.run(listOf(c), silent = true) { output = it.ifEmpty { listOf("(sin respuesta)") } }
        input = ""
        historyTick++
    }

    val list = remember(search, cat) {
        val base = if (cat < 0) CommandLibrary.all else cats[cat].cmds.map { cats[cat] to it }
        if (search.isBlank()) base else base.filter { (_, d) ->
            d.title.contains(search, true) || d.desc.contains(search, true) || d.template().contains(search, true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            "Comandos",
            subtitle = if (running) "${CommandLibrary.all.size} comandos listos para usar" else "Enciende el servidor para usarlos",
            onBack = onBack,
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            // Escribir un comando
            GlassCard(padding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("/", fontFamily = FontFamily.Monospace, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        input, { input = it },
                        placeholder = { Text("Escribe un comando: time set day") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { runTyped() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(onClick = { runTyped() }, enabled = input.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Rounded.Send, "Ejecutar")
                    }
                }
                // Sugerencias mientras escribe
                val typed = input.trim().removePrefix("/")
                val suggestions = remember(typed) {
                    if (typed.length < 2) emptyList() else CommandLibrary.all.map { it.second }
                        .filter { it.params.isEmpty() && it.template().startsWith(typed, true) && it.template() != typed }.take(5)
                }
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestions) { s ->
                            AssistChip(onClick = { input = s.template().lines().first() }, label = { Text(s.template().lines().first(), fontFamily = FontFamily.Monospace) })
                        }
                    }
                }
                key(historyTick) {
                    if (CmdRunner.history.isNotEmpty() && typed.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(CmdRunner.history.take(12)) { h ->
                                SuggestionChip(onClick = { input = h }, label = { Text(h, fontFamily = FontFamily.Monospace, maxLines = 1) }, icon = { Icon(Icons.Rounded.History, null, Modifier.size(16.dp)) })
                            }
                        }
                    }
                }
                AnimatedVisibility(output.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Terminal)
                            .padding(10.dp).animateContentSize(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Respuesta", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.Close, "Cerrar", tint = Palette.TextDim, modifier = Modifier.size(18.dp).clickable { output = emptyList() })
                        }
                        output.takeLast(8).forEach {
                            Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Palette.Text)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                search, { search = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Buscar en la lista de comandos") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { SoftChip(cat < 0, { cat = -1 }, label = { Text("Todos") }) }
                itemsIndexed(cats) { i, c -> SoftChip(cat == i, { cat = i }, label = { Text(c.name) }, leadingIcon = { Icon(com.lalocf.cubehost.ui.components.GameIcons.of(c.icon), null, Modifier.size(16.dp)) }) }
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(list, key = { _, it -> it.first.name + it.second.title }) { i, (c, d) ->
                GlassCard(
                    Modifier.fillMaxWidth().enterAnim(i.coerceAtMost(8)),
                    onClick = { if (d.params.isEmpty() && !d.danger) CmdRunner.run(d.build(emptyMap())) else dialog = d },
                    padding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.lalocf.cubehost.ui.components.IconBadge(com.lalocf.cubehost.ui.components.GameIcons.of(c.icon), if (d.danger) Palette.Bad else MaterialTheme.colorScheme.primary, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = MaterialTheme.typography.titleSmall)
                            if (d.desc.isNotEmpty()) Text(d.desc, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 2)
                            Text(
                                "/" + d.template().lines().first(),
                                fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        when {
                            d.needs != null -> Pill("Plugin", color = Palette.Info)
                            d.danger -> Icon(Icons.Rounded.WarningAmber, null, tint = Palette.Bad)
                            d.params.isEmpty() -> Icon(Icons.Rounded.PlayArrow, null, tint = Palette.Ok)
                            else -> Icon(Icons.Rounded.Tune, null, tint = Palette.TextDim)
                        }
                    }
                }
            }
        }
    }
    dialog?.let { d -> CommandDialog(d, onDismiss = { dialog = null }) }
}
