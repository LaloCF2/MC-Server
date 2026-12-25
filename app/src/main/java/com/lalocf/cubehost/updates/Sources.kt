package com.lalocf.cubehost.updates

import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.VersionCmp
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** Algo descargable con su versión. */
data class RemoteArtifact(
    val id: String,
    val name: String,
    val source: String,          // paper | geyser | modrinth
    val versionKey: String,      // identificador único para comparar
    val versionLabel: String,    // lo que ve el usuario
    val url: String,
    val fileName: String,
    val hashAlgo: String?,
    val hash: String?,
    val size: Long = 0,
    val changelog: String? = null,
    val projectId: String? = null,
    val iconUrl: String? = null,
    val mcVersion: String? = null,
    val experimental: Boolean = false,
)

object PaperSource {
    private const val API = "https://fill.papermc.io/v3/projects/paper"

    /** Todas las versiones de Minecraft que tiene Paper, de la más nueva a la más vieja. */
    suspend fun versions(): List<String> {
        val o = Http.json(API)
        val groups = o.getJSONObject("versions")
        val out = mutableListOf<String>()
        groups.keys().forEach { g ->
            val arr = groups.getJSONArray(g)
            for (i in 0 until arr.length()) out += arr.getString(i)
        }
        return out.distinct().sortedWith(VersionCmp.reversed())
    }

    private fun pickBuild(arr: JSONArray, allowExperimental: Boolean): JSONObject? {
        var best: JSONObject? = null
        var bestExp: JSONObject? = null
        for (i in 0 until arr.length()) {
            val b = arr.getJSONObject(i)
            val ch = b.optString("channel", "STABLE").uppercase()
            if (ch == "STABLE" || ch == "RECOMMENDED") {
                if (best == null || b.getInt("id") > best.getInt("id")) best = b
            } else if (bestExp == null || b.getInt("id") > bestExp.getInt("id")) bestExp = b
        }
        return best ?: if (allowExperimental) bestExp else null
    }

    private fun toArtifact(mc: String, b: JSONObject): RemoteArtifact {
        val downloads = b.getJSONObject("downloads")
        val d = downloads.optJSONObject("server:default") ?: downloads.getJSONObject(downloads.keys().next())
        val build = b.getInt("id")
        val commits = b.optJSONArray("commits")
        val log = buildString {
            if (commits != null) for (i in 0 until minOf(commits.length(), 6)) {
                val msg = commits.getJSONObject(i).optString("message").lineSequence().firstOrNull() ?: continue
                append("• ").append(msg).append('\n')
            }
        }.trim()
        val ch = b.optString("channel", "STABLE").uppercase()
        return RemoteArtifact(
            id = "paper", name = "Paper", source = "paper",
            versionKey = "$mc#$build", versionLabel = "$mc · build $build",
            url = d.getString("url"), fileName = "paper.jar",
            hashAlgo = "SHA-256", hash = d.optJSONObject("checksums")?.optString("sha256")?.ifEmpty { null },
            size = d.optLong("size"), changelog = log.ifEmpty { null }, mcVersion = mc,
            experimental = ch != "STABLE" && ch != "RECOMMENDED",
        )
    }

    /** Último build de una versión concreta. */
    suspend fun latestFor(mc: String, allowExperimental: Boolean): RemoteArtifact? {
        val arr = Http.jsonArray("$API/versions/$mc/builds")
        val b = pickBuild(arr, allowExperimental) ?: return null
        return toArtifact(mc, b)
    }

    /** La versión de Minecraft más nueva que tiene un build estable (o experimental si se permite). */
    suspend fun newest(allowExperimental: Boolean, onlyReleases: Boolean = true): RemoteArtifact {
        val list = versions().let { all -> if (onlyReleases) all.filter { VersionCmp.isRelease(it) } else all }
        for (v in list.take(8)) {
            val a = try { latestFor(v, allowExperimental) } catch (e: Exception) { null }
            if (a != null) return a
        }
        throw IOException("No se encontró ningún build de Paper disponible")
    }

    /** Java mínimo que pide esa versión (si la API lo dice). */
    suspend fun minJava(mc: String): Int? = try {
        Http.json("$API/versions/$mc").optJSONObject("version")?.optJSONObject("java")
            ?.optJSONObject("version")?.optInt("minimum")?.takeIf { it > 0 }
    } catch (e: Exception) {
        null
    }
}

object GeyserSource {
    private const val API = "https://download.geysermc.org/v2/projects"

    suspend fun latest(project: String, platform: String, id: String, name: String, fileName: String): RemoteArtifact {
        val o = Http.json("$API/$project/versions/latest/builds/latest")
        val version = o.getString("version")
        val build = o.getInt("build")
        val dl = o.getJSONObject("downloads").getJSONObject(platform)
        val changes = o.optJSONArray("changes")
        val log = buildString {
            if (changes != null) for (i in 0 until minOf(changes.length(), 6)) {
                append("• ").append(changes.getJSONObject(i).optString("summary")).append('\n')
            }
        }.trim()
        return RemoteArtifact(
            id = id, name = name, source = "geyser",
            versionKey = "$version#$build", versionLabel = "$version · build $build",
            url = "$API/$project/versions/$version/builds/$build/downloads/$platform",
            fileName = fileName, hashAlgo = "SHA-256", hash = dl.optString("sha256").ifEmpty { null },
            changelog = log.ifEmpty { null },
        )
    }
}

data class ModrinthHit(
    val projectId: String, val slug: String, val title: String, val description: String,
    val author: String, val downloads: Long, val iconUrl: String?, val categories: List<String>,
)

object ModrinthSource {
    private const val API = "https://api.modrinth.com/v2"
    private val LOADERS = listOf("paper", "spigot", "bukkit", "purpur")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun jsonList(l: List<String>) = JSONArray(l).toString()

    suspend fun search(query: String, offset: Int = 0): List<ModrinthHit> {
        val facets = JSONArray()
            .put(JSONArray().put("project_type:plugin"))
            .put(JSONArray(LOADERS.map { "categories:$it" }))
        val url = "$API/search?query=${enc(query)}&limit=30&offset=$offset&index=${if (query.isBlank()) "downloads" else "relevance"}&facets=${enc(facets.toString())}"
        val hits = Http.json(url).getJSONArray("hits")
        return (0 until hits.length()).map { i ->
            val h = hits.getJSONObject(i)
            val cats = h.optJSONArray("categories")
            ModrinthHit(
                projectId = h.getString("project_id"), slug = h.optString("slug"), title = h.optString("title"),
                description = h.optString("description"), author = h.optString("author"),
                downloads = h.optLong("downloads"), iconUrl = h.optString("icon_url").ifEmpty { null },
                categories = if (cats == null) emptyList() else (0 until cats.length()).map { cats.getString(it) },
            )
        }
    }

    suspend fun latest(projectIdOrSlug: String, mcVersion: String?, id: String, name: String, fileName: String?, iconUrl: String? = null): RemoteArtifact {
        fun url(withGame: Boolean) = "$API/project/${enc(projectIdOrSlug)}/version?loaders=${enc(jsonList(LOADERS))}" +
            if (withGame && !mcVersion.isNullOrBlank()) "&game_versions=${enc(jsonList(listOf(mcVersion)))}" else ""

        var arr = Http.jsonArray(url(true))
        if (arr.length() == 0 && !mcVersion.isNullOrBlank()) arr = Http.jsonArray(url(false))
        if (arr.length() == 0) throw IOException("$name no tiene versiones para Paper")
        // Preferir "release" sobre beta/alpha
        var chosen: JSONObject? = null
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            if (v.optString("version_type") == "release") {
                chosen = v; break
            }
        }
        val v = chosen ?: arr.getJSONObject(0)
        val files = v.getJSONArray("files")
        var f = files.getJSONObject(0)
        for (i in 0 until files.length()) if (files.getJSONObject(i).optBoolean("primary")) f = files.getJSONObject(i)
        val hashes = f.optJSONObject("hashes")
        return RemoteArtifact(
            id = id, name = name, source = "modrinth",
            versionKey = v.getString("id"), versionLabel = v.optString("version_number"),
            url = f.getString("url"), fileName = fileName ?: f.getString("filename"),
            hashAlgo = if (hashes?.has("sha512") == true) "SHA-512" else if (hashes?.has("sha1") == true) "SHA-1" else null,
            hash = hashes?.optString("sha512")?.ifEmpty { null } ?: hashes?.optString("sha1")?.ifEmpty { null },
            size = f.optLong("size"), changelog = v.optString("changelog").take(600).ifEmpty { null },
            projectId = v.optString("project_id", projectIdOrSlug), iconUrl = iconUrl,
        )
    }
}

/** Plugins que la app conoce y sabe mantener al día. */
data class PluginDef(
    val id: String, val name: String, val description: String,
    val source: String, val project: String, val fileName: String, val recommended: Boolean,
)

object Catalog {
    val core = listOf(
        PluginDef("geyser", "Geyser", "Deja entrar a jugadores de Bedrock (celular, consola, Windows).", "geyser", "geyser", "Geyser-Spigot.jar", true),
        PluginDef("floodgate", "Floodgate", "Los de Bedrock entran sin tener cuenta de Java.", "geyser", "floodgate", "floodgate-spigot.jar", true),
        PluginDef("viaversion", "ViaVersion", "Permite entrar con versiones de Java más nuevas que el servidor.", "modrinth", "viaversion", "ViaVersion.jar", false),
        PluginDef("viabackwards", "ViaBackwards", "Permite entrar con versiones de Java más viejas (necesita ViaVersion).", "modrinth", "viabackwards", "ViaBackwards.jar", false),
    )

    /** Sugerencias populares útiles en un teléfono. */
    val popular = listOf(
        PluginDef("chunky", "Chunky", "Pre-genera el mundo para que no haya lag al explorar.", "modrinth", "chunky", "Chunky.jar", false),
        PluginDef("spark", "spark", "Mide el rendimiento y encuentra qué causa lag.", "modrinth", "spark", "spark.jar", false),
        PluginDef("luckperms", "LuckPerms", "Permisos y rangos para jugadores.", "modrinth", "luckperms", "LuckPerms.jar", false),
        PluginDef("essentialsx", "EssentialsX", "Comandos básicos: /home, /spawn, /tpa, kits…", "modrinth", "essentialsx", "EssentialsX.jar", false),
        PluginDef("coreprotect", "CoreProtect", "Registra y revierte destrozos (anti-grief).", "modrinth", "coreprotect", "CoreProtect.jar", false),
        PluginDef("worldedit", "WorldEdit", "Edita grandes zonas del mundo rápidamente.", "modrinth", "worldedit", "WorldEdit.jar", false),
        PluginDef("bedrockskins", "Bedrock Skin Restorer", "Arregla las skins de Bedrock que no cargan (las vuelve a pedir a GeyserMC).", "modrinth", "bedrock-skin-restorer", "BedrockSkinRestorer.jar", false),
        PluginDef("skinsrestorer", "SkinsRestorer", "Cambia o recarga skins con /skin (Java y Bedrock).", "modrinth", "skinsrestorer", "SkinsRestorer.jar", false),
        PluginDef("griefprevention", "GriefPrevention", "Cada jugador protege su terreno con una pala de oro, sin que tengas que intervenir.", "modrinth", "griefprevention", "GriefPrevention.jar", false),
        PluginDef("grimac", "Grim Anticheat", "Frena hacks de vuelo, velocidad y combate. Ya sabe que los de Bedrock juegan distinto.", "modrinth", "grimac", "GrimAC.jar", false),
        PluginDef("authmereloaded", "AuthMe Reloaded", "Pide contraseña al entrar, para que nadie use el nombre de un admin si el servidor acepta cuentas no originales.", "modrinth", "authmereloaded", "AuthMe.jar", false),
        PluginDef("openinv", "OpenInv", "Ver y editar el inventario y el cofre de ender de cualquiera, aunque esté desconectado.", "modrinth", "openinv", "OpenInv.jar", false),
        PluginDef("squaremap", "squaremap", "Mapa en vivo del mundo que se abre en la app (Webs → Mapa en vivo). Ligero. Puede tardar en salir para la versión más nueva.", "modrinth", "squaremap", "squaremap.jar", false),
        PluginDef("fancynpcs", "FancyNpcs", "Personajes (NPC) con la skin que quieras, que hablan y hacen comandos. /npc", "modrinth", "fancynpcs", "FancyNpcs.jar", false),
        PluginDef("fancyholograms", "FancyHolograms", "Textos flotantes en el mundo. /hologram", "modrinth", "fancyholograms", "FancyHolograms.jar", false),
    )

    fun find(id: String) = (core + popular).firstOrNull { it.id == id }

    suspend fun remote(def: PluginDef, mcVersion: String?): RemoteArtifact = when (def.source) {
        "geyser" -> GeyserSource.latest(def.project, "spigot", def.id, def.name, def.fileName)
        else -> ModrinthSource.latest(def.project, mcVersion, def.id, def.name, def.fileName)
    }
}
