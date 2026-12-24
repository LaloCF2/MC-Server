package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer

data class LocalAddress(val name: String, val ip: String, val kind: String)

data class PingResult(
    val ok: Boolean,
    val latencyMs: Long = 0,
    val motd: String = "",
    val version: String = "",
    val online: Int = 0,
    val max: Int = 0,
    val error: String? = null,
)

object NetTools {
    fun localAddresses(): List<LocalAddress> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { ni ->
                ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { a ->
                    val n = ni.name.lowercase()
                    val kind = when {
                        n.startsWith("wlan0") -> "Wi-Fi"
                        n.startsWith("swlan") || n.startsWith("ap") || n.startsWith("wlan1") || n.startsWith("softap") -> "Zona Wi-Fi (hotspot)"
                        n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") -> "Datos móviles"
                        n.startsWith("tun") || n.startsWith("tailscale") || n.startsWith("zt") -> "VPN (Tailscale/ZeroTier)"
                        n.startsWith("eth") || n.startsWith("rndis") || n.startsWith("usb") || n.startsWith("ncm") -> "Cable / USB"
                        else -> ni.displayName
                    }
                    LocalAddress(ni.name, a.hostAddress ?: "", kind)
                }
            }
            .sortedBy { if (it.kind == "Wi-Fi") 0 else if (it.kind.startsWith("Zona")) 1 else 2 }
    } catch (e: Exception) {
        emptyList()
    }

    fun isVpn(a: LocalAddress) = a.kind.startsWith("VPN")
    fun isHotspot(a: LocalAddress) = a.kind.startsWith("Zona")

    /**
     * Actualiza un nombre gratuito de DuckDNS (ej. lalocf.duckdns.org) para que apunte a este teléfono.
     * [useLan] = true usa la IP del Wi-Fi (amigos en la misma red); false usa la IP pública (fuera de casa).
     */
    suspend fun updateDuckDns(domain: String, token: String, useLan: Boolean): Pair<Boolean, String> {
        val sub = domain.trim().lowercase().removeSuffix(".duckdns.org").removePrefix("http://").removePrefix("https://")
        if (sub.isBlank() || token.isBlank()) return false to "Falta el nombre o el token"
        val lan = bestLanIp()
        if (useLan && lan == null) return false to "No hay Wi-Fi para tomar la IP"
        val ip = if (useLan) lan ?: "" else ""
        return try {
            val r = Http.text("https://www.duckdns.org/update?domains=$sub&token=${token.trim()}&ip=$ip&verbose=true").trim()
            if (r.startsWith("OK")) {
                val shown = r.lines().getOrNull(1)?.takeIf { it.isNotBlank() } ?: ip.ifBlank { "IP pública" }
                true to "$sub.duckdns.org → $shown"
            } else false to "DuckDNS rechazó la actualización (revisa el nombre y el token)"
        } catch (e: Exception) {
            false to "No se pudo contactar DuckDNS: ${e.message}"
        }
    }

    /** Resuelve un nombre (para comprobar que el nombre personalizado apunta al teléfono). */
    suspend fun resolve(host: String): String? = withContext(Dispatchers.IO) {
        try {
            InetAddress.getByName(host).hostAddress
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Bedrock 26.60+ entra por NetherNet: primero habla con la "señalización" de Geyser por TCP en el
     * puerto Bedrock. Si esa conexión abre, el servidor está escuchando.
     */
    suspend fun checkSignaling(host: String, port: Int, timeout: Int = 3000): PingResult = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                val t0 = System.currentTimeMillis()
                s.connect(InetSocketAddress(host, port), timeout)
                PingResult(true, System.currentTimeMillis() - t0, "Señalización NetherNet activa")
            }
        } catch (e: Exception) {
            PingResult(false, error = "La señalización no responde por TCP ${port} (${e.message ?: e.javaClass.simpleName})")
        }
    }

    fun bestLanIp(): String? = localAddresses().firstOrNull { it.kind == "Wi-Fi" || it.kind.startsWith("Zona") }?.ip
        ?: localAddresses().firstOrNull()?.ip

    /** "https://algo.com" → algo.com y puerto 443: Minecraft pide los dos por separado. */
    fun split(address: String, normal: Int): Pair<String, Int> {
        val t = address.trim().trimEnd('.', ',', '/')
        if ("://" in t) try { java.net.URI(t).let { u -> if (u.host != null) return u.host to (if (u.port > 0) u.port else if (u.scheme == "http") 80 else 443) } } catch (_: Exception) { }
        val p = t.split(':')
        return if (p.size == 2) p[0] to (p[1].toIntOrNull() ?: normal) else t to normal
    }

    suspend fun publicIp(): String? = try {
        Http.text("https://api.ipify.org").trim()
    } catch (e: Exception) {
        null
    }

    // ---------- Java: Server List Ping ----------
    private fun DataOutputStream.varInt(v: Int) {
        var x = v
        while (true) {
            if ((x and 0x7F.inv()) == 0) {
                writeByte(x); return
            }
            writeByte((x and 0x7F) or 0x80)
            x = x ushr 7
        }
    }

    private fun InputStream.varInt(): Int {
        var result = 0
        var shift = 0
        while (true) {
            val b = read()
            if (b < 0) throw java.io.EOFException()
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
            if (shift > 35) throw java.io.IOException("VarInt demasiado grande")
        }
    }

    suspend fun pingJava(host: String, port: Int, timeout: Int = 4000): PingResult = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                val t0 = System.currentTimeMillis()
                s.connect(InetSocketAddress(host, port), timeout)
                s.soTimeout = timeout
                val out = DataOutputStream(s.getOutputStream())
                val hs = ByteArrayOutputStream()
                DataOutputStream(hs).apply {
                    varInt(0x00); varInt(-1)
                    val h = host.toByteArray(); varInt(h.size); write(h)
                    writeShort(port); varInt(1)
                }
                out.varInt(hs.size()); out.write(hs.toByteArray())
                out.varInt(1); out.varInt(0x00)
                out.flush()
                val ins = DataInputStream(s.getInputStream())
                ins.varInt()
                ins.varInt()
                val len = ins.varInt()
                val buf = ByteArray(len); ins.readFully(buf)
                val ms = System.currentTimeMillis() - t0
                val o = JSONObject(String(buf, Charsets.UTF_8))
                val desc = o.opt("description")
                val motd = when (desc) {
                    is JSONObject -> flatten(desc)
                    null -> ""
                    else -> desc.toString()
                }
                val players = o.optJSONObject("players")
                PingResult(
                    true, ms, motd.replace(Regex("§."), ""), o.optJSONObject("version")?.optString("name") ?: "",
                    players?.optInt("online") ?: 0, players?.optInt("max") ?: 0,
                )
            }
        } catch (e: Exception) {
            PingResult(false, error = e.message ?: e.javaClass.simpleName)
        }
    }

    private fun flatten(o: JSONObject): String {
        val sb = StringBuilder(o.optString("text"))
        o.optJSONArray("extra")?.let { arr ->
            for (i in 0 until arr.length()) {
                val x = arr.get(i)
                sb.append(if (x is JSONObject) flatten(x) else x.toString())
            }
        }
        return sb.toString()
    }

    // ---------- Bedrock: RakNet unconnected ping ----------
    private val MAGIC = byteArrayOf(
        0x00, 0xff.toByte(), 0xff.toByte(), 0x00, 0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(), 0xfe.toByte(),
        0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(), 0xfd.toByte(), 0x12, 0x34, 0x56, 0x78,
    )

    suspend fun pingBedrock(host: String, port: Int, timeout: Int = 3000): PingResult = withContext(Dispatchers.IO) {
        try {
            DatagramSocket().use { sock ->
                sock.soTimeout = timeout
                val req = ByteBuffer.allocate(1 + 8 + 16 + 8)
                req.put(0x01.toByte()).putLong(System.currentTimeMillis()).put(MAGIC).putLong(0x1234_5678L)
                val addr = InetAddress.getByName(host)
                val t0 = System.currentTimeMillis()
                var last: Exception? = null
                repeat(3) {
                    try {
                        sock.send(DatagramPacket(req.array(), req.capacity(), addr, port))
                        val buf = ByteArray(2048)
                        val p = DatagramPacket(buf, buf.size)
                        sock.receive(p)
                        val ms = System.currentTimeMillis() - t0
                        val bb = ByteBuffer.wrap(buf, 0, p.length)
                        if (bb.get() != 0x1C.toByte()) throw java.io.IOException("Respuesta inesperada")
                        bb.long; bb.long; bb.position(bb.position() + 16)
                        val len = bb.short.toInt() and 0xffff
                        val str = String(buf, bb.position(), len, Charsets.UTF_8)
                        val f = str.split(';')
                        return@withContext PingResult(
                            true, ms, f.getOrElse(1) { "" }.replace(Regex("§."), ""), f.getOrElse(3) { "" },
                            f.getOrElse(4) { "0" }.toIntOrNull() ?: 0, f.getOrElse(5) { "0" }.toIntOrNull() ?: 0,
                        )
                    } catch (e: Exception) {
                        last = e
                    }
                }
                PingResult(false, error = "Sin respuesta por UDP (${last?.message ?: "tiempo agotado"})")
            }
        } catch (e: Exception) {
            PingResult(false, error = e.message)
        }
    }
}
