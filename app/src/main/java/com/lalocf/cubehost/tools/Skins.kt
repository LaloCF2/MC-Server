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

    /** La configuración de Bedrock Skin Restorer (se crea la primera vez que arranca el servidor con el plugin). */
    private fun bsrConfig(): File? = AppPaths.pluginsDir.listFiles()?.filter { it.isDirectory }
        ?.firstOrNull { d -> d.name.contains("bedrock", true) && d.name.contains("skin", true) }
        ?.let { File(it, "config.yml") }?.takeIf { it.exists() }

    /**
     * Ajusta Bedrock Skin Restorer para que funcione mejor en el teléfono:
     * más intentos, espera un poco más al entrar, vuelve a pedir la skin al reaparecer o cambiar de dimensión,
     * y permite que el botón "Recargar skin" de la app funcione aunque el jugador no sea admin.
     */
    fun patchConfigs(): List<String> {
        val f = bsrConfig() ?: return emptyList()
        val changes = mutableListOf<String>()
        val y = com.lalocf.cubehost.server.YamlPatch
        if (y.set(f, "fetch-retries", "5")) changes += "5 intentos"
        if (y.set(f, "fetch-on-join", "true")) changes += "al entrar"
        if (y.set(f, "fetch-on-join-delay-ticks", "60")) changes += "espera 3 s al entrar"
        if (y.set(f, "fetch-on-character-refresh", "true")) changes += "al reaparecer"
        if (y.set(f, "manual-fetch", "true")) changes += "recarga desde la app"
        if (y.set(f, "compatibility-mode.skins-restorer", skinsRestorerInstalled.toString())) changes += "compatible con SkinsRestorer"
        return changes
    }

    data class Check(val label: String, val ok: Boolean, val hint: String)

    /** Lista de lo que hace falta para que se vean las skins. */
    fun checks(): List<Check> {
        val geyser = com.lalocf.cubehost.server.GeyserConfig.geyserInstalled
        val floodgate = com.lalocf.cubehost.server.GeyserConfig.floodgateInstalled
        return listOf(
            Check("Geyser", geyser, "Sin Geyser no entran los de Bedrock"),
            Check("Floodgate", floodgate, "Floodgate es el que manda las skins de Bedrock"),
            Check("Arreglo de skins (Bedrock Skin Restorer)", bedrockFixInstalled, "Vuelve a pedir la skin si Floodgate falla"),
            Check("SkinsRestorer (opcional)", skinsRestorerInstalled, "Para poner la skin de una cuenta de Java o de una imagen"),
        )
    }

    /** Instala lo que falta y deja todo listo. Devuelve un mensaje para el usuario. */
    suspend fun autoFix(withSkinsRestorer: Boolean): String {
        val repo = com.lalocf.cubehost.updates.UpdateRepository
        val cat = com.lalocf.cubehost.updates.Catalog
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()
        suspend fun get(id: String) {
            val def = cat.find(id) ?: return
            when (val r = repo.installPlugin(def)) {
                is com.lalocf.cubehost.updates.TaskState.Failed -> failed += "${def.name}: ${r.message}"
                else -> done += def.name
            }
        }
        if (!bedrockFixInstalled) get("bedrockskins")
        if (withSkinsRestorer && !skinsRestorerInstalled) get("skinsrestorer")
        com.lalocf.cubehost.core.Settings.update { it.copy(skinFixOnJoin = true) }
        patchConfigs()
        return when {
            failed.isNotEmpty() -> "No se pudo instalar: ${failed.joinToString()}"
            done.isEmpty() -> "Ya estaba todo instalado. Reinicia el servidor y que vuelvan a entrar."
            else -> "Listo: ${done.joinToString()}. Reinicia el servidor para que funcione."
        }
    }

    /** Pone la skin desde una imagen (link .png de una skin de 64x64). Necesita SkinsRestorer. */
    fun setFromUrl(p: OnlinePlayer, url: String): String {
        if (!skinsRestorerInstalled) return "Necesitas SkinsRestorer (en Plugins → Explorar)"
        ServerManager.send("skin set ${url.trim()} ${p.name}")
        return "Poniendo la skin a ${p.name}…"
    }
}
