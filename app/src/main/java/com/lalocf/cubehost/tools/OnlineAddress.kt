package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.ServerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Una dirección que el servicio en línea de Geyser le dio a este servidor. */
data class SavedAddress(val id: String, val address: String, val instance: String, val savedAt: Long)

/**
 * Administra la dirección del "Modo en línea de Geyser".
 *
 * El servicio de señalización (NXS) le asigna la dirección al servidor; no se puede escribir una a mano.
 * Pero esa dirección depende de la identidad guardada en plugins/Geyser-Spigot/nethernet, así que:
 *  - cada dirección que aparece se guarda (con su identidad) para poder volver a ella,
 *  - "Otra dirección" registra el servidor como uno nuevo para que el servicio dé otra,
 *  - "Aceptar" fija la elegida: antes de cada arranque se restaura su identidad y nunca cambia.
 */
object OnlineAddress {
    private val stateDir get() = File(AppPaths.pluginsDir, "Geyser-Spigot/nethernet")
    private val savedDir get() = File(AppPaths.root, "nxs-guardadas")
    private const val LINK_FILE = "operator-link.txt"

    val saved = MutableStateFlow<List<SavedAddress>>(emptyList())
    val operatorLink = MutableStateFlow<String?>(null)

    fun load() {
        saved.value = savedDir.listFiles()?.mapNotNull { d ->
            try {
                val o = JSONObject(File(d, "meta.json").readText())
                SavedAddress(d.name, o.getString("address"), o.optString("instance"), o.optLong("savedAt"))
            } catch (_: Exception) {
                null
            }
        }?.sortedByDescending { it.savedAt } ?: emptyList()
        operatorLink.value = readLink()
    }

    private fun readLink(): String? = try {
        File(stateDir, LINK_FILE).takeIf { it.exists() }?.readLines()?.firstOrNull { it.startsWith("http") }?.trim()
    } catch (_: Exception) {
        null
    }

    private fun idFor(address: String) = address.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(60)

    /** Se llama cuando Geyser dice "Players can join at …". Guarda la identidad de esa dirección. */
    suspend fun onRegistered(address: String, instance: String?) = withContext(Dispatchers.IO) {
        kotlinx.coroutines.delay(1500) // que Geyser termine de escribir sus archivos
        try {
            val id = idFor(address)
            val dest = File(savedDir, id)
            val src = stateDir
            if (src.isDirectory) {
                dest.deleteRecursively()
                src.copyRecursively(File(dest, "nethernet"), overwrite = true)
                File(dest, "meta.json").writeText(
                    JSONObject().put("address", address).put("instance", instance ?: "").put("savedAt", System.currentTimeMillis()).toString()
                )
            }
            // Si la dirección fijada no coincide (p. ej. el servicio la cambió) se avisa en la consola
            val s = Settings.current
            if (s.nxsLockedId.isNotEmpty() && s.nxsLockedId != id) {
                ServerManager.system("Aviso: la dirección fijada era ${s.nxsLockedAddress} pero el servicio dio $address", com.lalocf.cubehost.server.LogLevel.WARN)
            }
        } catch (_: Exception) {
        }
        load()
    }

    /** Antes de arrancar: si hay una dirección fijada, restaurar su identidad. */
    fun beforeStart(): String? {
        val s = Settings.current
        if (s.nxsLockedId.isEmpty()) return null
        val snap = File(savedDir, "${s.nxsLockedId}/nethernet")
        if (!snap.isDirectory) return "No se encontró la identidad de ${s.nxsLockedAddress}; se usará la actual"
        return try {
            stateDir.deleteRecursively()
            stateDir.parentFile?.mkdirs()
            snap.copyRecursively(stateDir, overwrite = true)
            "Dirección en línea fijada: ${s.nxsLockedAddress}"
        } catch (e: Exception) {
            "No se pudo restaurar la dirección fijada: ${e.message}"
        }
    }

    /** Fija la dirección [a] (Aceptar). */
    fun idOf(address: String) = idFor(address)

    fun lock(a: SavedAddress) {
        Settings.update { it.copy(nxsLockedId = a.id, nxsLockedAddress = a.address) }
    }

    fun unlock() {
        Settings.update { it.copy(nxsLockedId = "", nxsLockedAddress = "") }
    }

    /**
     * Pide otra dirección: aparta la identidad actual (queda guardada en la lista) y quita la fijada.
     * Al encender, Geyser se registra como servidor nuevo y el servicio da otra dirección.
     */
    suspend fun requestNew() = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Primero se apaga el servidor")
        unlock()
        if (stateDir.exists() && !stateDir.deleteRecursively()) throw IOException("No se pudo borrar la identidad actual")
        ServerManager.onlineAddress.value = null
    }

    /** Usa una dirección guardada (la restaura y la fija). */
    suspend fun use(a: SavedAddress) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Primero se apaga el servidor")
        lock(a)
        beforeStart()
    }

    private suspend fun stopAndWait(): Boolean {
        val was = ServerManager.isActive
        if (was) {
            ServerManager.stop()
            var waited = 0
            while (ServerManager.isActive && waited < 90_000) {
                kotlinx.coroutines.delay(300); waited += 300
            }
        }
        return was
    }

    /** Apaga (si hace falta), pide una dirección nueva y vuelve a encender. */
    suspend fun newAddressRestart() {
        stopAndWait()
        requestNew()
        ServerManager.start()
    }

    /** Apaga (si hace falta), usa una dirección guardada y vuelve a encender. */
    suspend fun useAndRestart(a: SavedAddress) {
        stopAndWait()
        use(a)
        ServerManager.start()
    }

    fun forget(a: SavedAddress) {
        File(savedDir, a.id).deleteRecursively()
        if (Settings.current.nxsLockedId == a.id) unlock()
        load()
    }
}
