package com.lalocf.cubehost.tools

import android.net.Uri
import com.lalocf.cubehost.App
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.updates.InstalledState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.zip.ZipFile

/**
 * Contenido extra para el servidor:
 * - Terrenos y estructuras (datapacks de Modrinth) → carpeta datapacks del mundo.
 * - Paquetes de texturas de Bedrock (.mcpack) → Geyser los manda a los jugadores de Bedrock al entrar.
 * - Instalación inteligente de lo que se baja desde el navegador.
 * - Webs (Chunkbase con la semilla, etc.) y las URLs propias del usuario.
 */
object Content {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private val mc get() = InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion

    val levelName: String get() = runCatching { PropertiesFile()["level-name"] }.getOrNull()?.ifBlank { null } ?: "world"
    val worldDir get() = File(AppPaths.serverDir, levelName)
    val datapacksDir get() = File(worldDir, "datapacks")
    val geyserPacksDir get() = File(AppPaths.pluginsDir, "Geyser-Spigot/packs")

    // ---------------- Datapacks ----------------

    data class Pack(val slug: String, val name: String, val desc: String, val icon: String, val worldgen: Boolean)

    val TERRAINS = listOf(
        Pack("terralith", "Terralith", "Casi 100 biomas nuevos con montañas, cañones y cuevas espectaculares. Solo bloques normales: se ve igual en Bedrock.", "Terrain", true),
        Pack("tectonic", "Tectonic", "Montañas gigantes, valles y ríos más realistas.", "Pine", true),
        Pack("incendium", "Incendium", "Un Nether nuevo con biomas, estructuras y jefes.", "Fire", true),
        Pack("nullscape", "Nullscape", "El End con islas y paisajes impresionantes.", "Star", true),
        Pack("dungeons-and-taverns", "Dungeons and Taverns", "Tabernas, mazmorras y estructuras nuevas por el mundo.", "Castle", false),
        Pack("towns-and-towers", "Towns and Towers", "Aldeas y torres de saqueadores renovadas y variadas.", "HomeGroup", false),
        Pack("explorify", "Explorify", "Más de 50 estructuras chicas para explorar.", "Compass", false),
        Pack("structory", "Structory", "Ruinas, cabañas y detalles que hacen el mundo más vivo.", "Home", false),
        Pack("repurposed-structures-datapack", "Repurposed Structures", "Versiones de estructuras para cada bioma.", "MapLegend", false),
    )

    data class InstalledPack(val file: File, val name: String, val size: Long)

    val datapacks = MutableStateFlow<List<InstalledPack>>(emptyList())
    val geyserPacks = MutableStateFlow<List<InstalledPack>>(emptyList())

    fun refresh() {
        datapacks.value = (datapacksDir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".zip") || it.isDirectory }
            .map { InstalledPack(it, it.nameWithoutExtension, if (it.isDirectory) it.walkTopDown().sumOf { f -> f.length() } else it.length()) }
            .sortedBy { it.name.lowercase() }
        geyserPacks.value = (geyserPacksDir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".mcpack") || it.name.endsWith(".zip") }
            .map { InstalledPack(it, it.nameWithoutExtension, it.length()) }.sortedBy { it.name.lowercase() }
    }

    fun isInstalled(slug: String) = datapacks.value.any { it.name.lowercase().contains(slug.substringBefore('-').lowercase()) }

    data class SearchHit(val slug: String, val title: String, val desc: String, val downloads: Long, val icon: String?)

    /** Busca datapacks en Modrinth. */
    suspend fun searchDatapacks(query: String): List<SearchHit> {
        val facets = JSONArray().put(JSONArray().put("project_type:datapack"))
        val url = "https://api.modrinth.com/v2/search?query=${enc(query)}&limit=30&index=${if (query.isBlank()) "downloads" else "relevance"}&facets=${enc(facets.toString())}"
        val hits = Http.json(url).getJSONArray("hits")
        return (0 until hits.length()).map { i ->
            val h = hits.getJSONObject(i)
            SearchHit(h.optString("slug"), h.optString("title"), h.optString("description"), h.optLong("downloads"), h.optString("icon_url").ifEmpty { null })
        }
    }

    /** Baja la versión de datapack que va con el servidor y la pone en el mundo. */
    suspend fun installDatapack(slug: String, name: String): String = withContext(Dispatchers.IO) {
        fun url(withGame: Boolean) = "https://api.modrinth.com/v2/project/${enc(slug)}/version?loaders=${enc("[\"datapack\"]")}" +
            if (withGame && mc.isNotBlank()) "&game_versions=${enc(JSONArray(listOf(mc)).toString())}" else ""
        var arr = Http.jsonArray(url(true))
        var exact = true
        if (arr.length() == 0) {
            arr = Http.jsonArray(url(false)); exact = false
        }
        if (arr.length() == 0) throw IOException("$name no tiene versión de datapack")
        val v = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optString("version_type") == "release" } ?: arr.getJSONObject(0)
        val files = v.getJSONArray("files")
        val f = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optBoolean("primary") } ?: files.getJSONObject(0)
        datapacksDir.mkdirs()
        // Quitar versiones viejas del mismo pack
        datapacksDir.listFiles()?.filter { it.name.lowercase().startsWith(slug.substringBefore('-').lowercase()) }?.forEach { it.deleteRecursively() }
        val dest = File(datapacksDir, f.getString("filename"))
        val hashes = f.optJSONObject("hashes")
        Http.download(f.getString("url"), dest, if (hashes?.has("sha512") == true) "SHA-512" else null, hashes?.optString("sha512"))
        refresh()
        val versions = v.optJSONArray("game_versions")
        val forWhat = if (versions != null && versions.length() > 0) versions.getString(versions.length() - 1) else "?"
        buildString {
            append("$name instalado (para $forWhat).")
            if (!exact) append(" Ojo: no hay versión exacta para tu servidor ($mc), puede fallar.")
            append(if (ServerManager.isActive) " Reinicia el servidor para activarlo." else " Se activa al encender.")
        }
    }

    // ---------------- Varios mundos ----------------

    /** Mundos que hay en el servidor (carpetas con level.dat). */
    fun worlds(): List<String> = (AppPaths.serverDir.listFiles() ?: emptyArray())
        .filter { it.isDirectory && File(it, "level.dat").exists() && !it.name.endsWith("_incompleto") && !it.name.endsWith("_nether") && !it.name.endsWith("_the_end") }
        .map { it.name }.sorted()

    fun switchTo(name: String) {
        if (ServerManager.isActive) throw IOException("Detén el servidor para cambiar de mundo")
        PropertiesFile().apply { this["level-name"] = name; save() }
        refresh()
    }

    val WORLD_TYPES = listOf(
        Triple("minecraft:normal", "Normal", "Como siempre"), Triple("minecraft:flat", "Plano", "Ideal para construir"),
        Triple("minecraft:large_biomes", "Biomas grandes", "Todo queda más lejos"), Triple("minecraft:amplified", "Amplificado", "Montañas enormes. Pide más al teléfono"),
    )

    /** Crea un mundo nuevo (se genera al encender) con los datapacks del mundo actual. El actual no se borra. */
    fun createWorld(rawName: String, seed: String, copyPacks: Boolean, type: String = "minecraft:normal"): String {
        if (ServerManager.isActive) throw IOException("Detén el servidor para crear otro mundo")
        val name = rawName.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "mundo_" + System.currentTimeMillis() / 1000 }
        val dir = File(AppPaths.serverDir, name)
        if (File(dir, "level.dat").exists()) throw IOException("Ya existe un mundo llamado $name")
        val packs = if (copyPacks) datapacksDir.listFiles()?.toList().orEmpty() else emptyList()
        File(dir, "datapacks").mkdirs()
        packs.forEach { it.copyRecursively(File(dir, "datapacks/${it.name}"), overwrite = true) }
        PropertiesFile().apply {
            this["level-name"] = name
            this["level-seed"] = seed.trim()
            this["level-type"] = type
            save()
        }
        refresh()
        return "Mundo \"$name\" listo: se crea al encender el servidor" + (if (packs.isNotEmpty()) " con ${packs.size} datapack(s)." else ".") +
            " Tu mundo anterior sigue guardado."
    }

    fun delete(p: InstalledPack) {
        p.file.deleteRecursively(); refresh()
    }

    // ---------------- Instalación inteligente ----------------

    enum class Kind(val label: String) {
        PLUGIN("Plugin"), JAVA_WORLD("Mundo de Java"), BEDROCK_WORLD("Mundo de Bedrock"), DATAPACK("Datapack"),
        BEDROCK_PACK("Paquete de texturas de Bedrock"), BEDROCK_ADDON("Addon de Bedrock"), SKIN("Imagen / skin"), UNKNOWN("Archivo"),
    }

    /** ¿Qué es este archivo? */
    fun detect(file: File): Kind {
        val n = file.name.lowercase()
        return when {
            n.endsWith(".jar") -> Kind.PLUGIN
            n.endsWith(".mcworld") -> Kind.BEDROCK_WORLD
            n.endsWith(".mcaddon") -> Kind.BEDROCK_ADDON
            n.endsWith(".mcpack") -> Kind.BEDROCK_PACK
            n.endsWith(".png") -> Kind.SKIN
            n.endsWith(".zip") -> runCatching {
                ZipFile(file).use { z ->
                    val names = z.entries().asSequence().map { it.name.replace('\\', '/') }.toList()
                    when {
                        names.any { it == "level.dat" || it.endsWith("/level.dat") } && names.any { it.contains("db/") } -> Kind.BEDROCK_WORLD
                        names.any { it == "level.dat" || it.endsWith("/level.dat") } -> Kind.JAVA_WORLD
                        names.any { it == "pack.mcmeta" || it.endsWith("/pack.mcmeta") } && names.any { it.contains("data/") } -> Kind.DATAPACK
                        names.any { it == "manifest.json" || it.endsWith("/manifest.json") } -> Kind.BEDROCK_PACK
                        names.any { it == "plugin.yml" || it == "paper-plugin.yml" } -> Kind.PLUGIN
                        else -> Kind.UNKNOWN
                    }
                }
            }.getOrDefault(Kind.UNKNOWN)
            else -> Kind.UNKNOWN
        }
    }

    /** Lo pone donde va. Devuelve qué hizo. */
    suspend fun install(file: File, kind: Kind): String = withContext(Dispatchers.IO) {
        when (kind) {
            Kind.PLUGIN -> {
                AppPaths.pluginsDir.mkdirs()
                file.copyTo(File(AppPaths.pluginsDir, file.name.let { if (it.endsWith(".jar")) it else "$it.jar" }), overwrite = true)
                "Plugin instalado. " + if (ServerManager.isActive) "Reinicia el servidor para usarlo." else "Se carga al encender."
            }
            Kind.DATAPACK -> {
                datapacksDir.mkdirs()
                file.copyTo(File(datapacksDir, file.name), overwrite = true)
                refresh()
                "Datapack puesto en el mundo \"$levelName\". " + if (ServerManager.isActive) "Usa /reload o reinicia." else ""
            }
            Kind.BEDROCK_PACK -> {
                geyserPacksDir.mkdirs()
                val name = file.name.replace(Regex("\\.zip$", RegexOption.IGNORE_CASE), ".mcpack")
                file.copyTo(File(geyserPacksDir, name), overwrite = true)
                refresh()
                "Paquete de texturas listo: Geyser se lo manda a los de Bedrock al entrar (reinicia el servidor)."
            }
            Kind.BEDROCK_ADDON -> installAddon(file)
            Kind.JAVA_WORLD -> {
                if (ServerManager.isActive) throw IOException("Detén el servidor para cambiar el mundo")
                Backups.create(listOf(levelName), "Antes de poner un mundo descargado")
                Backups.importWorld(App.ctx, Uri.fromFile(file), levelName)
                "Mundo puesto como \"$levelName\" (el anterior quedó en Respaldos)."
            }
            Kind.BEDROCK_WORLD -> {
                val fmts = WorldConverter.formats(Edition.JAVA)
                val fmt = WorldConverter.serverFormat(fmts) ?: fmts.firstOrNull() ?: throw IOException("No hay formatos")
                com.lalocf.cubehost.core.Downloads.keepAlive("Convirtiendo ${file.name}") {
                    WorldConverter.convert(App.ctx, WorldConverter.Source.Imported(Uri.fromFile(file), file.name), fmt, false)
                }
                "Mundo de Bedrock convertido a Java. Está en Más → Convertidor, listo para \"Usar en el servidor\"."
            }
            Kind.SKIN, Kind.UNKNOWN -> {
                val out = File(AppPaths.root, "descargas").apply { mkdirs() }
                file.copyTo(File(out, file.name), overwrite = true)
                "Guardado en Archivos → descargas/${file.name}"
            }
        }
    }

    /** Un .mcaddon trae paquetes de comportamiento (no funcionan en un servidor de Java) y de texturas (sí, con Geyser). */
    private fun installAddon(file: File): String {
        var textures = 0
        var behavior = 0
        geyserPacksDir.mkdirs()
        ZipFile(file).use { z ->
            val entries = z.entries().asSequence().toList()
            val roots = entries.map { it.name.replace('\\', '/') }.filter { it.endsWith("manifest.json") }.map { it.removeSuffix("manifest.json") }
            for (root in roots) {
                val manifest = z.getEntry(root + "manifest.json")?.let { z.getInputStream(it).bufferedReader().readText() } ?: continue
                val isResources = runCatching {
                    val m = JSONObject(manifest)
                    val mods = m.optJSONArray("modules") ?: JSONArray()
                    (0 until mods.length()).any { mods.getJSONObject(it).optString("type") == "resources" }
                }.getOrDefault(false)
                if (!isResources) {
                    behavior++; continue
                }
                val out = File(geyserPacksDir, (root.trimEnd('/').substringAfterLast('/').ifBlank { file.nameWithoutExtension }) + ".mcpack")
                java.util.zip.ZipOutputStream(out.outputStream()).use { zo ->
                    entries.filter { !it.isDirectory && it.name.replace('\\', '/').startsWith(root) }.forEach { e ->
                        zo.putNextEntry(java.util.zip.ZipEntry(e.name.replace('\\', '/').removePrefix(root)))
                        z.getInputStream(e).use { it.copyTo(zo) }
                        zo.closeEntry()
                    }
                }
                textures++
            }
        }
        refresh()
        return buildString {
            if (textures > 0) append("$textures paquete(s) de texturas listos para los de Bedrock (reinicia el servidor). ")
            if (behavior > 0) append("$behavior paquete(s) de comportamiento no se pueden usar: el servidor es de Java (con Geyser), y esos solo funcionan en mundos de Bedrock.")
            if (textures == 0 && behavior == 0) append("No se encontró nada que instalar en el addon.")
        }.trim()
    }

    // ---------------- Semilla ----------------

    private val seedCache get() = File(AppPaths.root, "semilla-$levelName.txt")

    /** La semilla del mundo: del servidor encendido, de los archivos del mundo o de server.properties. */
    suspend fun seed(): String? {
        if (ServerManager.isActive) {
            val out = runCatching { ServerManager.sendAndCapture(listOf("seed"), 3000) }.getOrNull().orEmpty()
            Regex("""\[(-?\d+)]""").find(out.joinToString("\n"))?.let { m ->
                runCatching { seedCache.writeText(m.groupValues[1]) }
                return m.groupValues[1]
            }
        }
        return withContext(Dispatchers.IO) {
            // Paper 26 guarda los datos del mundo en varias carpetas: se buscan todos los .dat que pueden tenerla
            val files = worldDir.walkTopDown().maxDepth(6)
                .filter { it.isFile && (it.name == "level.dat" || it.name.contains("world_gen") || it.name.contains("level_overrides")) }
                .sortedBy { if (it.name.contains("world_gen")) 0 else 1 }.toList()
            files.firstNotNullOfOrNull { f -> Nbt.read(f)?.let { findSeed(it) } }?.toString()?.also { runCatching { seedCache.writeText(it) } }
                ?: seedCache.takeIf { it.exists() }?.readText()?.trim()?.ifBlank { null }
                ?: runCatching { PropertiesFile()["level-seed"] }.getOrNull()?.trim()?.ifBlank { null }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun findSeed(m: Map<String, Any?>): Long? {
        (m["seed"] as? Long)?.let { return it }
        (m["RandomSeed"] as? Long)?.let { return it }
        for (v in m.values) if (v is Map<*, *>) findSeed(v as Map<String, Any?>)?.let { return it }
        return null
    }

    // ---------------- Webs ----------------

    data class Site(val id: String, val name: String, val url: String, val desc: String, val icon: String, val group: String, val custom: Boolean = false)

    val BUILTIN_SITES = listOf(
        Site("seedmap", "Mapa de la semilla", "https://www.chunkbase.com/apps/seed-map#seed={seed}", "Todo el mapa de tu mundo: biomas, aldeas, templos, fortalezas…", "MapLegend", "Tu mundo"),
        Site("slime", "Chunks de slime", "https://www.chunkbase.com/apps/slime-finder#seed={seed}", "Dónde aparecen los slimes (granjas).", "Slime", "Tu mundo"),
        Site("stronghold", "Fortalezas", "https://www.chunkbase.com/apps/stronghold-finder#seed={seed}", "Dónde está el portal al End.", "Portal", "Tu mundo"),
        Site("seedmapview", "Seed Map View", "https://seedmapview.com/", "Otro mapa de la semilla, más ligero. La semilla se copia sola: pégala arriba.", "Compass", "Tu mundo"),
        Site("villages", "Aldeas", "https://www.chunkbase.com/apps/village-finder#seed={seed}", "Todas las aldeas cerca de ti.", "HomeGroup", "Tu mundo"),
        Site("enchant", "Mesa de encantamientos", "https://enchantmenttable.com/", "Calcula qué encantamientos salen y cómo combinar libros en el yunque.", "Wand", "Herramientas"),
        Site("livemap", "Mapa en vivo del servidor", "http://127.0.0.1:8080", "Necesita el plugin squaremap (Plugins → Populares).", "Target", "Tu mundo"),
        Site("modrinth", "Modrinth", "https://modrinth.com/plugins?g=categories:paper", "Plugins y datapacks. Lo que bajes se instala solo.", "Puzzle", "Descargar cosas"),
        Site("pmc", "Planet Minecraft · Mapas", "https://www.planetminecraft.com/projects/?platform=1", "Mundos y mapas para bajar.", "Earth", "Descargar cosas"),
        Site("mcpedl", "MCPEDL", "https://mcpedl.com", "Texturas y addons de Bedrock (las texturas sí funcionan con Geyser).", "Package", "Descargar cosas"),
        Site("namemc", "NameMC · Skins", "https://namemc.com/minecraft-skins", "Skins para poner con SkinsRestorer.", "Account", "Descargar cosas"),
        Site("skindex", "The Skindex", "https://www.minecraftskins.com", "Miles de skins y un editor.", "Palette", "Descargar cosas"),
        Site("mcstacker", "MCStacker", "https://mcstacker.net", "Arma comandos complicados (mobs, objetos, efectos).", "Cog", "Herramientas"),
        Site("gamergeeks", "Generadores de comandos", "https://www.gamergeeks.net/apps/minecraft", "Objetos, cartelitos, cohetes, cabezas…", "Toolbox", "Herramientas"),
        Site("misode", "Misode", "https://misode.github.io", "Generadores de datapacks y terrenos.", "Flask", "Herramientas"),
        Site("tellraw", "Textos de colores", "https://minecraft.tools/en/tellraw.php", "Mensajes con colores y botones para el chat.", "Chat", "Herramientas"),
        Site("wiki", "Minecraft Wiki", "https://minecraft.wiki", "Todo sobre el juego.", "Book", "Herramientas"),
    )

    val customSites = MutableStateFlow<List<Site>>(emptyList())
    private val sitesFile get() = File(AppPaths.root, "sites.json")

    fun loadSites() {
        customSites.value = runCatching {
            val a = JSONArray(sitesFile.readText())
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Site(o.getString("id"), o.getString("name"), o.getString("url"), o.optString("desc"), o.optString("icon", "Link"), "Mis webs", true)
            }
        }.getOrDefault(emptyList())
    }

    fun saveSite(site: Site) {
        val list = customSites.value.filter { it.id != site.id } + site.copy(custom = true, group = "Mis webs")
        customSites.value = list
        sitesFile.writeText(JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("desc", it.desc).put("icon", it.icon) }).toString())
    }

    fun deleteSite(id: String) {
        customSites.value = customSites.value.filter { it.id != id }
        sitesFile.writeText(JSONArray(customSites.value.map { JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("desc", it.desc).put("icon", it.icon) }).toString())
    }

    /** Cambia {seed}, {ip}, {port}, {bedrockport}, {version}, {world} por los datos reales. */
    suspend fun expand(url: String): String {
        var u = url.trim()
        if (!u.contains("://")) u = "https://$u"
        if (u.contains("{seed}")) u = u.replace("{seed}", seed() ?: "")
        val props = runCatching { PropertiesFile() }.getOrNull()
        val ip = runCatching { NetTools.localAddresses().firstOrNull()?.ip }.getOrNull() ?: "127.0.0.1"
        return u.replace("{ip}", ip)
            .replace("{port}", props?.get("server-port") ?: "25565")
            .replace("{bedrockport}", "19132")
            .replace("{version}", mc)
            .replace("{world}", levelName)
    }
}
