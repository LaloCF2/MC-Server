package com.lalocf.cubehost.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.CoreProtect
import com.lalocf.cubehost.tools.KnownPlayers
import com.lalocf.cubehost.tools.Protection
import com.lalocf.cubehost.tools.Protection.Status
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.TaskState
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun toolColor(id: String): Color = when (id) {
    "coreprotect" -> Palette.Info
    "griefprevention" -> Palette.Ok
    "essentialsx" -> Palette.Warn
    "openinv" -> Palette.Bedrock
    "grimac" -> Palette.Bad
    "authmereloaded" -> Palette.Java
    else -> MaterialTheme.colorScheme.secondary
}

private fun statusColor(s: Status) = when (s) {
    Status.OK -> Palette.Ok
    Status.PENDING, Status.OFF -> Palette.Warn
    Status.FAILED -> Palette.Bad
    else -> Palette.TextDim
}

/** Protección del servidor: cada herramienta es un botón que abre su propia ventana. */
@Composable
fun ProtectionScreen(onBack: () -> Unit) {
    val state by ServerManager.state.collectAsState()
    val loaded by Protection.loaded.collectAsState()
    val tasks by UpdateRepository.tasks.collectAsState()
    val pending by UpdateRepository.pendingIds.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var installing by remember { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val onlineMode = remember { runCatching { PropertiesFile()["online-mode"] }.getOrNull() != "false" }
    LaunchedEffect(state) {
        if (state == ServerState.RUNNING) {
            delay(400); Protection.refreshLoaded()
        } else Protection.loaded.value = null
    }

    fun install(id: String) {
        val def = Catalog.find(id) ?: return
        installing = id
        AppScope.launch {
            when (val r = UpdateRepository.installPlugin(def)) {
                is TaskState.Failed -> UiBus.toast("No se pudo instalar: ${r.message}")
                else -> UiBus.toast("${def.name} instalado. " + if (ServerManager.isActive) "Reinicia el servidor para activarlo." else "Se activa al encender.")
            }
            installing = null; refresh++
        }
    }

    // Se vuelve a calcular cuando cambia cualquier cosa que afecte el estado
    val status = remember(refresh, state, loaded, pending) { Protection.ITEMS.associate { it.id to Protection.status(it) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Protección", subtitle = "Anti-destrozos, terrenos, admin y anti-trampas", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ServerOffBanner("Enciéndelo para usar las herramientas")
            if (state == ServerState.RUNNING && status.values.any { it == Status.PENDING }) GlassCard(highlight = Palette.Warn, padding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.RestartAlt, Palette.Warn, 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Hay plugins nuevos que se activan al reiniciar.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    SoftButton("Reiniciar", null, { ServerManager.restart() }, tint = Palette.Warn)
                }
            }
            if (!onlineMode && status["authmereloaded"] == Status.MISSING) GlassCard(highlight = Palette.Bad, padding = PaddingValues(12.dp), onClick = { open = "authmereloaded" }) {
                CardHeader(GameIcons.Alert, "Aceptas cuentas no originales", Palette.Bad, "Alguien en Java podría entrar con el nombre de un admin. Toca para poner contraseñas.")
            }

            Protection.ITEMS.forEachIndexed { i, it ->
                val st = status[it.id] ?: Status.MISSING
                val tint = toolColor(it.id)
                val task = tasks[it.id]
                GlassCard(Modifier.enterAnim(i), onClick = { open = it.id }, padding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(GameIcons.of(it.icon), tint, 46.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.title, style = MaterialTheme.typography.titleMedium)
                            Text(it.plugin, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                            Spacer(Modifier.height(6.dp))
                            Pill(st.label, color = statusColor(st))
                        }
                        Spacer(Modifier.width(8.dp))
                        when {
                            installing == it.id -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp, color = tint)
                            st == Status.MISSING -> SoftButton("Instalar", Icons.Rounded.Download, { install(it.id) }, enabled = installing == null, tint = tint)
                            else -> Icon(Icons.Rounded.ChevronRight, "Abrir", tint = Palette.TextDim)
                        }
                    }
                    if (installing == it.id && task is TaskState.Downloading) {
                        Spacer(Modifier.height(10.dp)); ProgressBar(task.progress, color = tint)
                    }
                }
            }
        }
    }

    open?.let { id ->
        val item = Protection.ITEMS.first { it.id == id }
        val st = status[id] ?: Status.MISSING
        ToolSheet(item, st, installing == id, onInstall = { install(id) }, onDismiss = { open = null })
    }
}

@Composable
private fun ToolSheet(item: Protection.Item, st: Status, installing: Boolean, onInstall: () -> Unit, onDismiss: () -> Unit) {
    val tint = toolColor(item.id)
    PickerSheet(item.title, onDismiss, subtitle = item.plugin, icon = GameIcons.of(item.icon), tint = tint) {
        Row(verticalAlignment = Alignment.CenterVertically) { Pill(st.label, color = statusColor(st)) }
        Spacer(Modifier.height(8.dp))
        when (st) {
            Status.MISSING -> {
                Text(item.what, color = Palette.TextDim)
                Spacer(Modifier.height(16.dp))
                GradientButton("Instalar ${item.plugin}", Icons.Rounded.Download, onInstall, Modifier.fillMaxWidth(), loading = installing)
            }
            Status.PENDING -> {
                Text("Ya se descargó. Se activa cuando reinicies el servidor.", color = Palette.TextDim)
                Spacer(Modifier.height(16.dp))
                GradientButton("Reiniciar ahora", Icons.Rounded.RestartAlt, { ServerManager.restart(); onDismiss() }, Modifier.fillMaxWidth())
            }
            Status.FAILED -> {
                Text(
                    "${item.plugin} está instalado, pero el servidor no lo cargó. Mira Consola → Problemas para ver la razón, o vuelve a descargarlo.",
                    color = Palette.TextDim,
                )
                Spacer(Modifier.height(16.dp))
                GradientButton("Volver a descargar", Icons.Rounded.Download, onInstall, Modifier.fillMaxWidth(), loading = installing)
            }
            else -> {
                ServerOffBanner()
                when (item.id) {
                    "coreprotect" -> CoreProtectPanel()
                    "griefprevention" -> GriefPanel()
                    "essentialsx" -> EssentialsPanel()
                    "openinv" -> OpenInvPanel()
                    "authmereloaded" -> AuthPanel()
                    "grimac" -> GrimPanel()
                    else -> LuckPanel()
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 10.dp))

private fun need(who: String?, block: (String) -> Unit) = if (who == null) UiBus.toast("Elige un jugador primero") else block(who)

// ----------------------------- CoreProtect -----------------------------

private val TIMES = listOf("10m" to "10 min", "1h" to "1 hora", "6h" to "6 horas", "1d" to "1 día", "3d" to "3 días", "7d" to "1 semana", "30d" to "1 mes")

@Composable
fun CoreProtectPanel(fixedPlayer: String? = null) {
    val players by ServerManager.players.collectAsState()
    var who by rememberSaveable { mutableStateOf(fixedPlayer) }
    var time by rememberSaveable { mutableStateOf("1h") }
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<CoreProtect.Result?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    LaunchedEffect(players) { if (who == null) who = players.firstOrNull()?.name ?: KnownPlayers.all().firstOrNull()?.name }

    fun job(name: String, block: suspend () -> CoreProtect.Result) {
        if (ServerManager.state.value != ServerState.RUNNING) { UiBus.toast("Enciende el servidor primero"); return }
        if (busy != null) return
        busy = name; result = null
        AppScope.launch {
            result = try { block() } catch (e: Exception) { CoreProtect.Result(name, emptyList(), e.message ?: "Error", false) }
            busy = null
        }
    }
    fun look(title: String, action: String?) = need(who) { w -> job(title) { CoreProtect.lookup("$title $w", listOf(w), time, action) } }
    fun everyone() = KnownPlayers.all().map { it.name }.take(20)
    val timeLabel = TIMES.first { it.first == time }.second

    if (fixedPlayer == null) PlayerPicker(who, { who = it }, label = "¿De quién?", tint = Palette.Info)
    Spacer(Modifier.height(10.dp))
    Text("¿De cuánto tiempo?", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
    ChipRow { TIMES.forEach { (k, l) -> SoftChip(time == k, { time = k }, { Text(l) }, tint = Palette.Info) } }

    ActionGroup("Ver qué hizo ${who ?: "un jugador"}") {
        SoftButton("Rompió", GameIcons.Pickaxe, { look("Lo que rompió", "a:-block") }, tint = Palette.Bad)
        SoftButton("Puso", GameIcons.CubeFull, { look("Lo que puso", "a:+block") }, tint = Palette.Ok)
        SoftButton("Sacó de cofres", GameIcons.Chest, { look("Lo que sacó de cofres", "a:-container") }, tint = Palette.Warn)
        SoftButton("Metió a cofres", GameIcons.Package, { look("Lo que metió a cofres", "a:+container") }, tint = Palette.Bedrock)
        SoftButton("Mató", GameIcons.Swords, { look("Lo que mató", "a:kill") }, tint = Palette.Bad)
        SoftButton("Escribió", GameIcons.Chat, { look("Lo que escribió", "a:chat") }, tint = Palette.Info)
    }
    if (fixedPlayer == null) ActionGroup("Ver lo de todos") {
        SoftButton("Quién sacó de cofres", GameIcons.Chest, { job("Cofres") { CoreProtect.lookup("Lo que sacaron de cofres", everyone(), time, "a:-container") } }, tint = Palette.Warn)
        SoftButton("Explosiones", GameIcons.Bomb, { job("Explosiones") { CoreProtect.lookup("Explosiones", listOf("#creeper", "#tnt"), time, "a:-block") } }, tint = Palette.Bad)
        SoftButton("Chat", GameIcons.Chat, { job("Chat") { CoreProtect.lookup("Chat", everyone(), time, "a:chat") } }, tint = Palette.Info)
    }

    // La respuesta sale aquí mismo
    if (busy != null) Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Info)
        Spacer(Modifier.width(10.dp)); Text("Buscando: $busy…", style = MaterialTheme.typography.bodyMedium)
    }
    result?.let { r ->
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth(), highlight = if (r.ok) Palette.Info else Palette.Bad, padding = PaddingValues(14.dp)) {
            CardHeader(if (r.ok) GameIcons.History else GameIcons.Alert, r.title, if (r.ok) Palette.Info else Palette.Bad, "Último periodo: $timeLabel", trailing = {
                IconButton({ result = null }) { Icon(Icons.Rounded.Close, "Cerrar", tint = Palette.TextDim) }
            })
            r.message?.let { Text(it, Modifier.padding(top = 10.dp)) }
            r.entries.take(60).forEach { e ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.who} ${e.verb} " + (if (e.count > 1) "${e.count} × " else "") + e.what, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        if (e.where != null) Text("en ${e.where}", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                    Text(e.ago, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, textAlign = TextAlign.End)
                }
            }
        }
    }

    ActionGroup("Deshacer lo de $timeLabel") {
        SoftButton("Todo lo de ${who ?: "…"}", Icons.AutoMirrored.Rounded.Undo, {
            need(who) { w ->
                confirm = "¿Deshacer todo lo que hizo $w en el último periodo ($timeLabel), en todo el mundo?" to {
                    job("Deshacer") { CoreProtect.change("Deshacer lo de $w", listOf(w to "co rollback u:$w t:$time r:#global")) }
                }
            }
        }, tint = Palette.Warn)
        if (fixedPlayer == null) {
            SoftButton("Explosiones", GameIcons.Bomb, {
                confirm = "¿Reconstruir lo que destruyeron los creepers y la TNT ($timeLabel)?" to {
                    job("Reconstruir") { CoreProtect.change("Explosiones reconstruidas", listOf("Creepers" to "co rollback u:#creeper t:$time r:#global", "TNT" to "co rollback u:#tnt t:$time r:#global")) }
                }
            }, tint = Palette.Bad)
            SoftButton("Incendios", GameIcons.Fire, {
                confirm = "¿Reconstruir lo que quemó el fuego ($timeLabel)?" to {
                    job("Reconstruir") { CoreProtect.change("Incendios", listOf("Fuego" to "co rollback u:#fire t:$time r:#global")) }
                }
            }, tint = Palette.Warn)
        }
        SoftButton("Volver a poner lo de ${who ?: "…"}", Icons.AutoMirrored.Rounded.Redo, {
            need(who) { w ->
                confirm = "¿Volver a poner lo que se deshizo de $w?" to {
                    job("Volver a poner") { CoreProtect.change("Volver a poner", listOf(w to "co restore u:$w t:$time r:#global")) }
                }
            }
        }, tint = Palette.Ok)
        SoftButton("Cancelar el último", Icons.Rounded.SettingsBackupRestore, {
            confirm = "¿Dejar todo como estaba antes del último deshacer?" to { job("Cancelar") { CoreProtect.change("Cancelar el último", listOf("Último cambio" to "co undo")) } }
        }, tint = Palette.TextDim)
    }
    Note("Solo guarda lo que pasa desde que se instaló. En el juego, un admin puede escribir /co i y tocar un bloque para ver quién lo puso.")

    confirm?.let { (text, act) -> ConfirmDialog("Confirmar", text, confirm = "Sí", danger = true, onConfirm = act, onDismiss = { confirm = null }) }
}

// ----------------------------- Los demás -----------------------------

/** Manda un comando de un plugin y muestra lo que contestó, traducido si es una respuesta conocida. */
private fun ask(command: String, onAnswer: (String) -> Unit) {
    if (ServerManager.state.value != ServerState.RUNNING) { UiBus.toast("Enciende el servidor primero"); return }
    AppScope.launch {
        val out = ServerManager.sendAndAwait(command, 4000, 700, echo = !command.startsWith("authme")) {
            if (command.startsWith("authme")) Regex("regist|password|Unknown", RegexOption.IGNORE_CASE).containsMatchIn(it)
            else it.isNotBlank() && !it.contains("issued server command")
        }
            .filterNot { it.contains("issued server command") }.map { it.replace(Regex("""^\[[A-Za-z]+]\s*"""), "") }
        val t = out.joinToString("\n")
        onAnswer(
            when {
                t.isBlank() -> "Listo"
                t.contains("No player by that name", true) || t.contains("Player not found", true) || t.contains("never joined", true) -> "Ese jugador no se encontró. Tiene que haber entrado al servidor (o estar conectado)."
                t.contains("Unknown or incomplete command", true) || t.contains("Unknown command", true) -> "El plugin no está cargado: reinicia el servidor."
                t.contains("Successfully registered", true) -> "Registrado"
                t.contains("Password changed", true) -> "Contraseña cambiada"
                t.contains("Successfully unregistered", true) || t.contains("was unregistered", true) -> "Registro borrado"
                t.contains("already registered", true) -> "Ese jugador ya estaba registrado"
                else -> t.take(900)
            },
        )
    }
}

@Composable
private fun Answer(text: String?, onClose: () -> Unit) {
    if (text == null) return
    Spacer(Modifier.height(12.dp))
    GlassCard(Modifier.fillMaxWidth(), highlight = Palette.Info, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClose, Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, "Cerrar", tint = Palette.TextDim) }
        }
    }
}

@Composable
private fun GriefPanel() {
    var who by rememberSaveable { mutableStateOf(KnownPlayers.all().firstOrNull()?.name) }
    var answer by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    Text("Cómo se usa: con una pala de oro tocas dos esquinas y la zona queda protegida. Con un palo se ven los terrenos.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    Spacer(Modifier.height(10.dp))
    PlayerPicker(who, { who = it }, tint = Palette.Ok)
    ActionGroup("") {
        SoftButton("Pala y palo a todos", GameIcons.Shovel, { CmdRunner.run(listOf("give @a minecraft:golden_shovel", "give @a minecraft:stick")) }, tint = Palette.Warn)
        SoftButton("+1000 bloques", Icons.Rounded.AddCircle, { need(who) { ask("adjustbonusclaimblocks $it 1000") { r -> answer = r } } }, tint = Palette.Ok)
        SoftButton("Ver sus terrenos", Icons.AutoMirrored.Rounded.List, { need(who) { ask("claimslist $it") { r -> answer = r } } }, tint = Palette.Info)
        SoftButton("Borrar sus terrenos", Icons.Rounded.DeleteForever, { need(who) { confirm = true } }, tint = Palette.Bad)
    }
    Answer(answer) { answer = null }
    Note("Para dejar entrar a un amigo a tu terreno: /trust nombre. Para quitarlo: /untrust nombre. También frena las explosiones de creeper en la superficie.")
    if (confirm) ConfirmDialog("Borrar terrenos", "¿Borrar todos los terrenos de $who?", confirm = "Borrar", danger = true, onConfirm = { ask("deleteallclaims $who") { answer = it } }, onDismiss = { confirm = false })
}

@Composable
private fun EssentialsPanel() {
    val players by ServerManager.players.collectAsState()
    var who by rememberSaveable { mutableStateOf(players.firstOrNull()?.name) }
    var answer by remember { mutableStateOf<String?>(null) }
    var announce by remember { mutableStateOf(false) }
    fun p(c: (String) -> String) = need(who) { ask(c(it)) { r -> answer = r } }
    PlayerPicker(who, { who = it }, onlineOnly = true, tint = Palette.Warn)
    ActionGroup("Para ese jugador (debe estar conectado)") {
        SoftButton("Volar sí o no", GameIcons.Feather, { p { "fly $it" } }, tint = Palette.Info)
        SoftButton("Modo dios sí o no", GameIcons.Star, { p { "god $it" } }, tint = Palette.Warn)
        SoftButton("Curar", GameIcons.HeartPulse, { p { "heal $it" } }, tint = Palette.Ok)
        SoftButton("Silenciar sí o no", Icons.Rounded.VolumeOff, { p { "mute $it" } }, tint = Palette.Bad)
        SoftButton("Ocultar sí o no", GameIcons.EyeOff, { p { "vanish $it" } }, tint = Palette.TextDim)
        SoftButton("Correr x3", GameIcons.Run, { p { "speed walk 3 $it" } }, tint = Palette.Info)
    }
    ActionGroup("Para todos") {
        SoftButton("Anuncio", GameIcons.BellRing, { announce = true }, tint = Palette.Info)
        SoftButton("Curar a todos", GameIcons.Heart, { ask("heal *") { answer = it } }, tint = Palette.Ok)
        SoftButton("Recargar plugin", Icons.Rounded.Refresh, { ask("essentials reload") { answer = "EssentialsX recargado" } }, tint = Palette.TextDim)
    }
    Answer(answer) { answer = null }
    if (announce) InputDialog("Anuncio para todos", "Mensaje", confirm = "Enviar", onConfirm = { CmdRunner.run("broadcast $it") }, onDismiss = { announce = false })
}

@Composable
private fun OpenInvPanel() {
    Text(
        "OpenInv solo se usa dentro del juego, siendo admin:\n\n/openinv nombre  abre su inventario\n/openender nombre  abre su cofre de ender\n\nPuedes mover y sacar cosas aunque la persona no esté conectada.",
        color = Palette.TextDim,
    )
    Note("Desde la app también puedes ver el inventario de alguien conectado: Jugadores → toca su nombre → Objetos.")
}

@Composable
private fun AuthPanel() {
    var who by rememberSaveable { mutableStateOf(KnownPlayers.all().firstOrNull()?.name) }
    var answer by remember { mutableStateOf<String?>(null) }
    var register by remember { mutableStateOf(false) }
    var change by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    Text("Cada quien se registra solo la primera vez con /register contraseña contraseña. Aquí puedes ayudarles.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
    Spacer(Modifier.height(10.dp))
    PlayerPicker(who, { who = it }, tint = Palette.Java)
    ActionGroup("") {
        SoftButton("Registrar", Icons.Rounded.PersonAdd, { need(who) { register = true } }, tint = Palette.Ok)
        SoftButton("Cambiar contraseña", Icons.Rounded.Password, { need(who) { change = true } }, tint = Palette.Warn)
        SoftButton("Borrar registro", Icons.Rounded.PersonRemove, { need(who) { delete = true } }, tint = Palette.Bad)
    }
    Answer(answer) { answer = null }
    if (register) InputDialog("Registrar a $who", "Contraseña", onConfirm = { ask("authme register $who ${it.replace(" ", "")}") { r -> answer = r } }, onDismiss = { register = false })
    if (change) InputDialog("Contraseña nueva de $who", "Contraseña", onConfirm = { ask("authme password $who ${it.replace(" ", "")}") { r -> answer = r } }, onDismiss = { change = false })
    if (delete) ConfirmDialog("Borrar registro", "¿Borrar el registro de $who? Tendrá que poner una contraseña nueva al entrar.", confirm = "Borrar", danger = true, onConfirm = { ask("authme unregister $who") { answer = it } }, onDismiss = { delete = false })
}

@Composable
private fun GrimPanel() {
    var answer by remember { mutableStateOf<String?>(null) }
    Text("Ya está protegiendo: no hay que configurar nada. Si alguien hace trampa, lo regresa a su lugar y lo avisa en la consola.", color = Palette.TextDim)
    ActionGroup("") {
        SoftButton("Ver versión", Icons.Rounded.Info, { ask("grim version") { answer = it } }, tint = Palette.Info)
        SoftButton("Recargar", Icons.Rounded.Refresh, { ask("grim reload") { answer = it } }, tint = Palette.TextDim)
    }
    Answer(answer) { answer = null }
    Note("En el juego, un admin puede escribir /grim alerts para ver los avisos en el chat.")
}

@Composable
private fun LuckPanel() {
    var who by rememberSaveable { mutableStateOf(KnownPlayers.all().firstOrNull()?.name) }
    var answer by remember { mutableStateOf<String?>(null) }
    var newGroup by remember { mutableStateOf(false) }
    var setGroup by remember { mutableStateOf(false) }
    PlayerPicker(who, { who = it }, tint = MaterialTheme.colorScheme.secondary)
    ActionGroup("") {
        SoftButton("Crear rango", GameIcons.Crown, { newGroup = true }, tint = Palette.Warn)
        SoftButton("Darle un rango", GameIcons.Medal, { need(who) { setGroup = true } }, tint = Palette.Ok)
        SoftButton("Ver sus rangos", Icons.AutoMirrored.Rounded.List, { need(who) { ask("lp user $it info") { r -> answer = r } } }, tint = Palette.Info)
        SoftButton("Ver todos los rangos", GameIcons.AccountGroup, { ask("lp listgroups") { answer = it } }, tint = Palette.Bedrock)
        SoftButton("Quitarle los rangos", Icons.Rounded.PersonRemove, { need(who) { ask("lp user $it parent clear") { r -> answer = r } } }, tint = Palette.Bad)
    }
    Answer(answer) { answer = null }
    Note("Para decidir los permisos con calma, escribe /lp editor en el juego: abre una página donde se marcan con el dedo.")
    if (newGroup) InputDialog("Crear rango", "Nombre (ej. vip)", onConfirm = { ask("lp creategroup ${it.lowercase().replace(' ', '_')}") { r -> answer = r } }, onDismiss = { newGroup = false })
    if (setGroup) InputDialog("Rango para $who", "Nombre del rango (ej. vip)", onConfirm = { ask("lp user $who parent add ${it.lowercase().replace(' ', '_')}") { r -> answer = r } }, onDismiss = { setGroup = false })
}
