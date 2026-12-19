package com.lalocf.cubehost.runtime

import android.content.Context
import android.net.Uri
import android.os.Build
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class NativeInfo(val version: String, val source: String, val installedAt: Long)

/**
 * Librería WebRTC (libdatachannel-java) compilada para Android.
 *
 * Desde Bedrock 26.60 los jugadores solo se conectan por NetherNet (WebRTC). Geyser trae esa librería
 * para Linux, Windows y Mac, pero no para Android, y por eso decía "NetherNet will not start".
 * La compilamos en GitHub Actions (.github/workflows/natives.yml) y Geyser la carga con
 * -Dlibdatachannel.native.datachannel-java.path=...
 */
object WebRtcNatives {
    private const val REPO = "LaloCF2/MC-Server"
    private const val TAG = "natives"

    val state = MutableStateFlow<NativeInfo?>(null)
    val busy = MutableStateFlow(false)

    private val infoFile get() = File(AppPaths.nativesDir, "info.json")
    /** Copia descargada (puede ser más nueva que la que viene en el APK). */
    val file get() = File(AppPaths.nativesDir, "libdatachannel-java.so")
    private val downloaded get() = file.exists() && file.length() > 10_000

    /** Copia que viene dentro del APK (la extrae Android al instalar). */
    val bundled: File?
        get() = try {
            File(com.lalocf.cubehost.App.ctx.applicationInfo.nativeLibraryDir, "libdatachannel-java.so").takeIf { it.exists() && it.length() > 10_000 }
        } catch (e: Exception) {
            null
        }

    /** La librería que se va a usar: la descargada si existe, si no la del APK. */
    val best: File? get() = if (downloaded) file else bundled
    val installed get() = best != null

    fun abi(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "arm64-v8a"
        "armeabi-v7a" -> "armeabi-v7a"
        "x86_64" -> "x86_64"
        else -> "arm64-v8a"
    }

    fun load() {
        state.value = try {
            if (installed && infoFile.exists()) {
                val o = JSONObject(infoFile.readText())
                NativeInfo(o.optString("version"), o.optString("source"), o.optLong("installedAt"))
            } else if (downloaded) NativeInfo("manual", "archivo", file.lastModified())
            else if (bundled != null) NativeInfo("incluida", "APK", 0L) else null
        } catch (e: Exception) {
            null
        }
    }

    /** Argumentos para que Geyser use nuestra librería en vez de buscar la de Linux. */
    fun jvmArgs(): List<String> {
        val f = best ?: return emptyList()
        val dirs = listOf(f.parentFile?.absolutePath, File(com.lalocf.cubehost.App.ctx.applicationInfo.nativeLibraryDir).absolutePath)
            .filterNotNull().distinct()
        return listOf(
            // Geyser intenta primero System.loadLibrary("datachannel-java") con esta ruta…
            "-Djava.library.path=" + dirs.joinToString(":"),
            // …y si falla, esta ruta exacta antes de buscar la versión de Linux.
            "-Dlibdatachannel.native.datachannel-java.path=${f.absolutePath}",
        )
    }

    /** Versión publicada en el release "natives" del repo. */
    suspend fun remoteVersion(): String? = try {
        val o = Http.json("https://api.github.com/repos/$REPO/releases/tags/$TAG")
        Regex("""version=(\S+)""").find(o.optString("body"))?.groupValues?.get(1)
    } catch (e: Exception) {
        null
    }

    /** Descarga la librería si falta o si hay una versión nueva. Devuelve un mensaje para el usuario. */
    suspend fun ensure(force: Boolean = false, onProgress: (Float) -> Unit = {}): String = withContext(Dispatchers.IO) {
        busy.value = true
        try {
            val remote = remoteVersion()
            val current = state.value
            if (!force && downloaded && current != null && (remote == null || remote == current.version)) {
                return@withContext "La librería WebRTC ya está lista (${current.version})"
            }
            val url = "https://github.com/$REPO/releases/download/$TAG/libdatachannel-java-${abi()}.so"
            val tmp = File(AppPaths.nativesDir, "download.so")
            try {
                Http.download(url, tmp) { d, t -> if (t > 0) onProgress(d.toFloat() / t) }
            } catch (e: IOException) {
                if (installed) return@withContext "No se pudo descargar la librería WebRTC (${e.message}); se usa la que ya tienes"
                throw IOException(
                    "Todavía no está lista la librería WebRTC para Bedrock. " +
                        "Se compila sola en GitHub (Actions → \"Natives WebRTC para Bedrock\"); intenta de nuevo cuando termine. (${e.message})"
                )
            }
            if (tmp.length() < 10_000) {
                tmp.delete(); throw IOException("La librería descargada está incompleta")
            }
            AppPaths.nativesDir.mkdirs()
            if (file.exists()) file.delete()
            tmp.renameTo(file)
            file.setReadable(true, false)
            val info = NativeInfo(remote ?: "desconocida", "GitHub ($REPO)", System.currentTimeMillis())
            infoFile.writeText(JSONObject().put("version", info.version).put("source", info.source).put("installedAt", info.installedAt).toString())
            state.value = info
            "Librería WebRTC instalada (${info.version})"
        } finally {
            busy.value = false
        }
    }

    /** Permite cargar un .so a mano (por si alguien lo compila por su cuenta). */
    suspend fun importFrom(ctx: Context, uri: Uri) = withContext(Dispatchers.IO) {
        AppPaths.nativesDir.mkdirs()
        ctx.contentResolver.openInputStream(uri)?.use { ins -> file.outputStream().use { ins.copyTo(it) } }
            ?: throw IOException("No se pudo abrir el archivo")
        val info = NativeInfo("manual", "archivo importado", System.currentTimeMillis())
        infoFile.writeText(JSONObject().put("version", info.version).put("source", info.source).put("installedAt", info.installedAt).toString())
        state.value = info
    }

    fun remove() {
        file.delete(); infoFile.delete(); state.value = null
    }
}
