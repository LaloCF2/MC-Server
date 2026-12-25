package com.lalocf.cubehost.remote

import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/*
 * Control a distancia. Los dos aparatos se conectan hacia afuera a un relevo público (MQTT), por eso funciona desde
 * cualquier red y sin abrir puertos. Todo viaja cifrado de punta a punta: la clave solo está en el QR o el enlace.
 * El mismo idioma lo hablan ios/CubeHost/Relay.swift y .github/test/control.py: si cambia uno, cambian los tres.
 */

internal val rng = SecureRandom()
internal fun randomBytes(n: Int) = ByteArray(n).also { rng.nextBytes(it) }
internal fun ByteArray.b64(): String = Base64.encodeToString(this, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
internal fun String.unb64(): ByteArray = Base64.decode(this, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

/** Cifra y descifra (AES-256-GCM). Cada dirección usa su propia clave. */
class Seal(secret: ByteArray) {
    private val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
    private fun derive(t: String) = mac.doFinal(t.toByteArray())
    val topic = "cubehost/1/" + derive("tema").copyOf(16).joinToString("") { "%02x".format(it) }
    private val toHost = SecretKeySpec(derive("a-anfitrion"), "AES")
    private val toClient = SecretKeySpec(derive("a-control"), "AES")

    fun close(host: Boolean, o: JSONObject): ByteArray {
        val iv = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, if (host) toHost else toClient, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(o.toString().toByteArray())
    }

    /** null si no viene de un aparato emparejado o si alguien lo cambió en el camino. */
    fun open(host: Boolean, d: ByteArray): JSONObject? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, if (host) toHost else toClient, GCMParameterSpec(128, d, 0, 12)) }
        JSONObject(String(c.doFinal(d, 12, d.size - 12)))
    } catch (_: Exception) {
        null
    }
}

/** Lo que va en el QR o en el enlace. */
data class RemoteLink(val secret: ByteArray, val name: String, val full: Boolean, val broker: String) {
    override fun toString() = "cubehost://control?v=1&k=${secret.b64()}&n=${Uri.encode(name)}&r=${if (full) "full" else "view"}" +
        if (broker.isBlank()) "" else "&b=${Uri.encode(broker)}"

    companion object {
        fun parse(text: String): RemoteLink? = try {
            val u = Uri.parse(Regex("""cubehost://control\?\S+""").find(text)!!.value)
            val k = u.getQueryParameter("k")!!.unb64()
            if (k.size != 32) null else RemoteLink(k, u.getQueryParameter("n").orEmpty().take(60).ifBlank { "Servidor" }, u.getQueryParameter("r") != "view", u.getQueryParameter("b").orEmpty())
        } catch (_: Exception) {
            null
        }
    }
}

/** Conexión con un relevo. Se vuelve a conectar sola. */
class Mqtt(val url: String, private val topics: () -> List<String>, private val onMessage: (Mqtt, String, ByteArray) -> Unit) {
    val online = MutableStateFlow(false)
    private var job: Job? = null
    @Volatile private var socket: Socket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var wake = false

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            var wait = 2
            while (isActive) {
                val t0 = System.currentTimeMillis()
                try {
                    session()
                } catch (_: Exception) {
                }
                close()
                wait = if (System.currentTimeMillis() - t0 > 60_000) 2 else (wait * 2).coerceAtMost(60)
                for (i in 0 until wait * 2) { if (wake) break; delay(500) }
                wake = false
            }
        }
    }

    /** Volvió el internet o se abrió la app: no esperar a que toque reintentar. */
    fun hurry() { if (!online.value) wake = true }
    /** Cierra la conexión y la abre otra vez (cambió la lista de aparatos). */
    fun renew() { wake = true; kotlin.concurrent.thread { close() } }
    fun stop() { job?.cancel(); kotlin.concurrent.thread { close() } }
    private fun close() { online.value = false; out = null; try { socket?.close() } catch (_: Exception) {}; socket = null }

    private fun session() {
        val u = Uri.parse(if ("://" in url) url else "mqtts://$url")
        val tls = u.scheme != "mqtt"
        val host = u.host ?: throw IOException("sin dirección")
        val port = if (u.port > 0) u.port else if (tls) 8883 else 1883
        val plain = Socket().apply { connect(InetSocketAddress(host, port), 12_000); soTimeout = 15_000; tcpNoDelay = true }
        socket = plain
        val s = if (!tls) plain else ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, host, port, true) as SSLSocket).apply {
            sslParameters = sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            startHandshake()
        }
        socket = s
        val input = DataInputStream(s.getInputStream().buffered())
        out = s.getOutputStream()
        val user = u.userInfo?.split(":", limit = 2)
        var flags = 2; var body = text("cube" + randomBytes(9).b64())
        user?.getOrNull(0)?.let { flags = flags or 0x80; body += text(it) }
        user?.getOrNull(1)?.let { flags = flags or 0x40; body += text(it) }
        packet(0x10, text("MQTT") + byteArrayOf(4, flags.toByte(), 0, 60) + body)
        read(input).let { (t, d) -> if (t != 0x20 || d.size < 2 || d[1].toInt() != 0) throw IOException("el relevo no aceptó") }
        val list = topics()
        if (list.isNotEmpty()) {
            packet(0x82, list.fold(byteArrayOf(0, 1)) { a, t -> a + text(t) + byteArrayOf(0) })
            if (read(input).first != 0x90) throw IOException("el relevo no aceptó el tema")
        }
        online.value = true
        s.soTimeout = 40_000
        var quiet = 0
        while (true) {
            val first = try { input.read() } catch (_: SocketTimeoutException) {
                if (++quiet > 1) throw IOException("sin respuesta")
                packet(0xC0, ByteArray(0)); continue
            }
            if (first < 0) throw IOException("se cortó")
            quiet = 0
            val (t, d) = read(input, first)
            if (t shr 4 != 3 || d.size < 2) continue
            val n = ((d[0].toInt() and 255) shl 8) or (d[1].toInt() and 255)
            val skip = 2 + n + if (t and 6 != 0) 2 else 0
            if (skip <= d.size) onMessage(this, String(d, 2, n), d.copyOfRange(skip, d.size))
        }
    }

    private fun text(s: String): ByteArray { val b = s.toByteArray(); return byteArrayOf((b.size shr 8).toByte(), b.size.toByte()) + b }

    private fun read(i: DataInputStream, first: Int = -1): Pair<Int, ByteArray> {
        val t = if (first >= 0) first else i.readUnsignedByte()
        var n = 0; var k = 0
        while (true) { val b = i.readUnsignedByte(); n = n or ((b and 127) shl k); k += 7; if (b < 128) break; if (k > 21) throw IOException("mensaje roto") }
        if (n > 2_000_000) throw IOException("mensaje enorme")
        return t to ByteArray(n).also { i.readFully(it) }
    }

    @Synchronized
    private fun packet(t: Int, d: ByteArray) {
        val o = out ?: throw IOException("sin conexión")
        var n = d.size; var head = byteArrayOf(t.toByte())
        do { val b = n % 128; n /= 128; head += (if (n > 0) b or 128 else b).toByte() } while (n > 0)
        o.write(head + d); o.flush()
    }

    fun publish(topic: String, d: ByteArray): Boolean = try {
        if (!online.value) false else { packet(0x30, text(topic) + d); true }
    } catch (_: Exception) {
        try { socket?.close() } catch (_: Exception) {}
        false
    }

    companion object {
        /** Los dos lados usan todos a la vez: si uno falla, sigue el otro. */
        val PUBLIC = listOf("mqtts://broker.emqx.io:8883", "mqtts://broker.hivemq.com:8883")
        fun all(own: String) = if (own.isBlank()) PUBLIC else listOf(own)
    }
}
