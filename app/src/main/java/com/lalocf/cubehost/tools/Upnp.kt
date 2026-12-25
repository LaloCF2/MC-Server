package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.PropertiesFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/** El puerto que el módem abrió. [hidden]: la compañía tiene al módem detrás de otra red y por ahí nadie puede entrar. */
data class Door(val ip: String, val lan: String, val bedrock: Int, val java: Int, val hidden: Boolean)
data class DoorState(val busy: Boolean = false, val door: Door? = null, val error: String? = null)

/**
 * Le pide al módem que deje pasar a los jugadores (UPnP), sin entrar a su configuración.
 * Va con sockets directos porque los módems hablan HTTP sin cifrar.
 */
object Upnp {
    val state = MutableStateFlow(DoorState())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private class Service(val url: URL, val type: String)
    private class Refused(val code: String, msg: String) : IOException(msg)

    /** Abre los puertos y deja el resultado en [state]. Si [quiet], un fallo no borra lo que ya estaba abierto. */
    suspend fun open(quiet: Boolean = false): Door? = withContext(Dispatchers.IO) {
        if (!quiet) state.value = DoorState(busy = true)
        try {
            val lan = NetTools.localAddresses().firstOrNull { it.kind == "Wi-Fi" || it.name.startsWith("eth") }?.ip ?: throw IOException("Conecta el teléfono al Wi-Fi de tu casa")
            val bedrock = Settings.current.bedrockPort
            val java = PropertiesFile()["server-port"]?.toIntOrNull() ?: 25565
            val s = find(lan)
            val told = try { tag(call(s, "GetExternalIPAddress", emptyList()), "NewExternalIPAddress").orEmpty() } catch (_: IOException) { "" }
            for ((p, proto) in listOf(bedrock to "TCP", bedrock to "UDP", java to "TCP")) map(s, p, proto, lan)
            val ip = told.ifEmpty { NetTools.publicIp().orEmpty() }
            Door(ip, lan, bedrock, java, told.isNotEmpty() && isHidden(told)).also { state.value = DoorState(door = it) }
        } catch (e: Exception) {
            if (!quiet || state.value.door == null) state.value = DoorState(error = e.message ?: "No se pudo abrir el puerto")
            null
        }
    }

    /** Lo renueva cada 25 minutos mientras el servidor siga encendido y lo cierra al apagarse. */
    fun keep(running: () -> Boolean) {
        job?.cancel()
        job = scope.launch {
            var n = 0
            while (isActive && running() && Settings.current.openPorts) { delay(5000); if (++n % 300 == 0) open(quiet = true) }
            if (isActive) close()
        }
    }

    fun close() {
        val d = state.value.door
        state.value = DoorState()
        if (d != null) scope.launch {
            try {
                val s = find(d.lan)
                for ((p, proto) in listOf(d.bedrock to "TCP", d.bedrock to "UDP", d.java to "TCP")) try { call(s, "DeletePortMapping", target(p, proto)) } catch (_: IOException) { }
            } catch (_: Exception) {
            }
        }
    }

    /** Direcciones que no son de internet: hay otro módem delante o la compañía comparte la salida (CG-NAT). */
    fun isHidden(ip: String): Boolean {
        val p = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return true
        val (a, b, c) = p
        // Las mismas que Geyser rechaza: con una de estas Bedrock no podría entrar ni en casa
        return a == 0 || a == 10 || a == 127 || a >= 224 || (a == 172 && b in 16..31) || (a == 192 && (b == 168 || (b == 0 && (c == 0 || c == 2)) || (b == 88 && c == 99))) ||
            (a == 100 && b in 64..127) || (a == 169 && b == 254) || (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) || (a == 203 && b == 0 && c == 113)
    }

    private fun tag(x: String, t: String) = Regex("<$t[^>]*>\\s*([^<\\s]+)").find(x)?.groupValues?.get(1)
    private fun target(p: Int, proto: String) = listOf("NewRemoteHost" to "", "NewExternalPort" to "$p", "NewProtocol" to proto)
    private fun map(s: Service, p: Int, proto: String, lan: String) {
        fun ask(lease: Int) = call(s, "AddPortMapping", target(p, proto) + listOf("NewInternalPort" to "$p", "NewInternalClient" to lan, "NewEnabled" to "1", "NewPortMappingDescription" to "CubeHost", "NewLeaseDuration" to "$lease"))
        // Una hora y se renueva: si el teléfono se apaga, el módem cierra solo. Hay módems que solo aceptan "para siempre"
        try { ask(3600) } catch (e: Refused) {
            if (e.code == "718") { try { call(s, "DeletePortMapping", target(p, proto)) } catch (_: IOException) { }; ask(3600) } else ask(0)
        }
    }

    private fun find(lan: String): Service {
        var problem = "El módem no contestó. Puede tener apagado UPnP en su configuración."
        DatagramSocket(InetSocketAddress(InetAddress.getByName(lan), 0)).use { u ->
            u.soTimeout = 300
            val base = lan.substringBeforeLast('.')
            for (h in listOf("239.255.255.250", "$base.1", "$base.254", "$base.2")) for (st in listOf("urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2", "upnp:rootdevice")) {
                val m = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                try { u.send(DatagramPacket(m, m.size, InetAddress.getByName(h), 1900)) } catch (_: IOException) { }
            }
            val seen = HashSet<String>(); val end = System.currentTimeMillis() + 4000; val b = ByteArray(4096)
            while (System.currentTimeMillis() < end) {
                val pk = DatagramPacket(b, b.size)
                try { u.receive(pk) } catch (_: IOException) { continue }
                val l = Regex("(?i)location:\\s*(\\S+)").find(String(b, 0, pk.length))?.groupValues?.get(1) ?: continue
                if (!seen.add(l)) continue
                try { service(URL(l))?.let { return it } } catch (e: Exception) { problem = "El módem contestó, pero no se dejó leer: ${e.message}" }
            }
        }
        throw IOException(problem)
    }

    private fun service(u: URL): Service? {
        val x = http(u, "GET", emptyMap(), "").second
        for (type in listOf("WANIPConnection:2", "WANIPConnection:1", "WANPPPConnection:1").map { "urn:schemas-upnp-org:service:$it" }) {
            val i = x.indexOf("$type</serviceType>")
            if (i < 0) continue
            val c = tag(x.substring(i).substringBefore("</service>"), "controlURL") ?: continue
            return Service(URL(tag(x, "URLBase")?.let { URL(it) } ?: u, c), type)
        }
        return null
    }

    private fun call(s: Service, action: String, args: List<Pair<String, String>>): String {
        val body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:$action xmlns:u=\"${s.type}\">" +
            args.joinToString("") { "<${it.first}>${it.second}</${it.first}>" } + "</u:$action></s:Body></s:Envelope>"
        val (code, x) = http(s.url, "POST", mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPAction" to "\"${s.type}#$action\""), body)
        if (code != 200) { val e = tag(x, "errorCode") ?: "$code"; throw Refused(e, "El módem no quiso abrir el puerto (error $e)") }
        return x
    }

    private fun http(u: URL, method: String, head: Map<String, String>, body: String): Pair<Int, String> = Socket().use { k ->
        k.soTimeout = 4000
        val port = if (u.port > 0) u.port else 80
        k.connect(InetSocketAddress(u.host, port), 4000)
        val data = body.toByteArray()
        val h = StringBuilder("$method ${u.file.ifEmpty { "/" }} HTTP/1.1\r\nHost: ${u.host}:$port\r\nConnection: close\r\nUser-Agent: CubeHost UPnP/1.1\r\n")
        head.forEach { (a, b) -> h.append("$a: $b\r\n") }
        if (method == "POST") h.append("Content-Length: ${data.size}\r\n")
        k.getOutputStream().apply { write(h.append("\r\n").toString().toByteArray() + data); flush() }
        val out = ByteArrayOutputStream(); val b = ByteArray(8192); val ins = k.getInputStream()
        while (out.size() < 600_000) {
            val n = try { ins.read(b) } catch (_: IOException) { -1 }
            if (n < 0) break
            out.write(b, 0, n)
            // Hay módems que no cuelgan: se corta al llegar lo que anunciaron
            val s = out.toString("ISO-8859-1"); val i = s.indexOf("\r\n\r\n")
            val want = if (i > 0) Regex("(?i)content-length:\\s*(\\d+)").find(s.substring(0, i))?.groupValues?.get(1)?.toIntOrNull() else null
            if (want != null && s.length - i - 4 >= want) break
        }
        val s = out.toString("ISO-8859-1"); val i = s.indexOf("\r\n\r\n")
        val code = Regex("^HTTP/\\d\\.\\d (\\d+)").find(s)?.groupValues?.get(1)?.toIntOrNull()
        if (i < 0 || code == null) throw IOException("respuesta rara")
        var x = s.substring(i + 4)
        if (s.substring(0, i).contains("transfer-encoding: chunked", true)) {
            val r = StringBuilder(); var p = 0
            while (true) {
                val e = x.indexOf("\r\n", p); if (e < 0) break
                val n = x.substring(p, e).substringBefore(';').trim().toIntOrNull(16) ?: break
                if (n == 0) break
                r.append(x, e + 2, minOf(x.length, e + 2 + n)); p = e + 4 + n
                if (p >= x.length) break
            }
            x = r.toString()
        }
        code to x
    }
}
