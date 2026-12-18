package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.server.OnlinePlayer
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.ui.components.EmptyState
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.InputDialog
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SegmentedTabs
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.io.File

data class ListedPlayer(val name: String, val extra: String = "")

private fun readList(file: String, extraKey: String? = null): List<ListedPlayer> = try {
    val f = File(AppPaths.serverDir, file)
    if (!f.exists()) emptyList() else {
        val arr = JSONArray(f.readText())
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            ListedPlayer(o.optString("name"), extraKey?.let { k -> o.optString(k) } ?: "")
        }
    }
} catch (e: Exception) {
    emptyList()
}

@Composable
fun PlayerAvatar(name: String, size: Int = 44) {
    val bedrock = name.startsWith(".") || name.startsWith("*")
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(Palette.CardHi), contentAlignment = Alignment.Center) {
        if (bedrock) {
            Icon(Icons.Rounded.PhoneAndroid, null, tint = Palette.Bedrock, modifier = Modifier.size((size * 0.55f).dp))
        } else {
            AsyncImage(
                model = "https://mc-heads.net/avatar/${name}/${size * 2}",
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun PlayersScreen() {
    val players by ServerManager.players.collectAsState()
    val state by ServerManager.state.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableLongStateOf(0L) }
    var selected by remember { mutableStateOf<OnlinePlayer?>(null) }
    var addDialog by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = state == ServerState.RUNNING
    var confirmWl by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000); now = System.currentTimeMillis(); refresh++
        }
    }
    val ops = remember(refresh, tab) { readList("ops.json", "level") }
    val white = remember(refresh, tab) { readList("whitelist.json") }
    val banned = remember(refresh, tab) { readList("banned-players.json", "reason") }

    fun cmdThenRefresh(c: String) {
        ServerManager.send(c); refresh++
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Jugadores", subtitle = if (running) "${players.size} conectado(s)" else "El servidor está apagado")
        SegmentedTabs(listOf("En línea", "Admins", "Permitidos", "Baneados"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(10.dp))
        AnimatedContent(tab, label = "playersTab", modifier = Modifier.weight(1f)) { t ->
            when (t) {
                0 -> if (players.isEmpty()) {
                    EmptyState(
                        Icons.Rounded.Groups, "Nadie conectado",
                        if (running) "Comparte tu IP para que tus amigos entren." else "Inicia el servidor para ver jugadores aquí.",
                    )
                } else LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(players, key = { it.name }) { p ->
                        GlassCard(Modifier.fillMaxWidth().animateItem(), onClick = { selected = p }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlayerAvatar(p.name)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                                    Text("Conectado hace ${Fmt.duration(now - p.joinedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (p.bedrock) Pill("Bedrock", Icons.Rounded.PhoneAndroid, Palette.Bedrock)
                                else Pill("Java", Icons.Rounded.Computer, Palette.Java)
                            }
                        }
                    }
                }
                else -> {
                    val (data, kind) = when (t) {
                        1 -> ops to "op"
                        2 -> white to "white"
                        else -> banned to "ban"
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when (kind) {
                                        "op" -> "Los administradores pueden usar todos los comandos."
                                        "white" -> "Si activas la lista blanca solo ellos pueden entrar."
                                        else -> "Jugadores que no pueden entrar."
                                    },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                SoftButton("Agregar", Icons.Rounded.PersonAdd, { addDialog = t }, enabled = running)
                            }
                            if (kind == "white") {
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val wlOn = com.lalocf.cubehost.server.Whitelist.enabled()
                                    com.lalocf.cubehost.ui.components.Pill(if (wlOn) "Activa" else "Apagada", color = if (wlOn) Palette.Warn else Palette.Ok)
                                    SoftButton("Activar", null, { confirmWl = true }, enabled = !wlOn)
                                    SoftButton("Desactivar", null, { com.lalocf.cubehost.server.Whitelist.disable(); refresh++ }, enabled = wlOn, tint = Palette.TextDim)
                                }
                            }
                            if (!running) {
                                Spacer(Modifier.height(6.dp))
                                Text("Enciende el servidor para hacer cambios.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                            }
                        }
                        if (data.isEmpty()) item { EmptyState(Icons.Rounded.Groups, "Lista vacía", "Aún no hay nadie aquí.") }
                        items(data, key = { it.name }) { p ->
                            GlassCard(Modifier.fillMaxWidth().animateItem(), padding = PaddingValues(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PlayerAvatar(p.name, 38)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                                        if (p.extra.isNotEmpty()) Text(
                                            if (kind == "op") "Nivel ${p.extra}" else p.extra,
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(enabled = running, onClick = {
                                        cmdThenRefresh(
                                            when (kind) {
                                                "op" -> "deop ${p.name}"
                                                "white" -> if (p.name.startsWith(".")) "fwhitelist remove ${p.name.removePrefix(".")}" else "whitelist remove ${p.name}"
                                                else -> "pardon ${p.name}"
                                            }
                                        )
                                    }) { Icon(Icons.Rounded.Delete, "Quitar", tint = Palette.Bad) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmWl) {
        com.lalocf.cubehost.ui.components.ConfirmDialog(
            "¿Activar la lista blanca?",
            "Solo podrán entrar los jugadores que agregues aquí. Los demás verán \"You are not whitelisted on this server!\". " +
                "Agrega primero a tus amigos (los de Bedrock marca la casilla de Bedrock).",
            confirm = "Activar",
            onConfirm = { com.lalocf.cubehost.server.Whitelist.enable(); refresh++ },
            onDismiss = { confirmWl = false },
        )
    }

    addDialog?.let { t ->
        var bedrock by remember { mutableStateOf(false) }
        InputDialog(
            title = when (t) {
                1 -> "Nuevo administrador"
                2 -> "Permitir jugador"
                else -> "Banear jugador"
            },
            label = "Nombre del jugador",
            confirm = "Agregar",
            extra = {
                if (t == 2) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Checkbox(bedrock, { bedrock = it })
                        Text("Es jugador de Bedrock (gamertag)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            onConfirm = { name ->
                cmdThenRefresh(
                    when (t) {
                        1 -> "op $name"
                        2 -> if (bedrock) "fwhitelist add $name" else "whitelist add $name"
                        else -> "ban $name"
                    }
                )
            },
            onDismiss = { addDialog = null },
        )
    }

    selected?.let { p ->
        var msgDialog by remember { mutableStateOf(false) }
        ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = Palette.CardHi) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(p.name, 56)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(p.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            (if (p.bedrock) "Bedrock" else "Java") + (p.ip?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text("Modo de juego", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("survival" to "Supervivencia", "creative" to "Creativo", "adventure" to "Aventura", "spectator" to "Espectador").forEach { (k, l) ->
                        SoftButton(l, Icons.Rounded.SportsEsports, { ServerManager.send("gamemode $k ${p.name}") })
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Acciones", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Hacer admin", Icons.Rounded.AdminPanelSettings, { ServerManager.send("op ${p.name}") })
                    SoftButton("Quitar admin", Icons.Rounded.RemoveModerator, { ServerManager.send("deop ${p.name}") }, tint = Palette.TextDim)
                    SoftButton("Curar", Icons.Rounded.Favorite, { ServerManager.send("effect give ${p.name} minecraft:instant_health 1 5") }, tint = Palette.Ok)
                    SoftButton("Mensaje", Icons.Rounded.ChatBubble, { msgDialog = true }, tint = Palette.Info)
                    SoftButton("Expulsar", Icons.Rounded.Logout, { ServerManager.send("kick ${p.name}"); selected = null }, tint = Palette.Warn)
                    SoftButton("Banear", Icons.Rounded.Block, { ServerManager.send("ban ${p.name}"); selected = null }, tint = Palette.Bad)
                }
            }
        }
        if (msgDialog) {
            InputDialog("Mensaje para ${p.name}", "Mensaje", confirm = "Enviar", onConfirm = { ServerManager.send("tell ${p.name} $it") }, onDismiss = { msgDialog = false })
        }
    }
}

