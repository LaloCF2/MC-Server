package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * MCXboxBroadcast: extensión de Geyser que pone el servidor en la pestaña "Amigos" de Minecraft
 * usando una cuenta de Xbox (sirve para consolas y para no escribir IP).
 */
object XboxBroadcast {
    private val dir get() = File(AppPaths.pluginsDir, "Geyser-Spigot/extensions")
    private val jar get() = File(dir, "MCXboxBroadcastExtension.jar")
    val installed get() = jar.exists() && jar.length() > 10_000

    /** Código para iniciar sesión con la cuenta de Xbox (aparece en la consola la primera vez). */
    val authCode = MutableStateFlow<String?>(null)
    val authUrl = MutableStateFlow("https://www.microsoft.com/link")
    val sessionOk = MutableStateFlow(false)

    private val codeRx = Regex("""(?:enter the code|code:?|otc=)\s*([A-Z0-9]{6,12})\b""")
    private val urlRx = Regex("""(https://\S*microsoft\.com/\S*link\S*)""")

    fun onLine(line: String) {
        if (!line.contains("MCXboxBroadcast", true) && !line.contains("microsoft.com/link", true)) return
        urlRx.find(line)?.let { authUrl.value = it.groupValues[1].trimEnd('.', ',', ')') }
        codeRx.find(line)?.let { authCode.value = it.groupValues[1] }
        if (line.contains("Creation of Xbox LIVE session was successful", true) || line.contains("session created", true) ||
            line.contains("Successfully", true) && line.contains("MCXboxBroadcast", true)
        ) {
            sessionOk.value = true; authCode.value = null
        }
    }

    suspend fun install() = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val urls = mutableListOf("https://github.com/MCXboxBroadcast/Broadcaster/releases/latest/download/MCXboxBroadcastExtension.jar")
        try {
            val arr = Http.jsonArray("https://api.modrinth.com/v2/project/mcxboxbroadcast/version")
            for (i in 0 until arr.length()) {
                val files = arr.getJSONObject(i).optJSONArray("files") ?: continue
                for (j in 0 until files.length()) {
                    val f = files.getJSONObject(j)
                    if (f.optString("filename").contains("Extension", true)) urls += f.getString("url")
                }
                if (urls.size > 1) break
            }
        } catch (_: Exception) {
        }
        var last: Exception? = null
        for (u in urls) {
            try {
                Http.download(u, jar)
                if (jar.length() < 10_000) throw IOException("archivo incompleto")
                return@withContext
            } catch (e: Exception) {
                last = e
            }
        }
        throw IOException("No se pudo descargar MCXboxBroadcast: ${last?.message}")
    }

    fun remove() {
        jar.delete()
        sessionOk.value = false
        authCode.value = null
    }
}
