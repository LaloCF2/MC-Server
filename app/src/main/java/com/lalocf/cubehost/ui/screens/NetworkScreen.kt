package com.lalocf.cubehost.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.NetTools
import com.lalocf.cubehost.tools.PingResult
import com.lalocf.cubehost.ui.components.GlassCard
import com.lalocf.cubehost.ui.components.GradientButton
import com.lalocf.cubehost.ui.components.IconBadge
import com.lalocf.cubehost.ui.components.Pill
import com.lalocf.cubehost.ui.components.ScreenHeader
import com.lalocf.cubehost.ui.components.SectionTitle
import com.lalocf.cubehost.ui.components.SettingSwitch
import com.lalocf.cubehost.ui.components.SoftButton
import com.lalocf.cubehost.ui.components.enterAnim
import com.lalocf.cubehost.ui.theme.Palette
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private data class Vpn(val name: String, val desc: String, val search: String)

private val VPNS = listOf(
    Vpn("Tailscale", "La más fácil. Gratis hasta 100 dispositivos. Android, iPhone, Windows y Mac.", "Tailscale"),
    Vpn("ZeroTier", "Creas una red con un código y tus amigos se unen con ese código.", "ZeroTier One"),
    Vpn("NetBird", "Alternativa de código abierto, parecida a Tailscale.", "NetBird"),
)

@Composable
fun NetworkScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Settings.state.collectAsState()
    val state by ServerManager.state.collectAsState()
    val onlineAddress by ServerManager.onlineAddress.collectAsState()
    val onlineRegistered by ServerManager.onlineRegistered.collectAsState()
    val bedrockProblem by ServerManager.bedrockProblem.collectAsState()
    val resume by UiBus.resumeTick.collectAsState()
    val stun by ServerManager.stun.collectAsState()
    val door by com.lalocf.cubehost.tools.Upnp.state.collectAsState()
    val pf by com.lalocf.cubehost.tools.ProtonPf.state.collectAsState()
    var ips by remember(resume) { mutableStateOf(NetTools.localAddresses()) }
    var publicIp by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, PingResult>>>(emptyList()) }
    val javaPort = remember { PropertiesFile()["server-port"]?.toIntOrNull() ?: 25565 }
    val lan = NetTools.bestLanIp() ?: ips.firstOrNull()?.ip ?: "127.0.0.1"
    val running = state == ServerState.RUNNING

    fun test() {
        testing = true; results = emptyList()
        scope.launch {
            val out = mutableListOf<Pair<String, PingResult>>()
            val j = async { NetTools.pingJava(lan, javaPort) }
            val s = async { NetTools.checkSignaling(lan, settings.bedrockPort) }
            out += "Java (TCP $javaPort)" to j.await()
            out += "Bedrock NetherNet (TCP ${settings.bedrockPort})" to s.await()
            val legacy = NetTools.pingBedrock(lan, settings.bedrockPort, 1500)
            if (legacy.ok) out += "Bedrock antiguo RakNet (UDP)" to legacy
            if (settings.duckDomain.isNotBlank()) {
                val name = settings.duckDomain.removeSuffix(".duckdns.org") + ".duckdns.org"
                val ip = NetTools.resolve(name)
                out += "Nombre $name" to if (ip != null) PingResult(true, 0, "apunta a $ip") else PingResult(false, error = "no se pudo resolver")
            }
            results = out
            testing = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("Formas de jugar", subtitle = "Varias maneras de que tus amigos entren", onBack = onBack) {
            IconButton(onClick = { ips = NetTools.localAddresses() }) { Icon(Icons.Rounded.Refresh, "Actualizar") }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Prueba rápida
            GlassCard(Modifier.fillMaxWidth().enterAnim(0)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.NetworkCheck, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Prueba de conexión", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Revisa que Java y Bedrock respondan en $lan. Si aquí sale bien, el servidor está listo y lo que falla es la red.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                GradientButton("Probar ahora", Icons.Rounded.NetworkCheck, { test() }, Modifier.fillMaxWidth(), enabled = running, loading = testing)
                if (!running) {
                    Spacer(Modifier.height(6.dp))
                    Text("Inicia el servidor para probar.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                }
                bedrockProblem?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("Geyser reportó: $it", style = MaterialTheme.typography.bodySmall, color = Palette.Bad)
                }
                AnimatedVisibility(results.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        results.forEach { (label, r) -> PingRow(label, r) }
                    }
                }
            }

            ShareCard(lan, settings.bedrockPort, javaPort, onlineAddress)

            SectionTitle("En tu casa")
            Method(
                n = 1, icon = Icons.Rounded.Wifi, color = Palette.Ok, title = "Misma red Wi-Fi",
                subtitle = "Lo más rápido. Todos conectados al mismo módem.",
                status = if (ips.any { it.kind == "Wi-Fi" }) "Listo" else "Sin Wi-Fi",
                ok = ips.any { it.kind == "Wi-Fi" }, startOpen = true,
            ) {
                ips.filter { !NetTools.isVpn(it) }.forEach { a -> AddressRow(a.ip, a.kind) { copyText(ctx, a.ip) } }
                Spacer(Modifier.height(8.dp))
                Step(1, "En Minecraft Bedrock: Jugar → Servidores → Agregar servidor.")
                Step(2, "Dirección: la IP de arriba. Puerto: ${settings.bedrockPort}.")
                Step(3, "En Java: Multijugador → Agregar servidor → IP:$javaPort.")
                Step(4, "Si no entra: apaga \"Wi-Fi de invitados\" o \"aislamiento AP\" del módem; esos bloquean que los dispositivos se vean.")
            }
            Method(
                n = 2, icon = Icons.Rounded.WifiTethering, color = Palette.Info, title = "Zona Wi-Fi del teléfono",
                subtitle = "Si el módem bloquea, crea tu propia red con este teléfono.",
                status = if (ips.any { NetTools.isHotspot(it) }) "Activa" else "Apagada",
                ok = ips.any { NetTools.isHotspot(it) },
            ) {
                Step(1, "Activa la Zona Wi-Fi (punto de acceso) de este teléfono.")
                Step(2, "Tus amigos se conectan a esa red Wi-Fi.")
                Step(3, "Usan la IP de la \"Zona Wi-Fi\" que aparece aquí:")
                ips.filter { NetTools.isHotspot(it) }.forEach { a -> AddressRow(a.ip, a.kind) { copyText(ctx, a.ip) } }
                Spacer(Modifier.height(6.dp))
                SoftButton("Abrir ajustes de Zona Wi-Fi", Icons.Rounded.OpenInNew, {
                    openSafe(ctx, Intent("android.settings.TETHER_SETTINGS"), Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                })
            }

            Method(
                n = 3, icon = Icons.Rounded.PhoneAndroid, color = Palette.Bedrock, title = "En este mismo teléfono",
                subtitle = "Para jugar tú en el teléfono que tiene el servidor.",
                status = "Siempre", ok = true,
            ) {
                AddressRow("127.0.0.1", "Dirección para este teléfono") { copyText(ctx, "127.0.0.1") }
                Step(1, "Abre Minecraft en este teléfono → Servidores → Agregar servidor.")
                Step(2, "Dirección 127.0.0.1 (o \"localhost\"), puerto ${settings.bedrockPort} (Bedrock) o $javaPort (Java).")
                Step(3, "Deja el servidor encendido en segundo plano: CubeHost sigue corriendo aunque cambies de app.")
            }
            Method(
                n = 4, icon = Icons.Rounded.Cable, color = Palette.Java, title = "Cable USB o Ethernet",
                subtitle = "Una PC conectada por cable, sin Wi-Fi.",
                status = if (ips.any { it.kind.startsWith("Cable") }) "Conectado" else "Sin cable",
                ok = ips.any { it.kind.startsWith("Cable") },
            ) {
                ips.filter { it.kind.startsWith("Cable") }.forEach { a -> AddressRow(a.ip, a.kind) { copyText(ctx, a.ip) } }
                Step(1, "Conecta el teléfono a la PC con el cable USB.")
                Step(2, "En el teléfono activa \"Anclaje USB\" (Módem USB) en los ajustes de Zona Wi-Fi.")
                Step(3, "En la PC usa la IP \"Cable / USB\" que aparece aquí (Java o Bedrock de Windows).")
                Step(4, "Con un adaptador USB-Ethernet conectado al módem también funciona como un Wi-Fi más estable.")
                SoftButton("Abrir anclaje USB", Icons.Rounded.OpenInNew, {
                    openSafe(ctx, Intent("android.settings.TETHER_SETTINGS"), Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                })
            }
            Method(
                n = 5, icon = Icons.Rounded.Badge, color = MaterialTheme.colorScheme.secondary, title = "Nombre fijo en casa",
                subtitle = "Un nombre como lalocf.duckdns.org que no cambia aunque cambie la IP.",
                status = if (settings.duckDomain.isNotBlank() && settings.duckUseLan) "Activo" else "Sin configurar",
                ok = settings.duckDomain.isNotBlank() && settings.duckUseLan,
            ) {
                Text(
                    "Si tu módem le cambia la IP al teléfono, tus amigos tendrían que escribirla de nuevo. Con DuckDNS en modo \"IP de casa\" " +
                        "el nombre siempre apunta a la IP actual del teléfono.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Step(1, "Configúralo en \"Nombre personalizado\" (abajo) y deja activado \"Usar la IP de casa\".")
                Step(2, "Tus amigos agregan el servidor con el nombre en lugar de la IP.")
                if (settings.duckDomain.isNotBlank()) {
                    val name = settings.duckDomain.removeSuffix(".duckdns.org") + ".duckdns.org"
                    AddressRow(name, "Tu nombre") { copyText(ctx, name) }
                }
            }
            Method(
                n = 6, icon = Icons.Rounded.SportsEsports, color = Palette.Warn, title = "Consolas (Xbox, PlayStation, Switch)",
                subtitle = "Las consolas no tienen \"Agregar servidor\"; hay dos trucos.",
                status = "Guía", ok = false,
            ) {
                Step(1, "Pestaña Amigos (recomendado): usa el método 8 \"Aparecer en Amigos\". Funciona en casa y fuera, sin tocar la consola.")
                Step(2, "BedrockConnect: en la consola cambia el DNS principal al que indica la página de BedrockConnect; al entrar a un servidor destacado aparece un menú para escribir tu IP.")
                SoftButton("Abrir BedrockConnect", Icons.Rounded.OpenInNew, {
                    openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Pugmatt/BedrockConnect")))
                })
            }

            SectionTitle("Fuera de tu casa")
            Method(
                n = 7, icon = Icons.Rounded.Public, color = Palette.Ok, title = "Modo en línea de Geyser (Bedrock)",
                subtitle = "Sin abrir puertos. Geyser te da una dirección para compartir.",
                status = when {
                    onlineAddress != null -> "Conectado"
                    onlineRegistered -> "Registrado"
                    settings.bedrockOnline -> "Activado"
                    else -> "Apagado"
                },
                ok = onlineRegistered,
            ) {
                SettingSwitch(
                    "Activar modo en línea", "Usa el servicio de señalización de GeyserMC y su ayuda para conectar sin abrir puertos",
                    settings.bedrockOnline, { v ->
                        Settings.update { it.copy(bedrockOnline = v) }
                        UiBus.toast(if (ServerManager.isActive) "Reinicia el servidor para aplicar" else "Se aplicará al iniciar el servidor")
                    },
                )
                onlineAddress?.let { a -> val (h, p) = NetTools.split(a, settings.bedrockPort); AddressRow(h, "Dirección para tus amigos · Puerto $p") { copyText(ctx, h) } }
                if (settings.bedrockOnline && onlineAddress == null && running) {
                    Text(
                        if (onlineRegistered) "Registrado. Las direcciones las administra el servicio; revisa la consola." else "Esperando registro… revisa la consola (busca \"external signaling\").",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (stun.isNotEmpty()) {
                    val strict = ServerManager.strictNat
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Icon(if (strict) Icons.Rounded.Error else Icons.Rounded.CheckCircle, null, tint = if (strict) Palette.Warn else Palette.Ok, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (strict) "Tu internet tiene NAT estricta: Geyser vio varias IP públicas (" + stun.joinToString { "${it.ip}:${it.port}" } +
                                "). Con este tipo de red el modo en línea casi nunca conecta (\"NXS: A player could not connect\"). Usa una VPN (método 9) o la pestaña Amigos (método 8)."
                            else "Tu NAT se ve bien (${stun.first().ip}). El modo en línea debería funcionar.",
                            style = MaterialTheme.typography.bodySmall, color = if (strict) Palette.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (settings.bedrockOnline) {
                    Spacer(Modifier.height(8.dp))
                    OnlineAddressPanel()
                    Spacer(Modifier.height(8.dp))
                }
                Step(1, "Activa el interruptor y reinicia el servidor.")
                Step(2, "En la consola aparecerá \"Players can join at …\" y la dirección se mostrará aquí y en Inicio.")
                Step(3, "Pruébalo desde datos móviles u otra casa. Desde tu mismo Wi-Fi usa el método 1: muchos módems no dejan \"salir y volver a entrar\".")
                Step(4, "Solo sirve para Bedrock. Los de Java usan una VPN (método 9).")
            }
            Method(
                n = 8, icon = Icons.Rounded.Groups, color = Palette.Java, title = "Aparecer en la pestaña Amigos (experimental)",
                subtitle = "Bedrock y consolas entran desde Amigos, sin escribir IP.",
                status = if (com.lalocf.cubehost.tools.XboxBroadcast.installed) "Instalado" else "Sin instalar",
                ok = com.lalocf.cubehost.tools.XboxBroadcast.sessionOk.collectAsState().value,
            ) {
                Text(
                    "Usa la extensión MCXboxBroadcast de Geyser: una cuenta de Xbox (crea una aparte para el servidor) muestra tu servidor en Amigos. " +
                        "Tus amigos agregan esa cuenta como amigo y entran desde la pestaña Amigos o Mundos.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                XboxPanel()
                Spacer(Modifier.height(8.dp))
                Step(1, "Instala y enciende (o reinicia) el servidor.")
                Step(2, "Aparecerá un código aquí: ábrelo en microsoft.com/link e inicia sesión con la cuenta de Xbox del servidor.")
                Step(3, "Tus amigos agregan esa cuenta de Xbox como amiga. En unos minutos el servidor aparece en Amigos.")
                Step(4, "Es experimental: usa la misma conexión que el modo en línea, así que con NAT estricta puede fallar.")
            }
            Method(
                n = 9, icon = Icons.Rounded.Shield, color = MaterialTheme.colorScheme.secondary, title = "VPN gratis (Java y Bedrock)",
                subtitle = "Todos entran a una red privada como si estuvieran en tu casa.",
                status = if (ips.any { NetTools.isVpn(it) }) "VPN activa" else "Sin VPN",
                ok = ips.any { NetTools.isVpn(it) },
            ) {
                ips.filter { NetTools.isVpn(it) }.forEach { a -> AddressRow(a.ip, "IP de la VPN · ${a.name}") { copyText(ctx, a.ip) } }
                VPNS.forEach { v ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.titleSmall)
                            Text(v.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SoftButton("Play Store", null, {
                            openSafe(
                                ctx,
                                Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(v.search)}&c=apps")),
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=${Uri.encode(v.search)}&c=apps")),
                            )
                        })
                    }
                }
                Step(1, "Instala la misma VPN en este teléfono y en el de cada amigo (o en su PC).")
                Step(2, "Entren todos a la misma red o cuenta de la VPN.")
                Step(3, "Usen la IP de la VPN de este teléfono (aparece arriba al activarla). Puerto Bedrock ${settings.bedrockPort}, Java $javaPort.")
                Step(4, "Android solo permite una VPN a la vez en cada teléfono. Las consolas no pueden usar VPN.")
            }
            Method(
                n = 10, icon = Icons.Rounded.VpnLock, color = Color(0xFF8B5CF6), title = "Proton VPN con puerto abierto (experimental)",
                subtitle = "Para Proton Plus. Tus amigos no necesitan instalar nada.",
                status = when {
                    pf?.port != null && pf?.error == null -> "Puerto ${pf?.port}"
                    settings.protonPf -> "Activado"
                    else -> "Apagado"
                },
                ok = pf?.port != null && pf?.error == null,
            ) {
                Text(
                    "La app de Proton para Android no abre puertos, pero la app WireGuard con una configuración de Proton sí. " +
                        "Proton da un puerto al azar y CubeHost lo pide cada minuto y se lo pone a Bedrock.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Step(1, "En account.protonvpn.com → Descargas → WireGuard: elige un servidor P2P y activa \"NAT-PMP (Port Forwarding)\". Necesitas un plan de pago.")
                Step(2, "Instala la app WireGuard, importa ese archivo y conéctate (no uses la app de Proton al mismo tiempo).")
                Step(3, "Activa el interruptor de abajo y enciende o reinicia el servidor.")
                Step(4, "Tus amigos de Bedrock usan la IP y el puerto que aparecen aquí. Java no cabe en el mismo puerto: para Java usa el método 9.")
                SettingSwitch(
                    "Usar puerto de Proton", "Cambia el puerto de Bedrock al que asigne Proton",
                    settings.protonPf, { v ->
                        Settings.update { it.copy(protonPf = v) }
                        if (!v) com.lalocf.cubehost.tools.ProtonPf.stop()
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SoftButton("Probar ahora", Icons.Rounded.NetworkCheck, {
                        scope.launch {
                            try {
                                val (ip, port) = com.lalocf.cubehost.tools.ProtonPf.map()
                                com.lalocf.cubehost.tools.ProtonPf.state.value = com.lalocf.cubehost.tools.PfState(ip, port, null, System.currentTimeMillis())
                            } catch (e: Exception) {
                                com.lalocf.cubehost.tools.ProtonPf.state.value = com.lalocf.cubehost.tools.PfState(null, null, e.message ?: "Sin respuesta (¿WireGuard conectado?)", System.currentTimeMillis())
                            }
                        }
                    })
                    SoftButton("WireGuard", Icons.Rounded.OpenInNew, {
                        openSafe(
                            ctx,
                            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.wireguard.android")),
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.wireguard.android")),
                        )
                    })
                }
                pf?.let { st ->
                    if (st.port != null && st.publicIp != null) AddressRow("${st.publicIp}:${st.port}", "Dirección y puerto para Bedrock") { copyText(ctx, "${st.publicIp}") }
                    st.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.Bad) }
                }
            }
            Method(
                n = 11, icon = Icons.Rounded.Router, color = Palette.Warn, title = "Abrir puertos del módem",
                subtitle = "Para jugar sin apps extra. CubeHost se lo puede pedir solo a tu módem.",
                status = when { door.busy -> "Abriendo…"; door.door?.hidden == true -> "Tu compañía no deja"; door.door != null -> "Abierto"; settings.openPorts -> "Activado"; else -> "Apagado" },
                ok = door.door?.hidden == false,
            ) {
                SettingSwitch(
                    "Abrir el puerto automáticamente", "Se lo pide a tu módem por UPnP y lo cierra al apagar el servidor",
                    settings.openPorts, { v ->
                        Settings.update { it.copy(openPorts = v) }
                        if (v) scope.launch { com.lalocf.cubehost.tools.Upnp.open(); if (ServerManager.isActive) UiBus.toast("Reinicia el servidor para aplicar") } else com.lalocf.cubehost.tools.Upnp.close()
                    },
                )
                door.door?.let { d ->
                    if (d.hidden) Text("El módem abrió el puerto, pero tu compañía de internet te tiene detrás de otra red (${d.ip}). Por aquí no podrán entrar: usa el método 8 o 9.", style = MaterialTheme.typography.bodySmall, color = Palette.Warn)
                    else AddressRow(d.ip, "Para tus amigos · Bedrock ${d.bedrock} · Java ${d.java}") { copyText(ctx, d.ip) }
                }
                door.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.Bad) }
                Spacer(Modifier.height(8.dp))
                Text("Si no se puede solo, a mano:", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tu IP pública", style = MaterialTheme.typography.titleSmall)
                        Text(publicIp ?: "Toca Ver para consultarla", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SoftButton("Ver", null, { scope.launch { publicIp = NetTools.publicIp() ?: "No disponible" } })
                    publicIp?.let { ip -> IconButton(onClick = { copyText(ctx, ip) }) { Icon(Icons.Rounded.ContentCopy, "Copiar") } }
                }
                Step(1, "Entra al módem (normalmente 192.168.1.254 o 192.168.0.1) y busca \"Reenvío de puertos\" o \"Port forwarding\".")
                Step(2, "Bedrock: TCP y UDP ${settings.bedrockPort} hacia $lan. (Antes bastaba UDP; ahora Bedrock también usa TCP.)")
                Step(3, "Java: TCP $javaPort hacia $lan.")
                Step(4, "Tus amigos usan tu IP pública (o tu nombre personalizado, abajo).")
                Step(5, "Si tu compañía usa CG-NAT esto no funciona; usa el método 8, 9 o 10. Los datos móviles casi siempre usan CG-NAT.")
            }

            Method(
                n = 12, icon = Icons.Rounded.Hub, color = Color(0xFF22C55E), title = "Túnel playit.gg (Java)",
                subtitle = "Una dirección pública para Java sin abrir puertos.",
                status = "Guía", ok = false,
            ) {
                Text(
                    "playit.gg crea un túnel: tus amigos de Java entran con una dirección como algo.joinmc.link. " +
                        "Su programa se instala en Termux en este mismo teléfono.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Step(1, "Instala Termux (F-Droid) y crea una cuenta gratis en playit.gg.")
                Step(2, "En Termux sigue la guía de Linux de playit.gg para instalar el agente y vincúlalo con el enlace que te da.")
                Step(3, "En playit.gg crea un túnel \"Minecraft Java\" hacia 127.0.0.1:$javaPort.")
                Step(4, "Comparte la dirección del túnel. Para Bedrock usa los métodos 7, 8 o 9.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("playit.gg", Icons.Rounded.OpenInNew, { openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://playit.gg/download"))) })
                    SoftButton("Termux", Icons.Rounded.OpenInNew, { openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))) }, tint = Palette.TextDim)
                }
            }

            SectionTitle("Nombre personalizado")
            DuckDnsCard(lan)

            SectionTitle("Consejos")
            GlassCard(Modifier.fillMaxWidth()) {
                Tip("Si juegas en este mismo teléfono, usa la IP 127.0.0.1.")
                Tip("Si Bedrock dice que la versión es incompatible, actualiza Geyser en Plugins → Actualizaciones.")
                Tip("En la consola debe aparecer \"Built-in signaling started\". Si dice \"NetherNet will not start\", ve a Herramientas → Diagnóstico.")
                Tip("Para Java fuera de casa también puedes usar playit.gg desde una PC; para Bedrock usa los métodos 7, 8 o 9.")
            }
        }
    }
}

@Composable
private fun DuckDnsCard(lan: String) {
    val ctx = LocalContext.current
    val s by Settings.state.collectAsState()
    var domain by remember { mutableStateOf(s.duckDomain) }
    var token by remember { mutableStateOf(s.duckToken) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val full = domain.trim().removeSuffix(".duckdns.org").ifBlank { "tunombre" } + ".duckdns.org"
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Dns, MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Usa un nombre en vez de números", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ejemplo: lalocf.duckdns.org en lugar de $lan. Gratis con DuckDNS; la app mantiene la IP al día sola.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Step(1, "Entra a duckdns.org, inicia sesión (con Google o GitHub) y crea un nombre.")
        Step(2, "Copia tu \"token\" de esa página y pégalo aquí.")
        SoftButton("Abrir duckdns.org", Icons.Rounded.OpenInNew, { openSafe(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.duckdns.org"))) })
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            domain, { domain = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '-' || c == '.' } },
            Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nombre") },
            shape = RoundedCornerShape(14.dp), suffix = { Text(".duckdns.org") },
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            token, { token = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Token") },
            visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp),
        )
        SettingSwitch(
            "Apuntar a la IP del Wi-Fi",
            if (s.duckUseLan) "Para amigos en la misma red (recomendado)" else "Apunta a tu IP pública: necesitas abrir puertos (método 6)",
            s.duckUseLan, { v -> Settings.update { it.copy(duckUseLan = v) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GradientButton("Guardar y actualizar", null, {
                Settings.update { it.copy(duckDomain = domain.trim().removeSuffix(".duckdns.org"), duckToken = token.trim()) }
                busy = true
                AppScope.launch {
                    result = NetTools.updateDuckDns(domain, token, Settings.current.duckUseLan)
                    busy = false
                }
            }, enabled = domain.isNotBlank() && token.isNotBlank(), loading = busy)
            if (s.duckDomain.isNotBlank()) {
                SoftButton("Quitar", null, {
                    Settings.update { it.copy(duckDomain = "", duckToken = "") }
                    domain = ""; token = ""; result = null
                }, tint = Palette.Bad)
            }
        }
        result?.let { (ok, msg) ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null, tint = if (ok) Palette.Ok else Palette.Bad, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (s.duckDomain.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            AddressRow(full, "Tus amigos ponen este nombre como dirección") { copyText(ctx, full) }
        }
        Text(
            "Minecraft Bedrock y Java aceptan nombres como dirección. Se actualiza cada 10 minutos mientras el servidor está encendido.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun openSafe(ctx: android.content.Context, vararg intents: Intent) {
    for (i in intents) {
        try {
            ctx.startActivity(i); return
        } catch (_: Exception) {
        }
    }
    UiBus.toast("No se pudo abrir")
}

@Composable
private fun Method(
    n: Int,
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String,
    status: String,
    ok: Boolean,
    startOpen: Boolean = false,
    content: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(startOpen) }
    val rot by animateFloatAsState(if (open) 180f else 0f, label = "m")
    GlassCard(Modifier.fillMaxWidth().enterAnim(n), onClick = { open = !open }, highlight = if (ok) Palette.Ok else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconBadge(icon, color)
                Box(
                    Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(color),
                    contentAlignment = Alignment.Center,
                ) { Text("$n", style = MaterialTheme.typography.labelSmall, color = Palette.OnAccent) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Pill(status, color = if (ok) Palette.Ok else Palette.TextDim)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(rot))
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 12.dp)) { content() }
        }
    }
}

@Composable
fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AddressRow(address: String, label: String, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, "Copiar") }
    }
}

@Composable
fun PingRow(label: String, r: PingResult) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(if (r.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null, tint = if (r.ok) Palette.Ok else Palette.Bad, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                if (r.ok) listOf(if (r.latencyMs > 0) "${r.latencyMs} ms" else "", r.motd, r.version, if (r.max > 0) "${r.online}/${r.max} jugadores" else "")
                    .filter { it.isNotBlank() }.joinToString(" · ")
                else (r.error ?: "Sin respuesta"),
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
