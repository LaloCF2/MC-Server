package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer

data class PfState(val publicIp: String?, val port: Int?, val error: String?, val updatedAt: Long)

/**
 * Puerto abierto con Proton VPN (experimental).
 *
 * La app de Proton para Android no tiene "port forwarding", pero se puede usar la app WireGuard con una
 * configuración de Proton que tenga NAT-PMP activado (servidores P2P, plan de pago). Proton abre un puerto
 * al azar mientras la app lo pida cada minuto con NAT-PMP; eso es lo que hace este objeto.
 */
object ProtonPf {
    const val GATEWAY = "10.2.0.1"
    val state = MutableStateFlow<PfState?>(null)
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun request(sock: DatagramSocket, gw: InetAddress, payload: ByteArray, expect: Int): ByteBuffer {
        val buf = ByteArray(32)
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                sock.send(DatagramPacket(payload, payload.size, gw, 5351))
                val p = DatagramPacket(buf, buf.size)
                sock.receive(p)
                if (p.length < expect) throw IOException("Respuesta corta de NAT-PMP")
                val bb = ByteBuffer.wrap(buf, 0, p.length)
                bb.get() // versión
                bb.get() // opcode + 128
                val result = bb.short.toInt() and 0xffff
                if (result != 0) throw IOException("NAT-PMP respondió con error $result (¿servidor P2P y NAT-PMP activado?)")
                return bb
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Sin respuesta de NAT-PMP")
    }

    /** Pide (o renueva) el puerto. Devuelve IP pública y puerto. */
    suspend fun map(lifetime: Int = 60): Pair<String, Int> = withContext(Dispatchers.IO) {
        DatagramSocket().use { sock ->
            sock.soTimeout = 2500
            val gw = InetAddress.getByName(GATEWAY)
            // 1) IP pública
            val ipResp = request(sock, gw, byteArrayOf(0, 0), 12)
            ipResp.int // epoch
            val ipBytes = ByteArray(4).also { ipResp.get(it) }
            val ip = InetAddress.getByAddress(ipBytes).hostAddress ?: "?"
            // 2) Puerto UDP y TCP (Proton reenvía el puerto público al mismo número local)
            var port = 0
            for (op in byteArrayOf(1, 2)) {
                val req = ByteBuffer.allocate(12)
                req.put(0.toByte()).put(op).putShort(0.toShort()).putShort(1.toShort()).putShort(0.toShort()).putInt(lifetime)
                val r = request(sock, gw, req.array(), 16)
                r.int // epoch
                r.short // puerto interno
                port = r.short.toInt() and 0xffff
            }
            if (port == 0) throw IOException("Proton no asignó puerto")
            ip to port
        }
    }

    /** Renueva el puerto cada 45 s mientras [keepRunning] sea verdadero. */
    fun startRenewing(keepRunning: () -> Boolean) {
        job?.cancel()
        job = scope.launch {
            while (isActive && keepRunning() && Settings.current.protonPf) {
                try {
                    val (ip, port) = map()
                    state.value = PfState(ip, port, null, System.currentTimeMillis())
                } catch (e: Exception) {
                    state.value = PfState(state.value?.publicIp, state.value?.port, e.message, System.currentTimeMillis())
                }
                delay(45_000)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
    }
}
