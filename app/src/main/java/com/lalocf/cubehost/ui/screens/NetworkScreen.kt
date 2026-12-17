package com.lalocf.cubehost.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.NetTools
import com.lalocf.cubehost.tools.PingResult
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@Composable
fun NetworkScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Settings.state.collectAsState()
    val state by ServerManager.state.collectAsState()
    var ips by remember { mutableStateOf(NetTools.localAddresses()) }
    var publicIp by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var javaRes by remember { mutableStateOf<PingResult?>(null) }
    var bedrockRes by remember { mutableStateOf<PingResult?>(null) }
    val javaPort = remember { PropertiesFile()["server-port"]?.toIntOrNull() ?: 25565 }
    val lan = ips.firstOrNull()?.ip ?: "127.0.0.1"

    fun test() {
        testing = true; javaRes = null; bedrockRes = null
        scope.launch {
            val j = async { NetTools.pingJava(lan, javaPort) }
            val b = async { NetTools.pingBedrock(lan, settings.bedrockPort) }
            javaRes = j.await(); bedrockRes = b.await()
            testing = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Conexión", subtitle = "Cómo entran tus amigos", onBack = onBack) {
            IconButton(onClick = { ips = NetTools.localAddresses() }) { Icon(Icons.Rounded.Refresh, "Actualizar") }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle("Direcciones de este teléfono")
            if (ips.isEmpty()) GlassCard(Modifier.fillMaxWidth()) {
                Text("Sin red. Conéctate a un Wi-Fi o activa la zona Wi-Fi para que otros se conecten.", color = Palette.Warn)
            }
            ips.forEachIndexed { i, a ->
                GlassCard(Modifier.fillMaxWidth().enterAnim(i)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Wifi, MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.ip, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${a.kind} · ${a.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { copyText(ctx, a.ip) }) { Icon(Icons.Rounded.ContentCopy, "Copiar") }
                    }
                }
            }

            SectionTitle("Datos para unirse")
            GlassCard(Modifier.fillMaxWidth()) {
                JoinRow(Icons.Rounded.PhoneAndroid, Palette.Bedrock, "Bedrock (celular, consola, Windows)", "Servidores → Agregar servidor", "$lan", "${settings.bedrockPort}") { copyText(ctx, lan) }
                Spacer(Modifier.height(14.dp))
                JoinRow(Icons.Rounded.Computer, Palette.Java, "Java (PC)", "Multijugador → Agregar servidor", "$lan:$javaPort", null) { copyText(ctx, "$lan:$javaPort") }
            }

            SectionTitle("Prueba de conexión")
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    "Revisa si el servidor responde dentro de la red. Si aquí sale bien pero tus amigos no entran, el problema está en el Wi-Fi o el router.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                GradientButton(
                    "Probar ahora", Icons.Rounded.NetworkCheck, { test() }, Modifier.fillMaxWidth(),
                    enabled = state == ServerState.RUNNING, loading = testing,
                )
                if (state != ServerState.RUNNING) {
                    Spacer(Modifier.height(6.dp))
                    Text("Inicia el servidor para probar.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                }
                AnimatedVisibility(javaRes != null || bedrockRes != null, enter = expandVertically() + fadeIn()) {
                    Column(Modifier.padding(top = 12.dp)) {
                        javaRes?.let { PingRow("Java (TCP $javaPort)", it) }
                        Spacer(Modifier.height(8.dp))
                        bedrockRes?.let { PingRow("Bedrock (UDP ${settings.bedrockPort})", it) }
                    }
                }
            }

            SectionTitle("Fuera de tu casa")
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Language, Palette.Info, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("IP pública", style = MaterialTheme.typography.titleSmall)
                        Text(publicIp ?: "Toca para consultarla", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftButton("Ver", null, { scope.launch { publicIp = NetTools.publicIp() ?: "No disponible" } })
                }
                Spacer(Modifier.height(12.dp))
                Tip("La forma más fácil: todos instalan Tailscale o ZeroTier (gratis) y usan la IP de la VPN que aparece arriba como \"VPN\".")
                Tip("Con abrir puertos en el router: redirige TCP $javaPort y UDP ${settings.bedrockPort} a la IP Wi-Fi de este teléfono.")
                Tip("Muchas compañías de internet y los datos móviles usan CG-NAT: ahí abrir puertos no funciona, usa una VPN.")
            }

            SectionTitle("Si no pueden conectarse")
            GlassCard(Modifier.fillMaxWidth()) {
                Tip("Todos deben estar en el mismo Wi-Fi. Algunos routers de invitados aíslan dispositivos (\"aislamiento AP\").")
                Tip("En Bedrock agrega el servidor a mano con la IP y el puerto ${settings.bedrockPort}; no esperes a que aparezca solo.")
                Tip("Si Bedrock dice que la versión es incompatible, actualiza Geyser en Plugins → Actualizaciones.")
                Tip("En la consola debe aparecer \"Started Geyser on\". Si no, revisa que Geyser esté instalado y activo.")
                Tip("Si juegas en este mismo teléfono usa la IP 127.0.0.1.")
            }
        }
    }
}

@Composable
private fun JoinRow(icon: ImageVector, color: androidx.compose.ui.graphics.Color, title: String, hint: String, address: String, port: String?, onCopy: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, color, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                if (port != null) "Dirección: $address   Puerto: $port" else "Dirección: $address",
                style = MaterialTheme.typography.labelLarge, color = color,
            )
        }
        IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, "Copiar") }
    }
}

@Composable
private fun PingRow(label: String, r: PingResult) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(if (r.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null, tint = if (r.ok) Palette.Ok else Palette.Bad, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                if (r.ok) "Responde en ${r.latencyMs} ms · ${r.version} · ${r.online}/${r.max} jugadores" else (r.error ?: "Sin respuesta"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun Tip(text: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Lightbulb, null, tint = Palette.Warn, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

