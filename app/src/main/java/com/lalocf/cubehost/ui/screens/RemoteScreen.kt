package com.lalocf.cubehost.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.remote.FarLink
import com.lalocf.cubehost.remote.Paired
import com.lalocf.cubehost.remote.RemoteClient
import com.lalocf.cubehost.remote.RemoteHost
import com.lalocf.cubehost.remote.RemoteLink
import com.lalocf.cubehost.remote.RemoteStore
import com.lalocf.cubehost.server.LogLine
import com.lalocf.cubehost.server.Planner
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.server.Visits
import com.lalocf.cubehost.tools.Notices
import com.lalocf.cubehost.ui.Nav
import com.lalocf.cubehost.ui.Route
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.flow.MutableStateFlow

/** Enlace que llegó por QR, por la cámara del teléfono o pegado: se pregunta antes de usarlo. */
object RemoteInbox {
    val link = MutableStateFlow<RemoteLink?>(null)
    fun offer(text: String?): Boolean {
        val l = RemoteLink.parse(text.orEmpty()) ?: return false
        link.value = l; return true
    }
}

fun linkColor(l: FarLink) = when (l) { FarLink.ON -> Palette.Ok; FarLink.LOST -> Palette.Bad; FarLink.LOOKING -> Palette.Warn; FarLink.OFF -> Palette.TextDim }

@Composable
private fun Note(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp))

@Composable
fun RemoteScreen(nav: Nav, onBack: () -> Unit) {
    val c by RemoteStore.state.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(if (c.using.isNotEmpty() || c.servers.isNotEmpty() && c.devices.isEmpty()) 1 else 0) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Control a distancia", subtitle = "Maneja tu servidor desde cualquier lugar", onBack = onBack)
        SegmentedTabs(listOf("Dejar este en casa", "Controlar otro"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 40.dp)) {
            if (tab == 0) HostPart(nav) else ClientPart()
        }
    }
}

@Composable
private fun HostPart(nav: Nav) {
    val ctx = LocalContext.current
    val c by RemoteStore.state.collectAsState()
    val relays by RemoteHost.relays.collectAsState()
    val active by RemoteHost.active.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<Pair<String, RemoteLink>?>(null) }
    var remove by remember { mutableStateOf<Paired?>(null) }
    var relay by remember { mutableStateOf(false) }
    if (c.using.isNotEmpty()) {
        EmptyState(GameIcons.Server, "Este teléfono controla a otro", "Para dejar aquí el servidor, primero vuelve a este teléfono en la otra pestaña.")
        return
    }
    GlassCard(Modifier.fillMaxWidth(), highlight = if (relays > 0) Palette.Ok else null) {
        CardHeader(
            GameIcons.Home, if (!c.on || c.devices.isEmpty()) "Sin compartir" else if (relays > 0) "Listo para controlarse" else "Conectando…",
            if (relays > 0) Palette.Ok else Palette.TextDim,
            if (c.devices.isEmpty()) "Agrega el teléfono o la tablet que te vas a llevar" else if (relays > 0) "Funciona desde cualquier internet, sin abrir puertos" else if (c.on) "Revisa que haya internet" else "Está pausado",
        )
        if (c.devices.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SettingSwitch("Permitir el control", "También con el servidor apagado, para encenderlo de lejos", c.on, { v -> RemoteStore.update { it.copy(on = v) }; RemoteHost.sync(ctx) }, Icons.Rounded.SettingsRemote)
        }
    }
    if (c.devices.isNotEmpty()) SectionTitle("Aparatos que lo controlan")
    c.devices.forEach { d ->
        GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { shown = d.name to RemoteHost.link(d) }, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Smartphone, if (d.id in active) Palette.Ok else Palette.Info, 40.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        (if (d.full) "Puede controlar" else "Solo puede ver") + " · " + if (d.id in active) "conectado ahora" else if (d.seen == 0L) "toca para ver su QR" else Fmt.ago(d.seen),
                        style = MaterialTheme.typography.bodySmall, color = if (d.id in active) Palette.Ok else Palette.TextDim,
                    )
                }
                IconButton({ remove = d }) { Icon(Icons.Rounded.DeleteOutline, "Quitar", tint = Palette.Bad) }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    GradientButton("Agregar aparato", Icons.Rounded.Add, { adding = true }, Modifier.fillMaxWidth())
    if (c.devices.isNotEmpty() && !Notices.power(ctx).ignoringOptimizations) {
        SectionTitle("Para que no se duerma")
        GlassCard(Modifier.fillMaxWidth(), highlight = Palette.Warn, onClick = { Notices.askBattery(ctx) }) {
            CardHeader(Icons.Rounded.BatteryAlert, "Quitar el límite de batería", Palette.Warn, "Sin esto Android lo pausa con la pantalla apagada")
        }
    }
    SectionTitle("Más opciones")
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        MenuRow("Usar mi propio relevo", c.broker.ifBlank { "Ahora usa dos públicos y gratuitos" }, Icons.Rounded.Hub, Palette.Bedrock, { relay = true })
        MenuRow("Control en la misma red", "Con dirección y contraseña, sin internet", Icons.Rounded.Wifi, Palette.Info, { nav.push(Route.Settings("control")) })
    }
    Note("Deja este teléfono con internet y cargando. Los dos aparatos se encuentran por un relevo público de internet, pero todo va cifrado: sin el código nadie puede leerlo ni mandar órdenes. No lo compartas con quien no quieras que controle tu servidor.")

    if (adding) {
        var name by remember { mutableStateOf("") }
        var full by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { adding = false }, containerColor = Palette.CardHi, title = { Text("Agregar aparato") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre, por ejemplo Mi iPhone") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(10.dp))
                    SettingSwitch("Puede controlar", if (full) "Encender, apagar y mandar comandos" else "Solo verá el estado y la consola", full, { full = it }, Icons.Rounded.SettingsRemote)
                }
            },
            confirmButton = { TextButton({ val n = name.trim().ifBlank { "Aparato ${c.devices.size + 1}" }; shown = n to RemoteHost.pair(n, full); adding = false }) { Text("Crear código", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ adding = false }) { Text("Cancelar") } },
        )
    }
    shown?.let { (n, l) -> CodeDialog(n, l) { shown = null } }
    remove?.let { d ->
        ConfirmDialog("Quitar ${d.name}", "Su código deja de servir de inmediato.", confirm = "Quitar", danger = true, onConfirm = { RemoteStore.update { x -> x.copy(devices = x.devices.filter { it.id != d.id }) }; RemoteHost.sync(ctx) }, onDismiss = { remove = null })
    }
    if (relay) InputDialog(
        "Mi propio relevo", "mqtts://usuario:clave@servidor:8883", initial = c.broker, confirm = "Guardar",
        extra = { Note("Déjalo vacío para usar los públicos. Si lo cambias, vuelve a leer el QR en los otros aparatos.") },
        onConfirm = { v -> RemoteStore.update { it.copy(broker = v.trim()) }; RemoteHost.sync(ctx) }, onDismiss = { relay = false },
    )
}

@Composable
private fun CodeDialog(name: String, link: RemoteLink, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val text = link.toString()
    val active by RemoteHost.active.collectAsState()
    val c by RemoteStore.state.collectAsState()
    val here = c.devices.firstOrNull { it.name == name }?.id in active
    AlertDialog(
        onDismissRequest = onClose, containerColor = Palette.CardHi, title = { Text(name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                val bmp = remember(text) { qrBitmap(text, 640) }
                if (bmp != null) Image(bmp.asImageBitmap(), "QR del control a distancia", Modifier.size(230.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (here) "Conectado" else "En el otro aparato abre CubeHost → Control a distancia → Controlar otro, y lee este QR o pega el código.",
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = if (here) Palette.Ok else Palette.TextDim,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Copiar código", Icons.Rounded.ContentCopy, { copyQuiet(ctx, text) }, tint = Palette.Info)
                    SoftButton("Enviar", Icons.Rounded.Share, { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Enviar código")) }, tint = Palette.Ok)
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Listo") } },
    )
}

private fun copyQuiet(ctx: Context, t: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("CubeHost", t)); UiBus.toast("Código copiado")
}

/** Leer el QR con la cámara o pegar el código. */
/** El lector de QR, sin que voltee la pantalla. */
class QrActivity : com.journeyapps.barcodescanner.CaptureActivity()

@Composable
fun AddServerButtons(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var paste by remember { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r -> if (r.contents != null && !RemoteInbox.offer(r.contents)) UiBus.toast("Ese QR no es de CubeHost") }
    Column(modifier) {
        GradientButton("Leer QR", Icons.Rounded.QrCodeScanner, {
            scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Apunta al QR que muestra el otro aparato").setBeepEnabled(false).setCaptureActivity(QrActivity::class.java))
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SoftButton("Pegar código", Icons.Rounded.ContentPaste, {
            val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
            if (!RemoteInbox.offer(clip)) paste = true
        }, Modifier.fillMaxWidth(), tint = Palette.Info)
    }
    if (paste) InputDialog("Pegar código", "cubehost://control…", confirm = "Agregar", singleLine = false, onConfirm = { if (!RemoteInbox.offer(it)) UiBus.toast("Ese código no es válido") }, onDismiss = { paste = false })
}

@Composable
private fun ClientPart() {
    val c by RemoteStore.state.collectAsState()
    val link by RemoteClient.link.collectAsState()
    var forget by remember { mutableStateOf<String?>(null) }
    if (c.servers.isEmpty()) EmptyState(Icons.Rounded.SettingsRemote, "Ningún servidor todavía", "En el aparato que se queda con el servidor toca \"Agregar aparato\" y lee aquí su QR. Puede ser otro Android o un iPhone.")
    c.servers.forEach { s ->
        val using = s.id == c.using
        GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { RemoteClient.use(if (using) "" else s.id) }, highlight = if (using) linkColor(link) else null, padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(GameIcons.Server, if (using) linkColor(link) else Palette.Info, 40.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Text(if (using) link.label else if (s.full) "Toca para controlarlo" else "Toca para verlo (sin permiso de controlar)", style = MaterialTheme.typography.bodySmall, color = if (using) linkColor(link) else Palette.TextDim)
                }
                if (using) SoftButton("Salir", null, { RemoteClient.use("") }, tint = Palette.Warn)
                else IconButton({ forget = s.id }) { Icon(Icons.Rounded.DeleteOutline, "Quitar", tint = Palette.Bad) }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    AddServerButtons(Modifier.fillMaxWidth())
    Note("Mientras controlas otro servidor, Inicio, Consola, Jugadores, Forja, Mundo, Reglas y Arena trabajan con ese. Lo que usa archivos (plugins, mundos, texturas) se hace en el aparato que lo tiene.")
    forget?.let { id -> ConfirmDialog("Quitar servidor", "Para volver a controlarlo hará falta leer su QR otra vez.", confirm = "Quitar", danger = true, onConfirm = { RemoteClient.forget(id) }, onDismiss = { forget = null }) }
}

/** Pregunta antes de usar un enlace que llegó de fuera. */
@Composable
fun RemoteInboxDialog(onAccept: () -> Unit) {
    val l by RemoteInbox.link.collectAsState()
    l?.let { x ->
        AlertDialog(
            onDismissRequest = { RemoteInbox.link.value = null }, containerColor = Palette.CardHi,
            title = { Text("Controlar \"${x.name}\"") },
            text = { Text(if (x.full) "Podrás encenderlo, apagarlo y mandar comandos desde aquí, estés donde estés." else "Podrás ver su estado y su consola, sin cambiar nada.", color = Palette.TextDim) },
            confirmButton = { TextButton({ RemoteInbox.link.value = null; RemoteClient.add(x); if (RemoteClient.on) onAccept() }) { Text("Conectar", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton({ RemoteInbox.link.value = null }) { Text("Cancelar") } },
        )
    }
}

/** Arriba de Inicio mientras se controla otro aparato. */
@Composable
fun FarBanner(nav: Nav) {
    val link by RemoteClient.link.collectAsState()
    val info by RemoteClient.info.collectAsState()
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), onClick = { nav.push(Route.Remote) }, highlight = linkColor(link), padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.SettingsRemote, linkColor(link), 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(info.name.ifBlank { "Otro aparato" }, style = MaterialTheme.typography.titleSmall)
                Text(
                    when (link) { FarLink.ON -> if (info.full) "Conectado a distancia" else "Conectado, solo para ver"; FarLink.LOST -> "No contesta. ¿Tiene internet y CubeHost abierto?"; else -> link.label },
                    style = MaterialTheme.typography.bodySmall, color = linkColor(link),
                )
            }
            SoftButton("Salir", null, { RemoteClient.use("") }, tint = Palette.TextDim)
        }
    }
}

/** Pantallas que trabajan con archivos: no se pueden usar a distancia. */
@Composable
fun NotFromHere(title: String, onBack: (() -> Unit)?) {
    val info by RemoteClient.info.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, onBack = onBack)
        EmptyState(Icons.Rounded.PhoneAndroid, "Esto se hace en ${info.name.ifBlank { "el otro aparato" }}", "Necesita los archivos del servidor. Desde aquí puedes encenderlo, ver la consola, mandar comandos, cuidar jugadores y hacer respaldos.")
    }
}

// ---------------- Chat ----------------

data class ChatLine(val id: Long, val who: String?, val text: String, val time: String)
private val chatRx = Regex("""^\[(\d\d:\d\d):\d\d [A-Z]+]: (?:\[Not Secure] )?<([^>]+)> (.*)$""")
private val sayRx = Regex("""^\[(\d\d:\d\d):\d\d [A-Z]+]: (?:\[Not Secure] )?\[(?:Server|Rcon)] (.*)$""")
private val moveRx = Regex("""^\[(\d\d:\d\d):\d\d [A-Z]+]: (\S+ (?:joined|left) the game|\S+ has (?:made the advancement|completed the challenge|reached the goal) .*)$""")
fun chatOf(l: LogLine): ChatLine? {
    chatRx.find(l.text)?.let { return ChatLine(l.id, it.groupValues[2], it.groupValues[3], it.groupValues[1]) }
    sayRx.find(l.text)?.let { return ChatLine(l.id, "", it.groupValues[2], it.groupValues[1]) }
    moveRx.find(l.text)?.let { m ->
        val t = m.groupValues[2]
        return ChatLine(l.id, null, when {
            t.endsWith("joined the game") -> t.substringBefore(" ") + " entró"
            t.endsWith("left the game") -> t.substringBefore(" ") + " salió"
            else -> t.substringBefore(" ") + " consiguió " + t.substringAfter("[").substringBefore("]")
        }, m.groupValues[1])
    }
    return null
}

@Composable
fun ChatScreen(onBack: () -> Unit) {
    val logs by ServerManager.logs.collectAsState()
    val state by ServerManager.state.collectAsState()
    val chat = remember(logs) { logs.mapNotNull(::chatOf) }
    val list = rememberLazyListState()
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(chat.lastOrNull()?.id) { if (chat.isNotEmpty()) list.scrollToItem(chat.size - 1) }
    fun send() { val t = text.trim(); if (t.isEmpty()) return; if (state != ServerState.RUNNING) { UiBus.toast("Enciende el servidor para escribir"); return }; ServerManager.send("say $t", echo = false); text = "" }
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("Chat", subtitle = "Lo que dicen en el juego. Tú escribes como el servidor", onBack = onBack)
        Box(Modifier.weight(1f)) {
            if (chat.isEmpty()) EmptyState(GameIcons.Chat, "Nadie ha escrito", "Aquí salen los mensajes, quién entra y los logros.")
            else LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chat, key = { it.id }) { c ->
                    if (c.who == null) Text("${c.text} · ${c.time}", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, textAlign = TextAlign.Center)
                    else {
                        val mine = c.who.isEmpty()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
                            if (!mine) { PlayerAvatar(c.who, 32); Spacer(Modifier.width(8.dp)) }
                            Column(
                                Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(if (mine) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Palette.CardHi).padding(horizontal = 14.dp, vertical = 9.dp),
                            ) {
                                if (!mine) Text(c.who, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(c.text, style = MaterialTheme.typography.bodyMedium)
                                Text(c.time, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Escribe a todos") }, singleLine = true, shape = RoundedCornerShape(18.dp))
            IconButton({ send() }) { Icon(Icons.AutoMirrored.Rounded.Send, "Enviar", tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

// ---------------- Visitas ----------------

@Composable
fun VisitsScreen(onBack: () -> Unit) {
    val own by Visits.list.collectAsState()
    val far by RemoteClient.lists.collectAsState()
    val link by RemoteClient.link.collectAsState()
    if (ServerManager.remote) LaunchedEffect(link) { RemoteClient.refreshLists() }
    val all = if (ServerManager.remote) far.visits else own
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(10_000); now = System.currentTimeMillis() } }
    val totals = remember(all, now / 60_000) { all.groupBy { it.name }.map { (n, v) -> Triple(n, v.sumOf { (if (it.out > 0) it.out else now) - it.start }, v.size) }.sortedByDescending { it.second } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Visitas", subtitle = "Quién entró, cuándo y cuánto ha jugado", onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (all.isEmpty()) item { EmptyState(GameIcons.ClockOutline, "Todavía no hay visitas", "Se anotan desde esta versión, cada vez que alguien entra.") }
            if (totals.isNotEmpty()) item { SectionTitle("Más tiempo jugado") }
            items(totals.take(10), key = { "t-" + it.first }) { (n, ms, k) ->
                val part = ms.toFloat() / totals.first().second.coerceAtLeast(1)
                GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerAvatar(n, 36)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(n, style = MaterialTheme.typography.titleSmall); Spacer(Modifier.height(6.dp)); ProgressBar(part) }
                        Column(horizontalAlignment = Alignment.End) { Text(Fmt.duration(ms), style = MaterialTheme.typography.titleSmall); Text(if (k == 1) "1 visita" else "$k visitas", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim) }
                    }
                }
            }
            if (all.isNotEmpty()) item { SectionTitle("Últimas") }
            items(all.asReversed().take(80)) { v ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(if (v.out == 0L) Palette.Ok else Palette.TextDim))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(v.name, style = MaterialTheme.typography.bodyMedium); Text(Fmt.date(v.start), style = MaterialTheme.typography.bodySmall, color = Palette.TextDim) }
                    Text(if (v.out == 0L) "jugando" else Fmt.duration(v.out - v.start), color = if (v.out == 0L) Palette.Ok else Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ---------------- Horario ----------------

@Composable
fun PlannerSection() {
    val p by Planner.plan.collectAsState()
    val s by com.lalocf.cubehost.core.Settings.state.collectAsState()
    val ctx = LocalContext.current
    fun pick(now: Int, set: (Int) -> Unit) = android.app.TimePickerDialog(ctx, { _, h, m -> set(h * 60 + m) }, now / 60, now % 60, false).show()
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        SettingSwitch("Usar horario", "Se enciende y se apaga solo a la hora que elijas", p.on, { v -> Planner.update(p.copy(on = v)) }, GameIcons.ClockOutline)
        AnimatedVisibility(p.on) {
            Column {
                MenuRow("Encender", Fmt.clock(p.from), Icons.Rounded.PlayArrow, Palette.Ok, { pick(p.from) { v -> Planner.update(Planner.plan.value.copy(from = v)) } })
                MenuRow("Apagar", Fmt.clock(p.to) + if (p.to <= p.from) " del día siguiente" else "", Icons.Rounded.Stop, Palette.Bad, { pick(p.to) { v -> Planner.update(Planner.plan.value.copy(to = v)) } })
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("L", "M", "M", "J", "V", "S", "D").forEachIndexed { i, d -> SoftChip(i in p.days, { Planner.update(p.copy(days = if (i in p.days) p.days - i else p.days + i)) }, { Text(d) }) }
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        SettingSwitch("Encender al prender el teléfono", "Si se reinicia o se quedó sin batería, vuelve solo", s.startOnBoot, { v -> com.lalocf.cubehost.core.Settings.update { it.copy(startOnBoot = v) } }, Icons.Rounded.RestartAlt)
    }
    Note("Antes de apagarse avisa en el chat 30 segundos. Para que el horario funcione con la pantalla apagada, quita el límite de batería de CubeHost.")
}
