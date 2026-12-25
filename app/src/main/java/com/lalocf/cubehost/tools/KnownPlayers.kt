package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.server.ServerManager
import org.json.JSONArray
import java.io.File

/** Todos los que han entrado alguna vez, aunque ahora no estén (usercache.json del servidor). */
object KnownPlayers {
    data class Known(val name: String, val online: Boolean) {
        val bedrock get() = name.startsWith(".") || name.startsWith("*")
    }

    fun all(): List<Known> {
        val online = ServerManager.players.value.map { it.name }
        val saved = if (ServerManager.remote) com.lalocf.cubehost.remote.RemoteClient.lists.value.known else try {
            val f = File(AppPaths.serverDir, "usercache.json")
            if (!f.exists()) emptyList() else JSONArray(f.readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("name") } }
        } catch (_: Exception) {
            emptyList()
        }
        return online.map { Known(it, true) } +
            saved.filter { s -> s.isNotBlank() && online.none { it.equals(s, true) } }.distinct().take(60).map { Known(it, false) }
    }
}
