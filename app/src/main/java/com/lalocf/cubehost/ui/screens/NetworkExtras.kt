package com.lalocf.cubehost.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Fmt
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.tools.NetTools
import com.lalocf.cubehost.tools.OnlineAddress
import com.lalocf.cubehost.tools.Upnp
import com.lalocf.cubehost.tools.SavedAddress
import com.lalocf.cubehost.tools.XboxBroadcast
import com.lalocf.cubehost.ui.components.*
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.launch

/** Elegir y fijar la dirección del modo en línea de Geyser. */
@Composable
fun OnlineAddressPanel() {
    val ctx = LocalContext.current
    val settings by Settings.state.collectAsState()
    val current by ServerManager.onlineAddress.collectAsState()
    val saved by OnlineAddress.saved.collectAsState()
    val link by OnlineAddress.operatorLink.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmNew by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val locked = settings.nxsLockedId.isNotEmpty()
    val currentSaved = current?.let { c -> saved.firstOrNull { it.id == OnlineAddress.idOf(c) } }

    LaunchedEffect(current) { OnlineAddress.load() }

    GlassCard(Modifier.fillMaxWidth(), highlight = if (locked) Palette.Ok else null, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Badge, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Tu dirección en línea", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (locked) Pill("Fijada", Icons.Rounded.Lock, Palette.Ok)
        }
        Spacer(Modifier.height(8.dp))
        val shown = current ?: settings.nxsLockedAddress.ifEmpty { null }
        if (shown != null) {
            val (host, port) = NetTools.split(shown, settings.bedrockPort)
            Text("$host\nPuerto $port", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
            Text(
                if (current == null) "Se usará al encender el servidor" else if (locked && currentSaved?.id == settings.nxsLockedId) "Esta dirección ya no cambiará" else "Dirección actual",
                style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
            )
        } else {
            Text("Enciende el servidor con el modo en línea para recibir una dirección.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (currentSaved != null && settings.nxsLockedId != currentSaved.id) {
                SoftButton("Aceptar esta", Icons.Rounded.CheckCircle, {
                    OnlineAddress.lock(currentSaved); UiBus.toast("Listo: ${currentSaved.address} quedó fijada")
                }, tint = Palette.Ok)
            }
            SoftButton("Cambiar dirección", Icons.Rounded.Autorenew, { confirmNew = true }, enabled = busy == null && settings.bedrockOnline)
            if (locked) SoftButton("Soltar", Icons.Rounded.LockOpen, { OnlineAddress.unlock() }, tint = Palette.TextDim)
            current?.let { c -> SoftButton("Copiar", Icons.Rounded.ContentCopy, { copyText(ctx, NetTools.split(c, settings.bedrockPort).first) }, tint = Palette.Info) }
            link?.let { l -> SoftButton("Panel del servicio", Icons.Rounded.OpenInNew, { openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(l))) }, tint = Palette.Bedrock) }
        }
        busy?.let {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (saved.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Direcciones que ya te dieron", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            saved.forEach { a -> SavedRow(a, a.id == settings.nxsLockedId, a.address == current, busy == null) { action ->
                when (action) {
                    0 -> {
                        busy = "Cambiando a ${a.address}…"
                        AppScope.launch {
                            try {
                                OnlineAddress.useAndRestart(a); UiBus.toast("Usando ${a.address}")
                            } catch (e: Exception) {
                                UiBus.toast(e.message ?: "Error")
                            }
                            busy = null
                        }
                    }
                    else -> OnlineAddress.forget(a)
                }
            } }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "El servicio de GeyserMC es quien pone el nombre: no se puede escribir uno a mano. Con \"Cambiar dirección\" pides otra hasta que te guste " +
                "y con \"Aceptar\" la fijas: CubeHost guarda su identidad y la restaura en cada arranque para que no cambie. " +
                "Si quieres un nombre 100% tuyo (como lalocf.duckdns.org) usa el Nombre personalizado de abajo con una VPN o puertos abiertos.",
            style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
        )
        TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Ocultar opciones avanzadas" else "Opciones avanzadas") }
        AnimatedVisibility(advanced) {
            Column {
                var cc by remember { mutableStateOf(settings.nxsCountry) }
                var tok by remember { mutableStateOf(settings.nxsToken) }
                OutlinedTextField(
                    cc, { v -> cc = v.filter { it.isLetter() }.take(2).uppercase() },
                    label = { Text("País (2 letras, ej. MX)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Ayuda al servicio a elegir un servidor cercano") },
                )
                OutlinedTextField(
                    tok, { tok = it.trim() }, label = { Text("Token del servicio (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Solo si tienes una cuenta en el servicio de señalización") },
                )
                SoftButton("Guardar", Icons.Rounded.Save, {
                    Settings.update { it.copy(nxsCountry = cc, nxsToken = tok) }
                    UiBus.toast(if (ServerManager.isActive) "Guardado: reinicia el servidor" else "Guardado")
                })
            }
        }
    }

    if (confirmNew) {
        ConfirmDialog(
            "¿Pedir otra dirección?",
            "El servidor se reiniciará y el servicio dará una dirección nueva. La actual queda guardada en la lista por si quieres volver a ella. " +
                "Tus amigos tendrán que usar la nueva.",
            confirm = "Pedir otra",
            onConfirm = {
                busy = "Pidiendo una dirección nueva…"
                AppScope.launch {
                    try {
                        OnlineAddress.newAddressRestart()
                    } catch (e: Exception) {
                        UiBus.toast(e.message ?: "Error")
                    }
                    busy = null
                }
            },
            onDismiss = { confirmNew = false },
        )
    }
}

@Composable
private fun SavedRow(a: SavedAddress, locked: Boolean, active: Boolean, enabled: Boolean, onAction: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (locked) Icons.Rounded.Lock else if (active) Icons.Rounded.RadioButtonChecked else Icons.Rounded.History, null,
            tint = if (locked) Palette.Ok else Palette.TextDim, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(a.address, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            Text("Hace ${Fmt.duration(System.currentTimeMillis() - a.savedAt)}", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
        }
        if (!locked) TextButton(onClick = { onAction(0) }, enabled = enabled) { Text("Usar y fijar") }
        IconButton(onClick = { onAction(1) }) { Icon(Icons.Rounded.Close, "Olvidar", tint = Palette.TextDim) }
    }
}

/** MCXboxBroadcast: el servidor aparece en la pestaña Amigos. */
@Composable
fun XboxPanel() {
    val ctx = LocalContext.current
    var installed by remember { mutableStateOf(XboxBroadcast.installed) }
    var busy by remember { mutableStateOf(false) }
    val code by XboxBroadcast.authCode.collectAsState()
    val url by XboxBroadcast.authUrl.collectAsState()
    val ok by XboxBroadcast.sessionOk.collectAsState()

    if (!installed) {
        GradientButton("Instalar MCXboxBroadcast", Icons.Rounded.Download, {
            busy = true
            AppScope.launch {
                try {
                    XboxBroadcast.install(); installed = true
                    UiBus.toast(if (ServerManager.isActive) "Instalado: reinicia el servidor" else "Instalado: enciende el servidor")
                } catch (e: Exception) {
                    UiBus.toast(e.message ?: "Error")
                }
                busy = false
            }
        }, Modifier.fillMaxWidth(), loading = busy)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (ok) "Visible en Amigos" else "Instalado", Icons.Rounded.CheckCircle, if (ok) Palette.Ok else Palette.Info)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { XboxBroadcast.remove(); installed = false; UiBus.toast("Quitado (reinicia el servidor)") }) { Text("Quitar") }
        }
    }
    code?.let { c ->
        Spacer(Modifier.height(10.dp))
        GlassCard(Modifier.fillMaxWidth(), highlight = Palette.Warn, padding = PaddingValues(12.dp)) {
            Text("Inicia sesión con la cuenta de Xbox del servidor", style = MaterialTheme.typography.titleSmall)
            Text(c, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Palette.Warn)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("Copiar código", Icons.Rounded.ContentCopy, { copyText(ctx, c) })
                SoftButton("Abrir página", Icons.Rounded.OpenInNew, { openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url))) }, tint = Palette.Info)
            }
        }
    }
}

/** Tarjeta para compartir la dirección con un QR o por mensaje. */
@Composable
fun ShareCard(lan: String, bedrockPort: Int, javaPort: Int, online: String?) {
    val ctx = LocalContext.current
    val settings by Settings.state.collectAsState()
    val door by Upnp.state.collectAsState()
    val options = buildList {
        online?.let { NetTools.split(it, bedrockPort).let { (h, p) -> add(Triple("En línea", h, p)) } }
        door.door?.takeIf { !it.hidden && it.ip.isNotEmpty() }?.let { add(Triple("Puerto abierto", it.ip, it.bedrock)) }
        add(Triple("Casa (Wi-Fi)", lan, bedrockPort))
        if (settings.duckDomain.isNotBlank()) add(Triple("Nombre", settings.duckDomain.removeSuffix(".duckdns.org") + ".duckdns.org", bedrockPort))
    }
    var sel by remember { mutableIntStateOf(0) }
    var showQr by remember { mutableStateOf(false) }
    val (label, addr, bed) = options[sel.coerceIn(0, options.size - 1)]
    val text = "¡Únete a mi servidor de Minecraft!\nDirección: $addr\nPuerto: $bed" + if (label == "En línea") "" else "\nEn Java: $addr:$javaPort"

    GlassCard(Modifier.fillMaxWidth().enterAnim(0)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Share, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Compartir con tus amigos", style = MaterialTheme.typography.titleMedium)
                Text("Manda la dirección por mensaje o que escaneen un QR", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, (l) -> SoftChip(sel == i, { sel = i }, label = { Text(l) }) }
        }
        Text(addr + "\nBedrock: puerto $bed" + if (label == "En línea") "" else " · Java: $javaPort", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton("Compartir", Icons.Rounded.Share, {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                openSafe(ctx, Intent.createChooser(i, "Compartir servidor ($label)"))
            })
            SoftButton(if (showQr) "Ocultar QR" else "Código QR", Icons.Rounded.QrCode2, { showQr = !showQr }, tint = Palette.Info)
            SoftButton("Copiar", Icons.Rounded.ContentCopy, { copyText(ctx, addr) }, tint = Palette.TextDim)
        }
        AnimatedVisibility(showQr) {
            val bmp = remember(text) { qrBitmap(text, 520) }
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    Image(
                        bmp.asImageBitmap(), "QR",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(androidx.compose.ui.graphics.Color.White).padding(10.dp),
                    )
                }
            }
        }
    }
}

internal fun qrBitmap(text: String, size: Int): android.graphics.Bitmap? = try {
    val m = com.google.zxing.qrcode.QRCodeWriter().encode(
        text, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
        mapOf(com.google.zxing.EncodeHintType.MARGIN to 1, com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8"),
    )
    val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    android.graphics.Bitmap.createBitmap(px, size, size, android.graphics.Bitmap.Config.ARGB_8888)
} catch (_: Exception) {
    null
}
