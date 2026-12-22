package com.lalocf.cubehost.tools

import android.content.Context
import android.net.Uri
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.Zips
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

enum class Edition(val label: String) { JAVA("Java"), BEDROCK("Bedrock") }

data class ConvertState(
    val running: Boolean = false,
    val stage: String = "",
    val progress: Float = -1f,
    val log: List<String> = emptyList(),
    val result: File? = null,
    val error: String? = null,
)

/**
 * Convertidor de mundos Java ⇄ Bedrock usando Chunker (de Hive Games, el mismo que recomienda Microsoft).
 * Siempre trabaja sobre COPIAS: el mundo original nunca se modifica.
 */
object WorldConverter {
    val state = MutableStateFlow(ConvertState())
    private val dir get() = File(AppPaths.root, "converter")
    private val jar get() = File(dir, "chunker-cli.jar")
    private val outDir get() = File(dir, "salidas")
    private var cachedFormats: List<String>? = null

    val installed get() = jar.exists() && jar.length() > 100_000

    private fun log(line: String) {
        val s = state.value
        state.value = s.copy(log = (s.log + line).takeLast(200))
    }

    private fun stage(text: String, progress: Float = -1f) {
        state.value = state.value.copy(stage = text, progress = progress)
    }

    /** Descarga Chunker (primero del release de este repo, si no del oficial). */
    suspend fun ensureChunker(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (installed && !force) return@withContext
        dir.mkdirs()
        stage("Descargando Chunker…")
        val tmp = File(dir, "chunker.part.jar")
        val candidates = mutableListOf("https://github.com/LaloCF2/MC-Server/releases/download/natives/chunker-cli.jar")
        try {
            val rel = Http.json("https://api.github.com/repos/HiveGamesOSS/Chunker/releases/latest")
            val assets = rel.optJSONArray("assets")
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (name.startsWith("chunker-cli") && name.endsWith(".jar")) candidates += a.optString("browser_download_url")
            }
        } catch (_: Exception) {
        }
        var last: Exception? = null
        for (url in candidates) {
            try {
                Http.download(url, tmp) { d, t -> if (t > 0) stage("Descargando Chunker…", d.toFloat() / t) }
                if (tmp.length() < 100_000) throw IOException("archivo incompleto")
                if (jar.exists()) jar.delete()
                tmp.renameTo(jar)
                cachedFormats = null
                return@withContext
            } catch (e: Exception) {
                last = e
            }
        }
        throw IOException("No se pudo descargar Chunker: ${last?.message}")
    }

    private fun javaCmd(args: List<String>): ProcessBuilder {
        val rt = JavaRuntime.info.value ?: throw IOException("Java no está instalado")
        val home = File(rt.javaHome)
        val ram = minOf(Settings.current.heapMb, 3072)
        val full = listOf(
            "-Xmx${ram}M", "-Djava.awt.headless=true", "-Djava.io.tmpdir=${AppPaths.tmpDir.path}",
            "-Dfile.encoding=UTF-8", "-Duser.language=en", "-Duser.country=US", "-jar", jar.path,
        ) + args
        val pb = ProcessBuilder(JavaRuntime.command(home, rt.launchMode, full)).redirectErrorStream(true).directory(dir)
        pb.environment().putAll(JavaRuntime.environment(home))
        return pb
    }

    /** Versiones a las que se puede convertir, de la más nueva a la más vieja. */
    suspend fun formats(edition: Edition): List<String> = withContext(Dispatchers.IO) {
        val all = cachedFormats ?: run {
            ensureChunker()
            val p = javaCmd(listOf("-i", dir.path, "-o", File(dir, "x").path, "-f", "?")).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(90, TimeUnit.SECONDS)
            Regex("""\b(JAVA|BEDROCK)_R?[0-9][0-9_]*\b""").findAll(out).map { it.value }.distinct().toList()
                .also { if (it.isNotEmpty()) cachedFormats = it }
        }
        all.filter { it.startsWith(edition.name + "_") }
            .sortedWith(compareByDescending<String, String>(VersionCmp) { number(it) })
    }

    /** JAVA_1_21_11 → 1.21.11 · JAVA_26_4 → 26.4 · BEDROCK_R21_130 → 1.21.130 · BEDROCK_R26_70 → 26.70 */
    private fun number(format: String): String {
        val rest = format.substringAfter('_')
        if (!rest.startsWith("R")) return rest.replace('_', '.')
        val parts = rest.removePrefix("R").split('_')
        val major = parts.first().toIntOrNull() ?: 0
        val minor = parts.getOrNull(1) ?: "0"
        return if (major >= 26) "$major.$minor" else "1.$major.$minor"
    }

    fun label(format: String): String = format.substringBefore('_').let { if (it == "JAVA") "Java" else "Bedrock" } + " " + number(format)

    /** Detecta si una carpeta es un mundo Java (region/) o Bedrock (db/). */
    fun detect(world: File): Edition? = when {
        File(world, "db").isDirectory -> Edition.BEDROCK
        File(world, "level.dat").exists() && (File(world, "region").isDirectory || File(world, "data").isDirectory) -> Edition.JAVA
        File(world, "level.dat").exists() -> Edition.JAVA
        else -> null
    }

    private fun findWorldRoot(base: File): File? =
        base.walkTopDown().maxDepth(4).firstOrNull { it.isDirectory && File(it, "level.dat").exists() }

    /**
     * Copia el mundo del servidor a una carpeta normal de Java.
     * Paper 26.1+ guarda todo en una carpeta (dimensions/…); Paper 1.x separa el Nether y el End.
     */
    private suspend fun copyServerWorld(level: String, dest: File) {
        val running = ServerManager.state.value == ServerState.RUNNING
        if (running) {
            ServerManager.send("save-off", echo = false)
            ServerManager.saveAllAndWait()
        }
        try {
            val main = File(AppPaths.serverDir, level)
            if (!main.exists()) throw IOException("No existe el mundo $level")
            main.copyRecursively(dest, overwrite = true)
            if (!File(main, "dimensions").isDirectory) {
                File(AppPaths.serverDir, "${level}_nether/DIM-1").takeIf { it.exists() }?.copyRecursively(File(dest, "DIM-1"), true)
                File(AppPaths.serverDir, "${level}_the_end/DIM1").takeIf { it.exists() }?.copyRecursively(File(dest, "DIM1"), true)
            }
            File(dest, "session.lock").delete()
        } finally {
            if (running) ServerManager.send("save-on", echo = false)
        }
    }

    /** Importa un .mcworld / .zip / carpeta comprimida a una carpeta temporal y devuelve la raíz del mundo. */
    private fun importZip(ctx: Context, uri: Uri, dest: File): File {
        dest.mkdirs()
        ctx.contentResolver.openInputStream(uri)?.use { Zips.unzip(it, dest) } ?: throw IOException("No se pudo abrir el archivo")
        // Algunos .zip traen el mundo dentro de otra carpeta
        return findWorldRoot(dest) ?: throw IOException("El archivo no contiene un mundo de Minecraft (falta level.dat)")
    }

    sealed interface Source {
        data class ServerWorld(val level: String) : Source
        data class Imported(val uri: Uri, val name: String) : Source
    }

    /**
     * Convierte. Devuelve la carpeta del mundo convertido.
     * El original nunca se toca: todo pasa en copias dentro de la carpeta del convertidor.
     */
    suspend fun convert(ctx: Context, source: Source, format: String, convertMaps: Boolean = true): File = withContext(Dispatchers.IO) {
        state.value = ConvertState(running = true, stage = "Preparando…")
        try {
            ensureChunker()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val work = File(dir, "trabajo_$stamp").apply { mkdirs() }
            val input = File(work, "entrada")
            stage("Copiando el mundo (el original no se modifica)…")
            val root = when (source) {
                is Source.ServerWorld -> {
                    copyServerWorld(source.level, input); input
                }
                is Source.Imported -> importZip(ctx, source.uri, input)
            }
            val from = detect(root) ?: throw IOException("No se reconoce el tipo de mundo")
            log("Mundo de entrada: ${from.label}")
            val output = File(outDir, "${root.name.ifBlank { "mundo" }}_${label(format).replace(' ', '_')}_$stamp")
            output.parentFile?.mkdirs()
            val args = mutableListOf("-i", root.path, "-o", output.path, "-f", format)
            if (!convertMaps) args += listOf("-c", """{"mapConversion":false}""")
            stage("Convirtiendo a ${label(format)}…", 0f)
            val p = javaCmd(args).start()
            val pct = Regex("""^(\d+(?:[.,]\d+)?)%$""")
            p.inputStream.bufferedReader().forEachLine { line ->
                val t = line.trim()
                val m = pct.find(t)
                if (m != null) stage("Convirtiendo a ${label(format)}…", (m.groupValues[1].replace(',', '.').toFloat() / 100f).coerceIn(0f, 1f))
                else if (t.isNotEmpty()) log(t)
                if (t.startsWith("Compacting")) stage("Compactando el mundo (puede tardar)…", -1f)
            }
            val code = p.waitFor()
            if (code != 0 || !output.exists() || output.listFiles().isNullOrEmpty()) {
                throw IOException("Chunker terminó con error (código $code). Revisa el registro de abajo.")
            }
            if (!hasTerrain(output)) {
                throw IOException("La conversión terminó pero no salió terreno. Revisa que el archivo sea el mundo correcto.")
            }
            File(output, META).writeText(
                org.json.JSONObject().put("format", format).put("version", number(format)).put("from", from.name)
                    .put("source", (source as? Source.Imported)?.name ?: (source as? Source.ServerWorld)?.level).toString(),
            )
            work.deleteRecursively()
            stage("¡Listo!", 1f)
            state.value = state.value.copy(running = false, result = output)
            output
        } catch (e: Exception) {
            state.value = state.value.copy(running = false, error = e.message ?: "Error")
            throw e
        }
    }

    /** Guarda el resultado como .mcworld (Bedrock) o .zip (Java) donde el usuario elija. */
    suspend fun export(ctx: Context, world: File, uri: Uri) = withContext(Dispatchers.IO) {
        val tmp = File(AppPaths.tmpDir, "export_${System.currentTimeMillis()}.zip")
        try {
            // .mcworld: el contenido del mundo va en la raíz del zip
            zipContents(world, tmp)
            ctx.contentResolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out, 64 * 1024) } }
                ?: throw IOException("No se pudo escribir el archivo")
        } finally {
            tmp.delete()
        }
    }

    private fun zipContents(dir: File, out: File) {
        java.util.zip.ZipOutputStream(out.outputStream().buffered(1 shl 16)).use { zos ->
            dir.walkTopDown().filter { it.isFile && it.name != META }.forEach { f ->
                val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                zos.putNextEntry(java.util.zip.ZipEntry(rel))
                f.inputStream().use { it.copyTo(zos, 64 * 1024) }
                zos.closeEntry()
            }
        }
    }

    /**
     * Pone un mundo Java convertido como mundo del servidor. Antes hace un respaldo de los mundos actuales.
     * Paper guarda el Nether y el End en carpetas aparte, así que se separan aquí.
     */
    suspend fun installAsServerWorld(world: File, level: String) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor primero")
        if (detect(world) != Edition.JAVA) throw IOException("Solo un mundo de Java se puede usar en el servidor")
        val worldVer = version(world)
        val mcNow = serverMc()
        if (worldVer != null && mcNow.isNotBlank() && VersionCmp.compare(worldVer, mcNow.substringBefore('-')) > 0) {
            throw IOException(
                "Este mundo es de Java $worldVer y tu servidor es $mcNow. Paper borraría los terrenos más nuevos y " +
                    "crearía unos nuevos. Conviértelo otra vez eligiendo \"Igual que tu servidor\".",
            )
        }
        val existing = Backups.worlds().map { it.name }
        if (existing.isNotEmpty()) Backups.create(existing, "antes de convertir")
        listOf(level, "${level}_nether", "${level}_the_end").forEach { File(AppPaths.serverDir, it).deleteRecursively() }
        val main = File(AppPaths.serverDir, level)
        world.copyRecursively(main, overwrite = true)
        File(main, "session.lock").delete()
        File(main, META).delete()
        // Paper 1.x (antes de 26.1) guarda el Nether y el End en carpetas aparte
        val mc = com.lalocf.cubehost.updates.InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion
        val legacyPaper = mc.startsWith("1.")
        if (legacyPaper && !File(main, "dimensions").isDirectory) {
            File(main, "DIM-1").takeIf { it.exists() }?.let { nether ->
                val d = File(AppPaths.serverDir, "${level}_nether").apply { mkdirs() }
                nether.copyRecursively(File(d, "DIM-1"), true); nether.deleteRecursively()
                File(main, "level.dat").copyTo(File(d, "level.dat"), true)
            }
            File(main, "DIM1").takeIf { it.exists() }?.let { end ->
                val d = File(AppPaths.serverDir, "${level}_the_end").apply { mkdirs() }
                end.copyRecursively(File(d, "DIM1"), true); end.deleteRecursively()
                File(main, "level.dat").copyTo(File(d, "level.dat"), true)
            }
        }
    }

    fun serverMc(): String = com.lalocf.cubehost.updates.InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion

    /**
     * El formato de Java para el servidor: el mismo de su versión o, si Chunker no lo tiene, el más nuevo que NO pase
     * de ella. Un mundo más nuevo que el servidor no se puede abrir: Paper regeneraría todos los chunks.
     */
    fun serverFormat(formats: List<String>): String? {
        val mc = serverMc().substringBefore('-')
        if (mc.isBlank()) return null
        return formats.filter { it.startsWith("JAVA_") && VersionCmp.compare(number(it), mc) <= 0 }
            .maxWithOrNull(compareBy(VersionCmp) { number(it) })
    }

    /** ¿Este formato de Java es más nuevo que el servidor? */
    fun newerThanServer(format: String): Boolean {
        val mc = serverMc().substringBefore('-')
        return format.startsWith("JAVA_") && mc.isNotBlank() && VersionCmp.compare(number(format), mc) > 0
    }

    private const val META = ".cubehost.json"

    /** Versión de un mundo convertido (de sus datos o del nombre de la carpeta). */
    fun version(world: File): String? {
        val meta = File(world, META)
        if (meta.exists()) runCatching { return org.json.JSONObject(meta.readText()).optString("version").ifEmpty { null } }
        Regex("""_(?:Java|Bedrock)_([0-9.]+)_""").find(world.name)?.let { return it.groupValues[1] }
        val lvl = Nbt.read(File(world, "level.dat")) ?: return null
        @Suppress("UNCHECKED_CAST")
        val data = lvl["Data"] as? Map<String, Any?> ?: return null
        @Suppress("UNCHECKED_CAST")
        return (data["Version"] as? Map<String, Any?>)?.get("Name") as? String
    }

    /** ¿Tiene terreno? (archivos de región o base de datos de Bedrock con contenido). */
    fun hasTerrain(world: File): Boolean {
        val dirs = listOf("dimensions/minecraft/overworld/region", "region", "db").map { File(world, it) }
        return dirs.any { d -> (d.listFiles()?.sumOf { it.length() } ?: 0L) > 16_384L }
    }

    data class Spot(val x: Int, val y: Int, val z: Int, val dimension: String)

    /** Dónde estaba el jugador en el mundo original (Chunker guarda al jugador local de Bedrock). */
    @Suppress("UNCHECKED_CAST")
    fun lastSpot(world: File): Spot? {
        val files = (File(world, "players/data").listFiles() ?: emptyArray()) + (File(world, "playerdata").listFiles() ?: emptyArray())
        val tag: Map<String, Any?>? = files.filter { it.name.endsWith(".dat") }.firstNotNullOfOrNull { Nbt.read(it) }
            ?: (Nbt.read(File(world, "level.dat"))?.get("Data") as? Map<String, Any?>)?.get("Player") as? Map<String, Any?>
        val pos = tag?.get("Pos") as? List<*> ?: return null
        val nums = pos.mapNotNull { (it as? Number)?.toDouble() }
        if (nums.size < 3) return null
        val dim = (tag["Dimension"] as? String) ?: "minecraft:overworld"
        return Spot(nums[0].toInt(), nums[1].toInt(), nums[2].toInt(), dim)
    }

    fun results(): List<File> = outDir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun delete(f: File) = f.deleteRecursively()

    fun reset() {
        state.value = ConvertState()
    }

    @Suppress("unused")
    private fun looksLikeZip(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { ZipInputStream(it).nextEntry != null } ?: false
    } catch (e: Exception) {
        false
    }
}
