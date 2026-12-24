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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.launch
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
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
fun PlayersScreen(nav: Nav) {
    fun onForge(who: String, t: Int) {
        com.lalocf.cubehost.tools.ItemForge.presetTarget.value = who
        nav.push(Route.Forge(t))
    }
    val players by ServerManager.players.collectAsState()
    val state by ServerManager.state.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var refresh by remember { mutableLongStateOf(0L) }
    var addDialog by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = state == ServerState.RUNNING
    var confirmWl by remember { mutableStateOf(false) }
    var announce by remember { mutableStateOf(false) }
    var skinFix by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000); now = System.currentTimeMillis(); refresh++
        }
    }
    val before = remember(refresh, players, com.lalocf.cubehost.remote.RemoteClient.lists.collectAsState().value) { com.lalocf.cubehost.tools.KnownPlayers.all().filter { !it.online } }
    val far by com.lalocf.cubehost.remote.RemoteClient.lists.collectAsState()
    val farLink by com.lalocf.cubehost.remote.RemoteClient.link.collectAsState()
    if (ServerManager.remote) LaunchedEffect(refresh, tab, farLink) { com.lalocf.cubehost.remote.RemoteClient.refreshLists() }
    fun people(l: List<Pair<String, String>>) = l.map { ListedPlayer(it.first, it.second) }
    val ops = remember(refresh, tab, far) { if (ServerManager.remote) people(far.ops) else readList("ops.json", "level") }
    val white = remember(refresh, tab, far) { if (ServerManager.remote) people(far.white) else readList("whitelist.json") }
    val banned = remember(refresh, tab, far) { if (ServerManager.remote) people(far.banned) else readList("banned-players.json", "reason") }

    fun cmdThenRefresh(c: String) {
        ServerManager.send(c); refresh++
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Jugadores", subtitle = if (running) "${players.size} conectado(s)" else "El servidor está apagado")
        SegmentedTabs(listOf("En línea", "Admins", "Permitidos", "Baneados"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(10.dp))
        AnimatedContent(tab, label = "playersTab", modifier = Modifier.weight(1f)) { t ->
            when (t) {
                0 -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "_off") { ServerOffBanner("Enciéndelo para que entren tus amigos") }
                    if (players.isEmpty()) item(key = "_none") {
                        EmptyState(
                            Icons.Rounded.Groups, "Nadie conectado",
                            if (running) "Comparte tu dirección para que tus amigos entren." else "Los que entren aparecerán aquí.",
                        )
                    }
                    items(players, key = { it.name }) { p ->
                        PlayerRow(p.name, p.bedrock, "Conectado hace ${Fmt.duration(now - p.joinedAt)}", true, Modifier.animateItem()) { nav.push(Route.Player(p.name)) }
                    }
                    if (players.isNotEmpty()) item(key = "_all") {
                        val skinProblem by ServerManager.skinProblem.collectAsState()
                        GlassCard(Modifier.fillMaxWidth(), highlight = if (skinProblem != null) Palette.Warn else null) {
                            CardHeader(GameIcons.AccountGroup, "Para todos", MaterialTheme.colorScheme.primary, if (skinProblem != null) "Una skin tuvo problemas: usa Arreglar skins" else "Se aplica a todos los conectados")
                            ActionGroup("") {
                                SoftButton("Curar", GameIcons.HeartPulse, { CmdRunner.run(listOf("effect give @a instant_health 1 10 true", "effect give @a saturation 2 20 true")) }, tint = Palette.Ok)
                                SoftButton("Anuncio", GameIcons.BellRing, { announce = true }, tint = Palette.Info)
                                SoftButton("Dar un kit", GameIcons.Backpack, { onForge("@a", 1) }, tint = Palette.Warn)
                                SoftButton("Forjar algo", GameIcons.Anvil, { onForge("@a", 0) }, tint = Palette.Bedrock)
                                SoftButton("Efectos", GameIcons.Flask, { onForge("@a", 2) }, tint = Palette.Ok)
                                SoftButton("Arena PvP", GameIcons.Swords, { nav.push(Route.Pvp) }, tint = Palette.Bad)
                                SoftButton("Supervivencia", GameIcons.Heart, { CmdRunner.run("gamemode survival @a") }, tint = Palette.Bad)
                                SoftButton("Creativo", GameIcons.Hammer, { CmdRunner.run("gamemode creative @a") }, tint = Palette.Warn)
                                if (!ServerManager.remote) SoftButton("Recargar skins", Icons.Rounded.Refresh, { com.lalocf.cubehost.core.UiBus.toast(com.lalocf.cubehost.tools.Skins.refreshAll()) }, tint = Palette.Bedrock)
                                if (!ServerManager.remote) SoftButton("Arreglar skins", GameIcons.Hanger, { skinFix = true }, tint = Palette.Bedrock)
                            }
                        }
                    }
                    item(key = "_visits") {
                        GlassCard(Modifier.fillMaxWidth(), onClick = { nav.push(Route.Visits) }, padding = PaddingValues(12.dp)) {
                            CardHeader(GameIcons.ClockOutline, "Visitas", Palette.Info, "Quién entró, cuándo y cuánto ha jugado")
                        }
                    }
                    if (before.isNotEmpty()) {
                        item(key = "_before") { SectionTitle("Entraron antes") }
                        items(before, key = { "b-" + it.name }) { k ->
                            PlayerRow(k.name, k.bedrock, "No está conectado", false, Modifier.animateItem()) { nav.push(Route.Player(k.name)) }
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

    if (announce) {
        InputDialog("Anuncio para todos", "Mensaje", confirm = "Enviar", onConfirm = {
            CmdRunner.run(listOf("say $it", "title @a actionbar {\"text\":\"${it.replace("\"", "")}\",\"color\":\"gold\"}"))
        }, onDismiss = { announce = false })
    }

    if (skinFix) SkinFixDialog(onDismiss = { skinFix = false })
}

@Composable
private fun PlayerRow(name: String, bedrock: Boolean, status: String, online: Boolean, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier.fillMaxWidth(), onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                PlayerAvatar(name, 48)
                if (online) Box(Modifier.align(Alignment.BottomEnd).size(13.dp).clip(RoundedCornerShape(7.dp)).background(Palette.Card).padding(2.dp).clip(RoundedCornerShape(5.dp)).background(Palette.Ok))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            if (bedrock) Pill("Bedrock", Icons.Rounded.PhoneAndroid, Palette.Bedrock) else Pill("Java", Icons.Rounded.Computer, Palette.Java)
            Icon(Icons.Rounded.ChevronRight, null, tint = Palette.TextDim)
        }
    }
}

/** Ficha de un jugador: arriba cómo está, luego seis secciones con sus acciones. */
@Composable
fun PlayerScreen(name: String, nav: Nav, onBack: () -> Unit) {
    val online by ServerManager.players.collectAsState()
    val state by ServerManager.state.collectAsState()
    val here = online.firstOrNull { it.name == name }
    val p = here ?: OnlinePlayer(name, 0L, null)
    fun onForge(t: Int) {
        com.lalocf.cubehost.tools.ItemForge.presetTarget.value = name
        nav.push(Route.Forge(t))
    }
    var dialog by remember { mutableStateOf<com.lalocf.cubehost.tools.CmdDef?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var skinDialog by remember { mutableStateOf(false) }
    var javaSkin by remember { mutableStateOf(false) }
    var urlSkin by remember { mutableStateOf(false) }
    var sheetTab by rememberSaveable { mutableIntStateOf(0) }
    var showInv by remember { mutableStateOf<String?>(null) }
    var sayAs by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val stats = remember { mutableStateMapOf<String, String>() }
    val n = p.name
    // Se lee al abrir y cada 15 s mientras la ficha está a la vista
    LaunchedEffect(n, here != null, refresh) {
        while (here != null && ServerManager.state.value == ServerState.RUNNING) {
            for (k in listOf("Health", "foodLevel", "XpLevel", "playerGameType", "Dimension", "Pos")) {
                val out = ServerManager.sendAndAwait("data get entity $n $k", 2500, 60, echo = false) { it.contains("entity data") || it.contains("No entity") }
                out.firstOrNull { it.contains("entity data") }?.let { stats[k] = it.substringAfter("entity data:").trim() }
            }
            delay(15_000)
        }
    }
    val others = online.filter { it.name != n }
    fun run(vararg c: String) = CmdRunner.run(c.toList()) { refresh++ }
    fun lib(title: String) = com.lalocf.cubehost.tools.CommandLibrary.all.firstOrNull { it.second.title == title }?.second
    fun open(title: String) { dialog = lib(title) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(n, subtitle = (if (p.bedrock) "Bedrock" else "Java") + if (here != null) " · conectado" else " · no está conectado", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ServerOffBanner("Enciéndelo para usar estas acciones")
            GlassCard(Modifier.fillMaxWidth().enterAnim(0), highlight = if (here != null) Palette.Ok else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerAvatar(n, 64)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n, style = MaterialTheme.typography.titleLarge)
                        Text(p.ip ?: if (here != null) "Conectado" else "Solo sirven el historial, los permisos y el baneo", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                    if (here != null) IconButton({ refresh++ }) { Icon(Icons.Rounded.Refresh, "Actualizar", tint = Palette.TextDim) }
                }
                if (here != null) PlayerStats(n, stats)
            }
            TileGrid(Modifier.enterAnim(1)) {
                listOf(
                    Triple("Rápido", GameIcons.Flash, Palette.Warn), Triple("Mover", GameIcons.Compass, Palette.Bedrock), Triple("Objetos", GameIcons.Backpack, Palette.Ok),
                    Triple("Control", GameIcons.Shield, Palette.Bad), Triple("Diversión", GameIcons.Balloon, MaterialTheme.colorScheme.secondary), Triple("Skin y admin", GameIcons.Crown, Palette.Info),
                ).forEachIndexed { i, (l, ic, t) -> ActionTile(l, ic, { sheetTab = i }, selected = sheetTab == i, tint = t, raised = true) }
            }
            GlassCard(Modifier.fillMaxWidth().animateContentSize(), padding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 16.dp)) {
                when (sheetTab) {
                0 -> {
                    ActionGroup("Modo de juego") {
                        val now = stats["playerGameType"]?.trim()?.take(1)?.toIntOrNull()
                        listOf(Triple("survival", "Supervivencia", GameIcons.Heart), Triple("creative", "Creativo", GameIcons.Hammer), Triple("adventure", "Aventura", GameIcons.Compass), Triple("spectator", "Espectador", GameIcons.Ghost)).forEachIndexed { i, (k, l, ic) ->
                            ActionTile(l, ic, { run("gamemode $k $n") }, selected = now == i, tint = Palette.Bedrock)
                        }
                    }
                    ActionGroup("Rápidas") {
                        SoftButton("Curar", Icons.Rounded.Favorite, { run("effect give $n instant_health 1 10 true") }, tint = Palette.Ok)
                        SoftButton("Alimentar", Icons.Rounded.Restaurant, { run("effect give $n saturation 2 20 true") }, tint = Palette.Ok)
                        SoftButton("Visión nocturna", Icons.Rounded.Visibility, { run("effect give $n night_vision 600 0 true") }, tint = Palette.Info)
                        SoftButton("Velocidad", Icons.Rounded.DirectionsRun, { run("effect give $n speed 300 1 true") }, tint = Palette.Info)
                        SoftButton("Fuerza", Icons.Rounded.FitnessCenter, { run("effect give $n strength 300 1 true") }, tint = Palette.Warn)
                        SoftButton("Resistencia", Icons.Rounded.Shield, { run("effect give $n resistance 300 2 true") }, tint = Palette.Info)
                        SoftButton("Respirar bajo el agua", Icons.Rounded.WaterDrop, { run("effect give $n water_breathing 600 0 true") }, tint = Palette.Info)
                        SoftButton("Invisible", Icons.Rounded.VisibilityOff, { run("effect give $n invisibility 300 0 true") }, tint = Palette.TextDim)
                        SoftButton("Brillar", Icons.Rounded.AutoAwesome, { run("effect give $n glowing 120 0 true") }, tint = Palette.Warn)
                        SoftButton("Otro efecto…", Icons.Rounded.Science, { open("Dar efecto") })
                        SoftButton("Quitar efectos", Icons.Rounded.Block, { run("effect clear $n") }, tint = Palette.TextDim)
                    }
                }
                1 -> {
                    ActionGroup("Teletransporte") {
                        SoftButton("Traer a todos aquí", Icons.Rounded.GroupAdd, { run("tp @a $n") }, tint = Palette.Bedrock)
                        others.take(6).forEach { o -> SoftButton("Ir con ${o.name}", Icons.Rounded.NearMe, { run("tp $n ${o.name}") }, tint = Palette.Bedrock) }
                        others.take(6).forEach { o -> SoftButton("Traer a ${o.name}", Icons.Rounded.PersonPinCircle, { run("tp ${o.name} $n") }, tint = Palette.TextDim) }
                        SoftButton("Coordenadas…", Icons.Rounded.Explore, { dialog = lib("Ir a coordenadas") })
                        SoftButton("Nether", Icons.Rounded.LocalFireDepartment, { run("execute in minecraft:the_nether run tp $n 0 100 0") }, tint = Palette.Bad)
                        SoftButton("End", Icons.Rounded.DarkMode, { run("execute in minecraft:the_end run tp $n 100 50 0") }, tint = Palette.Info)
                        SoftButton("Mundo normal", Icons.Rounded.Public, { run("execute in minecraft:overworld run tp $n 0 100 0") }, tint = Palette.Ok)
                        SoftButton("Su spawn aquí", Icons.Rounded.Bed, { run("spawnpoint $n") }, tint = Palette.TextDim)
                        SoftButton("Spawn del mundo aquí", Icons.Rounded.Flag, { run("execute at $n run setworldspawn ~ ~ ~") }, tint = Palette.TextDim)
                    }
                }
                2 -> {
                    ActionGroup("Inventario") {
                        SoftButton("Ver inventario", Icons.Rounded.Inventory2, { showInv = "Inventory" }, tint = Palette.Info)
                        SoftButton("Ver cofre de ender", Icons.Rounded.Inventory, { showInv = "EnderItems" }, tint = Palette.Bedrock)
                        SoftButton("Quitar un objeto…", Icons.Rounded.RemoveCircle, { dialog = lib("Quitar un objeto") }, tint = Palette.Warn)
                    }
                    ActionGroup("Forja") {
                        SoftButton("Forjar arma o armadura", Icons.Rounded.Construction, { onForge(0) }, tint = Palette.Warn)
                        SoftButton("Dar un kit", Icons.Rounded.Backpack, { onForge(1) }, tint = Palette.Ok)
                        SoftButton("Efectos a medida", Icons.Rounded.Science, { onForge(2) }, tint = Palette.Bedrock)
                        SoftButton("Encantar su mano al 255", Icons.Rounded.AutoAwesome, {
                            run(com.lalocf.cubehost.tools.ItemForge.enchantHeld(n, mapOf("sharpness" to 255, "unbreaking" to 255, "fire_aspect" to 10, "looting" to 10)))
                        }, tint = Palette.Bad)
                    }
                    ActionGroup("Objetos y experiencia") {
                        SoftButton("Dar objeto…", Icons.Rounded.CardGiftcard, { open("Dar objeto") })
                        SoftButton("Kit de diamante", Icons.Rounded.Diamond, {
                            run(
                                "give $n diamond_sword", "give $n diamond_pickaxe", "give $n diamond_axe", "give $n diamond_helmet",
                                "give $n diamond_chestplate", "give $n diamond_leggings", "give $n diamond_boots", "give $n cooked_beef 32", "give $n torch 64",
                            )
                        }, tint = Palette.Info)
                        SoftButton("Kit de inicio", Icons.Rounded.Backpack, {
                            run("give $n stone_sword", "give $n stone_pickaxe", "give $n stone_axe", "give $n bread 16", "give $n torch 32", "give $n oak_log 32", "give $n white_bed")
                        }, tint = Palette.Ok)
                        SoftButton("Elytra y cohetes", Icons.Rounded.FlightTakeoff, { run("give $n elytra", "give $n firework_rocket 64") }, tint = Palette.Bedrock)
                        SoftButton("Tótem", Icons.Rounded.HealthAndSafety, { run("give $n totem_of_undying") }, tint = Palette.Warn)
                        SoftButton("+10 niveles", Icons.Rounded.Star, { run("xp add $n 10 levels") }, tint = Palette.Ok)
                        SoftButton("+30 niveles", Icons.Rounded.Stars, { run("xp add $n 30 levels") }, tint = Palette.Ok)
                        SoftButton("Quitar experiencia", Icons.Rounded.StarBorder, { run("xp set $n 0 levels", "xp set $n 0 points") }, tint = Palette.TextDim)
                        SoftButton("Encantar mano…", Icons.Rounded.AutoFixHigh, { open("Encantar lo que tiene en la mano") })
                        SoftButton("Vaciar inventario", Icons.Rounded.DeleteSweep, { confirm = "¿Vaciar el inventario de $n?" to listOf("clear $n") }, tint = Palette.Bad)
                    }
                }
                3 -> {
                    ActionGroup("Controlar") {
                        SoftButton("Congelar", Icons.Rounded.AcUnit, { run("attribute $n ${com.lalocf.cubehost.tools.Mc.attr("movement_speed")} base set 0", "attribute $n ${com.lalocf.cubehost.tools.Mc.attr("jump_strength")} base set 0") }, tint = Palette.Info)
                        SoftButton("Descongelar", Icons.Rounded.DirectionsWalk, { run("attribute $n ${com.lalocf.cubehost.tools.Mc.attr("movement_speed")} base reset", "attribute $n ${com.lalocf.cubehost.tools.Mc.attr("jump_strength")} base reset") }, tint = Palette.Ok)
                        SoftButton("Inmortal", Icons.Rounded.Shield, { run("effect give $n resistance infinite 4 true", "effect give $n saturation infinite 0 true", "effect give $n fire_resistance infinite 0 true") }, tint = Palette.Warn)
                        SoftButton("Quitar inmortal", Icons.Rounded.ShieldMoon, { run("effect clear $n resistance", "effect clear $n saturation", "effect clear $n fire_resistance") }, tint = Palette.TextDim)
                        SoftButton("Castigo 5 min", Icons.Rounded.Gavel, {
                            run("gamemode adventure $n", "effect give $n slowness 300 3 true", "effect give $n mining_fatigue 300 4 true", "effect give $n weakness 300 4 true",
                                "title $n title {\"text\":\"Castigado 5 min\",\"color\":\"red\"}")
                        }, tint = Palette.Bad)
                        SoftButton("Perdonar", Icons.Rounded.Handshake, { run("effect clear $n", "gamemode survival $n") }, tint = Palette.Ok)
                        SoftButton("Reiniciar jugador", Icons.Rounded.RestartAlt, { confirm = "¿Dejar a $n como nuevo? Se borra su inventario, experiencia y efectos." to listOf("clear $n", "xp set $n 0 levels", "xp set $n 0 points", "effect clear $n", "gamemode survival $n") }, tint = Palette.Bad)
                        SoftButton("Hacer que diga algo…", Icons.Rounded.RecordVoiceOver, { sayAs = true }, tint = Palette.Info)
                        if (others.isNotEmpty()) others.take(4).forEach { o ->
                            SoftButton("Que ${o.name} lo vigile", Icons.Rounded.Visibility, { run("gamemode spectator ${o.name}", "spectate $n ${o.name}") }, tint = Palette.TextDim)
                        }
                    }
                    if (com.lalocf.cubehost.tools.Protection.essentials) ActionGroup("Con EssentialsX") {
                        SoftButton("Volar sí o no", Icons.Rounded.FlightTakeoff, { run("fly $n") }, tint = Palette.Info)
                        SoftButton("Modo dios sí o no", Icons.Rounded.Star, { run("god $n") }, tint = Palette.Warn)
                        SoftButton("Silenciar sí o no", Icons.Rounded.VolumeOff, { run("mute $n") }, tint = Palette.Bad)
                        SoftButton("Invisible para todos sí o no", Icons.Rounded.VisibilityOff, { run("vanish $n") }, tint = Palette.TextDim)
                        SoftButton("Curar todo", Icons.Rounded.Healing, { run("heal $n") }, tint = Palette.Ok)
                        SoftButton("Velocidad x3", Icons.Rounded.DirectionsRun, { run("speed walk 3 $n") }, tint = Palette.Info)
                    } else Text(
                        "Instala EssentialsX (Más → Protección) para volar, modo dios, silenciar y ocultar jugadores.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 8.dp),
                    )
                    if (com.lalocf.cubehost.tools.Protection.coreprotect) {
                        Spacer(Modifier.height(18.dp))
                        CardHeader(GameIcons.History, "Historial (CoreProtect)", Palette.Info, "Lo que hizo $n en el mundo")
                        CoreProtectPanel(fixedPlayer = n)
                    }
                }
                4 -> {
                    ActionGroup("Diversión") {
                        if (com.lalocf.cubehost.tools.Mc.hasScale) {
                            SoftButton("Pequeñito", Icons.Rounded.ZoomOut, { run("attribute $n ${com.lalocf.cubehost.tools.Mc.attr("scale")} base set 0.4") })
                            SoftButton("Normal", Icons.Rounded.Person, { run("attribute $n ${com.lalocf.cubehost.tools.Mc.attr("scale")} base set 1") }, tint = Palette.Ok)
                            SoftButton("Gigante", Icons.Rounded.ZoomIn, { run("attribute $n ${com.lalocf.cubehost.tools.Mc.attr("scale")} base set 2.5") })
                        }
                        SoftButton("Fuegos artificiales", Icons.Rounded.Celebration, { run("execute at $n run summon firework_rocket ~ ~1 ~ {LifeTime:20}") }, tint = Palette.Warn)
                        SoftButton("Rayo", Icons.Rounded.Bolt, { run("execute at $n run summon lightning_bolt ~ ~ ~") }, tint = Palette.Bad)
                        SoftButton("Invocar mob…", Icons.Rounded.Pets, { dialog = lib("Invocar") })
                        SoftButton("Saltar alto", Icons.Rounded.ArrowUpward, { run("effect give $n jump_boost 60 3 true") })
                        SoftButton("Flotar", Icons.Rounded.Air, { run("effect give $n levitation 5 1 true") }, tint = Palette.Info)
                        SoftButton("Caída lenta", Icons.Rounded.Paragliding, { run("effect give $n slow_falling 60 0 true") }, tint = Palette.Info)
                    }
                    ActionGroup("Más diversión") {
                        SoftButton("Darle un caballo", Icons.Rounded.Pets, { run("execute at $n run summon minecraft:horse ~ ~ ~ {Tame:1b,Variant:2,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}") }, tint = Palette.Ok)
                        SoftButton("Lobo mascota", Icons.Rounded.Pets, { run("execute at $n run summon minecraft:wolf ~ ~ ~ {Owner:[I;0,0,0,0]}", "execute at $n run data modify entity @e[type=minecraft:wolf,limit=1,sort=nearest] Owner set from entity $n UUID") }, tint = Palette.Info)
                        SoftButton("Lluvia de diamantes", Icons.Rounded.Diamond, { run("execute at $n run summon minecraft:item ~ ~5 ~ {Item:{id:\"minecraft:diamond\",count:16}}") }, tint = Palette.Info)
                        SoftButton("Lanzar al cielo", Icons.Rounded.RocketLaunch, { run("effect give $n levitation 2 30 true", "effect give $n slow_falling 15 0 true") }, tint = Palette.Warn)
                        SoftButton("Jaula de cristal", Icons.Rounded.Window, { run("execute at $n run fill ~-1 ~-1 ~-1 ~1 ~2 ~1 minecraft:glass hollow") }, tint = Palette.TextDim)
                        SoftButton("Quitar jaula", Icons.Rounded.Close, { run("execute at $n run fill ~-1 ~-1 ~-1 ~1 ~2 ~1 minecraft:air replace minecraft:glass") }, tint = Palette.TextDim)
                    }
                }
                else -> {
                    ActionGroup("Skin") {
                        SoftButton("Ver y recargar skin", Icons.Rounded.Refresh, { skinDialog = true }, tint = Palette.Bedrock)
                        if (com.lalocf.cubehost.tools.Skins.skinsRestorerInstalled) {
                            SoftButton("Skin de cuenta Java…", Icons.Rounded.Checkroom, { javaSkin = true })
                            SoftButton("Skin desde imagen…", Icons.Rounded.Image, { urlSkin = true })
                        }
                    }
                    ActionGroup("Administración") {
                        SoftButton("Hacer admin", Icons.Rounded.AdminPanelSettings, { run("op $n") })
                        SoftButton("Quitar admin", Icons.Rounded.RemoveModerator, { run("deop $n") }, tint = Palette.TextDim)
                        SoftButton("Permitir en lista blanca", Icons.Rounded.VerifiedUser, {
                            run(if (p.bedrock) "fwhitelist add ${n.removePrefix(".")}" else "whitelist add $n")
                        }, tint = Palette.Ok)
                        SoftButton("Mensaje", Icons.Rounded.ChatBubble, { dialog = lib("Mensaje privado") }, tint = Palette.Info)
                        SoftButton("Título en pantalla", Icons.Rounded.Title, { dialog = lib("Título en pantalla") }, tint = Palette.Info)
                        SoftButton("Expulsar", Icons.Rounded.Logout, { dialog = lib("Expulsar") }, tint = Palette.Warn)
                        SoftButton("Banear", Icons.Rounded.Block, { dialog = lib("Banear") }, tint = Palette.Bad)
                        SoftButton("Banear IP", Icons.Rounded.GppBad, { dialog = lib("Banear IP") }, tint = Palette.Bad)
                        SoftButton("Matar", Icons.Rounded.Dangerous, { confirm = "¿Matar a $n? Reaparecerá." to listOf("kill $n") }, tint = Palette.Bad)
                    }
                }
                }
            }
        }
    }

    dialog?.let { d -> CommandDialog(d, preset = mapOf("p" to n, "a" to n), onDismiss = { dialog = null }) }
    showInv?.let { what -> InventoryDialog(n, what, onDismiss = { showInv = null }) }
    if (sayAs) InputDialog("Que $n diga…", "Mensaje", confirm = "Decir", onConfirm = { CmdRunner.run("execute as $n run say $it") }, onDismiss = { sayAs = false })
    confirm?.let { (text, cmds) ->
        com.lalocf.cubehost.ui.components.ConfirmDialog("Confirmar", text, confirm = "Sí", danger = true, onConfirm = { CmdRunner.run(cmds) }, onDismiss = { confirm = null })
    }
    if (skinDialog) {
        val fix = com.lalocf.cubehost.tools.Skins.bedrockFixInstalled || com.lalocf.cubehost.tools.Skins.skinsRestorerInstalled ||
            (p.bedrock && com.lalocf.cubehost.tools.Skins.relayInstalled)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { skinDialog = false },
            containerColor = Palette.CardHi,
            title = { Text("Skin de $n") },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (p.bedrock) {
                        SkinCompare(n)
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(com.lalocf.cubehost.tools.Skins.method(p), style = MaterialTheme.typography.bodyMedium)
                    if (!fix) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Para recargar sin sacarlo del servidor, instala \"Bedrock Skin Restorer\" (vuelve a pedir la skin de Bedrock) " +
                                "en Plugins → Explorar → Populares y reinicia el servidor.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    com.lalocf.cubehost.core.UiBus.toast(com.lalocf.cubehost.tools.Skins.refresh(p)); skinDialog = false
                    
                }) { Text("Recargar", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { skinDialog = false }) { Text("Cancelar") } },
        )
    }
    if (urlSkin) {
        InputDialog("Skin desde una imagen", "Link de la imagen .png (skin de 64x64)", confirm = "Poner skin", extra = {
            Text(
                "Sirve un link directo a una skin, por ejemplo de NameMC o de una página de skins. Así todos lo ven con esa skin aunque use una del Creador de personajes.",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
            )
        }, onConfirm = {
            com.lalocf.cubehost.core.UiBus.toast(com.lalocf.cubehost.tools.Skins.setFromUrl(p, it))
        }, onDismiss = { urlSkin = false })
    }
    if (javaSkin) {
        InputDialog("Skin de una cuenta de Java", "Usuario de Java (ej. Notch)", confirm = "Poner skin", onConfirm = {
            com.lalocf.cubehost.core.UiBus.toast(com.lalocf.cubehost.tools.Skins.setFromJava(p, it))
        }, onDismiss = { javaSkin = false })
    }
}

@Composable
private fun SkinFixDialog(onDismiss: () -> Unit) {
    var checks by remember { mutableStateOf(com.lalocf.cubehost.tools.Skins.checks()) }
    var working by remember { mutableStateOf(false) }
    var withSr by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.CardHi,
        title = { Text("Arreglar skins") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                checks.forEach { c ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (c.ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                            tint = if (c.ok) Palette.Ok else Palette.Warn, modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(c.label, style = MaterialTheme.typography.bodyMedium)
                            Text(c.hint, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Spacer(Modifier.height(8.dp))
                SkinRelayChooser()
                Spacer(Modifier.height(8.dp))
                SettingSwitch("Instalar también SkinsRestorer", "Para poner skins de Java o de una imagen", withSr, { withSr = it })
                Spacer(Modifier.height(8.dp))
                Text("Bueno saber", style = MaterialTheme.typography.titleSmall, color = Palette.Warn)
                Text(
                    "Con \"Skins con accesorios\" los de Bedrock se ven entre ellos con su skin del Creador de personajes. " +
                        "Los de Java (y los plugins) solo pueden ver una versión plana. Si alguna no carga, toca al jugador → Skin para ver la que eligió y la que le llegó, " +
                        "y Recargar para volver a mandarla. Al cambiar de skin, sal y vuelve a entrar.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                )
                result?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Ok)
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = !working, onClick = {
                working = true
                com.lalocf.cubehost.core.AppScope.launch {
                    result = com.lalocf.cubehost.tools.Skins.autoFix(withSr)
                    checks = com.lalocf.cubehost.tools.Skins.checks()
                    working = false
                }
            }) { Text(if (working) "Instalando…" else "Arreglar", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Vida, comida, nivel, modo y lugar del jugador (leídos del servidor al abrir su ficha). */
@Composable
private fun PlayerStats(n: String, stats: Map<String, String>) {
    if (stats.isEmpty()) return
    fun num(k: String) = stats[k]?.let { Regex("""-?\d+(?:\.\d+)?""").find(it)?.value?.toDoubleOrNull() }
    val health = num("Health")
    val food = num("foodLevel")
    val level = num("XpLevel")
    val mode = when (num("playerGameType")?.toInt()) {
        0 -> "Supervivencia"; 1 -> "Creativo"; 2 -> "Aventura"; 3 -> "Espectador"; else -> null
    }
    val dim = stats["Dimension"]?.let {
        when {
            it.contains("nether") -> "Nether"
            it.contains("end") -> "End"
            else -> "Mundo normal"
        }
    }
    val pos = stats["Pos"]?.let { Regex("""-?\d+(?:\.\d+)?""").findAll(it).map { m -> m.value.toDouble().toInt() }.toList() }?.takeIf { it.size >= 3 }
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        health?.let { Pill("${"%.0f".format(it / 2)} de 10", GameIcons.Heart, Palette.Bad) }
        food?.let { Pill("${it.toInt() / 2} de 10", GameIcons.Drumstick, Palette.Warn) }
        level?.let { Pill("Nivel ${it.toInt()}", GameIcons.StarFull, Palette.Ok) }
        mode?.let { Pill(it, GameIcons.GamePad, Palette.Info) }
        dim?.let { Pill(it, GameIcons.Earth, Palette.Bedrock) }
        pos?.let { Pill("${it[0]}, ${it[1]}, ${it[2]}", Icons.Rounded.Place, Palette.TextDim) }
    }
}

/** Lo que trae en el inventario o en el cofre de ender. */
@Composable
private fun InventoryDialog(n: String, what: String, onDismiss: () -> Unit) {
    var items by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(what) {
        if (ServerManager.state.value != ServerState.RUNNING) { items = emptyList(); return@LaunchedEffect }
        val raw = ServerManager.sendAndCapture(listOf("data get entity $n $what"), 1500).joinToString(" ")
        val found = mutableListOf<Pair<String, Int>>()
        Regex("""id: "minecraft:([a-z0-9_]+)"""").findAll(raw).forEach { m ->
            val window = raw.substring(maxOf(0, m.range.first - 400), minOf(raw.length, m.range.last + 400))
            val local = m.range.first - maxOf(0, m.range.first - 400)
            val count = Regex("""count: (\d+)""").findAll(window).minByOrNull { kotlin.math.abs(it.range.first - local) }?.groupValues?.get(1)?.toIntOrNull() ?: 1
            found += m.groupValues[1] to count
        }
        // Los encantamientos también traen "id": quedarse con objetos reales (los que tienen count cerca)
        items = found.filter { !it.first.contains("enchant") || it.first == "enchanted_book" || it.first == "enchanted_golden_apple" || it.first == "enchanting_table" }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = Palette.CardHi,
        title = { Text(if (what == "EnderItems") "Cofre de ender de $n" else "Inventario de $n") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                when {
                    items == null -> androidx.compose.material3.CircularProgressIndicator()
                    items!!.isEmpty() -> Text("Está vacío (o el servidor está apagado).", color = Palette.TextDim)
                    else -> items!!.forEach { (id, c) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(itemIcon(id), itemTint(id), 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(com.lalocf.cubehost.tools.ItemForge.name(id), Modifier.weight(1f))
                            Text("x$c", color = Palette.TextDim)
                            IconButton({ CmdRunner.run("clear $n minecraft:$id") }) { Icon(Icons.Rounded.Delete, "Quitar", tint = Palette.Bad) }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
