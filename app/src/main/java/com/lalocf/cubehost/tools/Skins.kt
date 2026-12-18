package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.server.OnlinePlayer
import com.lalocf.cubehost.server.ServerManager
import java.io.File

/**
 * Skins de los jugadores.
 *
 * Bedrock → Geyser sube la skin a la API global de GeyserMC y Floodgate la aplica al entrar.
 * Si esa subida falla (o tarda) el jugador se ve como Steve/Alex. Los plugins de skins permiten volver a pedirla.
 */
object Skins {
    private fun has(vararg prefixes: String) = AppPaths.pluginsDir.listFiles()?.any { f ->
        f.isFile && f.name.endsWith(".jar") && prefixes.any { f.name.lowercase().startsWith(it) }
    } ?: false

    val bedrockFixInstalled get() = has("bedrockskinrestorer", "bedrock-skin-restorer", "bedrock_skin_restorer")
    val skinsRestorerInstalled get() = has("skinsrestorer")

    /** Qué hace el botón "Recargar skin" con lo que está instalado. */
    fun method(p: OnlinePlayer): String = when {
        p.bedrock && bedrockFixInstalled -> "Pide otra vez la skin de Bedrock a la API de GeyserMC"
        skinsRestorerInstalled -> "SkinsRestorer vuelve a aplicar la skin"
        else -> "Lo saca un momento para que al volver a entrar su skin se cargue de nuevo"
    }

    /** Devuelve el mensaje para el usuario. */
    fun refresh(p: OnlinePlayer): String {
        val n = p.name
        return when {
            p.bedrock && bedrockFixInstalled -> {
                ServerManager.send("execute as $n run bedrockskin")
                if (skinsRestorerInstalled) ServerManager.send("sr applyskin $n")
                "Recargando la skin de $n…"
            }
            skinsRestorerInstalled -> {
                ServerManager.send(if (p.bedrock) "sr applyskin $n" else "skin update $n")
                "Recargando la skin de $n…"
            }
            else -> {
                ServerManager.send("kick $n Recargando tu skin: vuelve a entrar")
                "$n salió para recargar su skin. Que vuelva a entrar."
            }
        }
    }

    /** Recarga a todos (solo con plugin, para no sacar a todos). */
    fun refreshAll(): String {
        val list = ServerManager.players.value
        if (list.isEmpty()) return "No hay jugadores conectados"
        if (!bedrockFixInstalled && !skinsRestorerInstalled) return "Instala el arreglo de skins para recargar a todos sin sacarlos"
        list.forEach { refresh(it) }
        return "Recargando la skin de ${list.size} jugador(es)…"
    }

    /** Pone a un jugador la skin de una cuenta de Java (necesita SkinsRestorer). */
    fun setFromJava(p: OnlinePlayer, javaName: String): String {
        if (!skinsRestorerInstalled) return "Necesitas SkinsRestorer (en Plugins → Explorar)"
        ServerManager.send("skin set $javaName ${p.name}")
        return "Poniendo la skin de $javaName a ${p.name}…"
    }

    /** Líneas de la consola que indican un problema con las skins. */
    fun isSkinProblem(line: String): Boolean =
        line.contains("Failed to upload skin", true) ||
            line.contains("Unable to resolve the skin api", true) ||
            line.contains("disconnected from the skin uploader", true) ||
            (line.contains("skin", true) && line.contains("fail", true) && line.contains("Geyser", true))

    @Suppress("unused")
    private fun cacheDir() = File(AppPaths.pluginsDir, "Geyser-Spigot/cache")
}
