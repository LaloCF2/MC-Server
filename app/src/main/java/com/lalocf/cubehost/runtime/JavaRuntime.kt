package com.lalocf.cubehost.runtime

import android.os.Build
import android.system.Os
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.tukaani.xz.XZInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class RuntimeInfo(
    val pkg: String,
    val version: String,
    val javaHome: String,
    val launchMode: String, // "direct" o "linker"
    val versionOutput: String,
    val installedAt: Long,
) {
    val javaBin get() = File(javaHome, "bin/java")
    val major: Int get() = Regex("""openjdk-(\d+)""").find(pkg)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun toJson() = JSONObject()
        .put("pkg", pkg).put("version", version).put("javaHome", javaHome)
        .put("launchMode", launchMode).put("versionOutput", versionOutput).put("installedAt", installedAt)

    companion object {
        fun fromJson(o: JSONObject) = RuntimeInfo(
            o.getString("pkg"), o.getString("version"), o.getString("javaHome"),
            o.optString("launchMode", "direct"), o.optString("versionOutput"), o.optLong("installedAt")
        )
    }
}

data class InstallProgress(val stage: String, val detail: String = "", val fraction: Float = -1f)

/**
 * Java para Android: usa los paquetes OpenJDK compilados para Android del repositorio de Termux
 * (mismo binario que ya probaste en Termux), pero instalados dentro de la app.
 */
object JavaRuntime {
    private const val TERMUX_PREFIX = "data/data/com.termux/files/usr/"

    private val MIRRORS = listOf(
        "https://packages-cf.termux.dev/apt/termux-main",
        "https://packages.termux.dev/apt/termux-main",
        "https://grimler.se/termux/termux-main",
    )

    /** Paquetes que no hacen falta para correr Java en segundo plano. */
    private val SKIP = setOf(
        "termux-tools", "termux-am", "termux-am-socket", "termux-exec", "termux-keyring", "termux-licenses",
        "bash", "dash", "coreutils", "busybox", "less", "procps", "ca-certificates", "ca-certificates-java",
        "command-not-found", "termux-core",
    )

    val PACKAGES = listOf("openjdk-25", "openjdk-21", "openjdk-17")

    val info = MutableStateFlow<RuntimeInfo?>(null)

    /**
     * El Java 25 de Termux para teléfonos de 32 bits tiene dos fallos que no dejan encender Paper: un bucle infinito
     * (se quedaba en "Starting org.bukkit.craftbukkit.Main") y Math.abs/sqrt/sin con resultados basura.
     * Este repo compila el mismo paquete corregido (.github/workflows/java32.yml) y aquí se usa ese.
     */
    private const val FIXED = "https://github.com/LaloCF2/MC-Server/releases/download/natives/openjdk-25-arm"
    val needsFix: Boolean get() = info.value?.let { arch() == "arm" && it.pkg == "openjdk-25" && !it.version.contains("cubehost") } ?: false

    private suspend fun withFixed(pkgs: Map<String, Pkg>): Map<String, Pkg> {
        val base = pkgs["openjdk-25"] ?: return pkgs
        val o = try { Http.json("$FIXED.json") } catch (e: Exception) { throw IOException("no se pudo leer el Java para 32 bits: ${e.message}") }
        return pkgs + ("openjdk-25" to base.copy(version = o.getString("version"), filename = "$FIXED.deb", sha256 = o.getString("sha256"), size = o.getLong("size")))
    }

    fun load() {
        info.value = try {
            if (AppPaths.runtimeInfo.exists()) {
                val r = RuntimeInfo.fromJson(JSONObject(AppPaths.runtimeInfo.readText()))
                if (r.javaBin.exists()) r else null
            } else null
        } catch (e: Exception) {
            null
        }
    }

    fun arch(): String = when (Build.SUPPORTED_ABIS.firstOrNull()) {
        "arm64-v8a" -> "aarch64"
        "armeabi-v7a" -> "arm"
        "x86_64" -> "x86_64"
        "x86" -> "i686"
        else -> "aarch64"
    }

    data class Pkg(
        val name: String, val version: String, val depends: String,
        val filename: String, val sha256: String, val size: Long, val provides: List<String>,
    )

    class Index(val mirror: String, val pkgs: Map<String, Pkg>)

    private var cachedIndex: Pair<Long, Index>? = null

    suspend fun loadIndex(log: (String) -> Unit = {}): Index {
        cachedIndex?.let { (t, idx) -> if (System.currentTimeMillis() - t < 10 * 60_000) return idx }
        val errors = mutableListOf<String>()
        val arch = arch()
        for (m in MIRRORS) {
            for (suffix in listOf("Packages", "Packages.xz")) {
                val url = "$m/dists/stable/main/binary-$arch/$suffix"
                try {
                    log("Leyendo ${m.substringAfter("//").substringBefore('/')}…")
                    val raw = Http.bytes(url)
                    val text = if (suffix.endsWith(".xz")) {
                        XZInputStream(ByteArrayInputStream(raw)).readBytes().toString(Charsets.UTF_8)
                    } else raw.toString(Charsets.UTF_8)
                    val pkgs = parse(text)
                    if (pkgs.isEmpty()) throw IOException("índice vacío")
                    val idx = Index(m, if (arch == "arm") withFixed(pkgs) else pkgs)
                    cachedIndex = System.currentTimeMillis() to idx
                    return idx
                } catch (e: Exception) {
                    errors += "$url → ${e.message}"
                }
            }
        }
        throw IOException("No se pudo leer el repositorio de Java:\n" + errors.joinToString("\n"))
    }

    private fun parse(text: String): Map<String, Pkg> {
        val real = HashMap<String, Pkg>()
        val provided = HashMap<String, Pkg>()
        for (stanza in text.split("\n\n")) {
            val f = HashMap<String, String>()
            var last: String? = null
            for (line in stanza.lineSequence()) {
                if (line.isBlank()) continue
                if (line[0] == ' ' || line[0] == '\t') {
                    last?.let { f[it] = f[it] + "\n" + line.trim() }; continue
                }
                val c = line.indexOf(':')
                if (c <= 0) continue
                last = line.substring(0, c)
                f[last] = line.substring(c + 1).trim()
            }
            val name = f["Package"] ?: continue
            val p = Pkg(
                name = name,
                version = f["Version"] ?: "",
                depends = listOfNotNull(f["Pre-Depends"], f["Depends"]).joinToString(", "),
                filename = f["Filename"] ?: continue,
                sha256 = f["SHA256"] ?: "",
                size = f["Size"]?.toLongOrNull() ?: 0L,
                provides = f["Provides"]?.split(',')?.map { it.trim().substringBefore(' ').substringBefore('(') } ?: emptyList(),
            )
            real[name] = p
            p.provides.forEach { if (it.isNotEmpty()) provided[it] = p }
        }
        val all = HashMap<String, Pkg>(provided)
        all.putAll(real)
        return all
    }

    fun resolve(idx: Index, root: String): List<Pkg> {
        val out = LinkedHashMap<String, Pkg>()
        val queue = ArrayDeque<String>()
        queue += root
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n in SKIP) continue
            val p = idx.pkgs[n] ?: if (n == root) throw IOException("El paquete $root no existe para ${arch()}") else continue
            if (out.containsKey(p.name)) continue
            out[p.name] = p
            for (dep in p.depends.split(',')) {
                val alts = dep.split('|').map { it.trim().substringBefore(' ').substringBefore('(').substringBefore(':') }
                    .filter { it.isNotEmpty() }
                val pick = alts.firstOrNull { idx.pkgs.containsKey(it) } ?: continue
                queue += pick
            }
        }
        return out.values.toList()
    }

    suspend fun latestVersion(pkg: String): String? = try {
        loadIndex().pkgs[pkg]?.version
    } catch (e: Exception) {
        null
    }

    /** Qué archivos del paquete se guardan (se omite documentación y archivos de desarrollo). */
    private fun keep(rel: String): Boolean {
        if (rel.isEmpty()) return false
        val segs = rel.split('/')
        if (rel.startsWith("share/man/") || rel.startsWith("share/doc/") || rel.startsWith("share/info/") ||
            rel.startsWith("share/locale/") || rel.startsWith("include/") || rel.startsWith("lib/pkgconfig/") ||
            rel.startsWith("lib/cmake/") || rel.startsWith("var/")
        ) return false
        if (rel.endsWith(".a")) return false
        if ("jmods" in segs || "demo" in segs) return false
        if (rel.endsWith("/lib/src.zip")) return false
        if (segs.size > 3 && segs[0] == "lib" && segs[1] == "jvm" && (segs[3] == "include" || segs[3] == "man")) return false
        return true
    }

    suspend fun install(pkgName: String, onProgress: (InstallProgress) -> Unit): RuntimeInfo =
        com.lalocf.cubehost.core.Downloads.keepAlive("Java") { installInner(pkgName, onProgress) }

    private suspend fun installInner(pkgName: String, onProgress: (InstallProgress) -> Unit): RuntimeInfo = withContext(Dispatchers.IO) {
        onProgress(InstallProgress("Buscando Java", "Repositorio de paquetes para ${arch()}"))
        val idx = loadIndex { onProgress(InstallProgress("Buscando Java", it)) }
        val pkgs = resolve(idx, pkgName)
        val main = pkgs.first()
        val total = pkgs.sumOf { it.size }.coerceAtLeast(1)

        // 1) Descargar
        val dlDir = File(AppPaths.downloadsDir, "termux").apply { mkdirs() }
        var doneBytes = 0L
        val files = pkgs.mapIndexed { i, p ->
            ensureActive()
            val f = File(dlDir, p.filename.substringAfterLast('/'))
            val ok = f.exists() && f.length() == p.size
            if (!ok) {
                Http.download(if (p.filename.startsWith("https://")) p.filename else "${idx.mirror}/${p.filename}", f, "SHA-256", p.sha256.ifEmpty { null }) { d, _ ->
                    onProgress(
                        InstallProgress(
                            "Descargando Java", "${p.name} (${i + 1}/${pkgs.size})",
                            ((doneBytes + d).toFloat() / total).coerceIn(0f, 1f)
                        )
                    )
                }
            }
            doneBytes += p.size
            f
        }

        // 2) Extraer en carpeta temporal
        val staging = File(AppPaths.root, "runtime.new")
        staging.deleteRecursively()
        val usr = File(staging, "usr").apply { mkdirs() }
        val links = mutableListOf<Pair<File, String>>()
        val hardLinks = mutableListOf<Pair<File, File>>()
        files.forEachIndexed { i, deb ->
            ensureActive()
            onProgress(InstallProgress("Instalando Java", "Extrayendo ${pkgs[i].name}", (i.toFloat() / files.size)))
            DebReader.openData(deb).use { data ->
                val tar = TarReader(data)
                while (true) {
                    val e = tar.next() ?: break
                    val path = e.name.removePrefix("./").removePrefix("/")
                    if (!path.startsWith(TERMUX_PREFIX)) continue
                    val rel = path.removePrefix(TERMUX_PREFIX).trimEnd('/')
                    if (!keep(rel)) continue
                    val dest = File(usr, rel)
                    when {
                        e.isDir -> dest.mkdirs()
                        e.isSymlink -> links += dest to e.linkName
                        e.isHardLink -> {
                            val target = e.linkName.removePrefix("./").removePrefix("/").removePrefix(TERMUX_PREFIX)
                            hardLinks += dest to File(usr, target)
                        }
                        e.isFile -> {
                            dest.parentFile?.mkdirs()
                            dest.outputStream().buffered(1 shl 16).use { tar.copyTo(it) }
                            if ((e.mode and 0b001_001_001) != 0) dest.setExecutable(true, false)
                        }
                    }
                }
            }
        }
        // Enlaces: los absolutos de Termux se vuelven relativos dentro de nuestra carpeta
        for ((link, target) in links) {
            link.parentFile?.mkdirs()
            val t = if (target.startsWith("/$TERMUX_PREFIX")) {
                val abs = File(usr, target.removePrefix("/$TERMUX_PREFIX"))
                link.parentFile!!.toPath().relativize(abs.toPath()).toString()
            } else target
            try {
                if (link.exists() || isLink(link)) link.delete()
                Os.symlink(t, link.path)
            } catch (e: Exception) {
                // si falla el enlace intentamos copiar el archivo
                val src = File(link.parentFile, t)
                if (src.isFile) src.copyTo(link, overwrite = true)
            }
        }
        for ((dest, src) in hardLinks) if (src.isFile) src.copyTo(dest, overwrite = true)

        // 3) Encontrar JAVA_HOME
        val javaHomeStaged = findJavaHome(usr) ?: throw IOException("No se encontró bin/java dentro del paquete $pkgName")
        File(javaHomeStaged, "bin").listFiles()?.forEach { it.setExecutable(true, false) }
        File(javaHomeStaged, "lib/jspawnhelper").takeIf { it.exists() }?.setExecutable(true, false)

        // 4) Certificados HTTPS (Paper descarga archivos de Mojang al primer arranque)
        onProgress(InstallProgress("Instalando Java", "Generando certificados de seguridad"))
        if (!AppPaths.trustStore.exists()) TrustStore.build(AppPaths.trustStore)
        val cacerts = File(javaHomeStaged, "lib/security/cacerts")
        cacerts.parentFile?.mkdirs()
        if (cacerts.exists() || isLink(cacerts)) cacerts.delete()
        AppPaths.trustStore.copyTo(cacerts, overwrite = true)

        // 5) Cambiar por la versión anterior de forma atómica
        val relHome = javaHomeStaged.relativeTo(staging).path
        val old = File(AppPaths.root, "runtime.old")
        old.deleteRecursively()
        if (AppPaths.runtimeDir.exists()) AppPaths.runtimeDir.renameTo(old)
        if (!staging.renameTo(AppPaths.runtimeDir)) throw IOException("No se pudo mover el runtime a su lugar")
        old.deleteRecursively()
        val javaHome = File(AppPaths.runtimeDir, relHome)

        // 6) Probar java -version
        onProgress(InstallProgress("Probando Java", "java -version"))
        var mode = "direct"
        val out: String = try {
            runJavaVersion(javaHome, "direct")
        } catch (e: Exception) {
            mode = "linker"
            try {
                runJavaVersion(javaHome, "linker")
            } catch (e2: Exception) {
                throw IOException("Java se instaló pero no arranca.\nDirecto: ${e.message}\nLinker: ${e2.message}")
            }
        }
        val info = RuntimeInfo(main.name, main.version, javaHome.path, mode, out.trim(), System.currentTimeMillis())
        AppPaths.runtimeInfo.writeText(info.toJson().toString(2))
        this@JavaRuntime.info.value = info
        files.forEach { it.delete() }
        onProgress(InstallProgress("Java listo", out.lineSequence().firstOrNull() ?: "", 1f))
        info
    }

    private fun isLink(f: File) = try {
        java.nio.file.Files.isSymbolicLink(f.toPath())
    } catch (e: Exception) {
        false
    }

    private fun findJavaHome(usr: File): File? {
        val candidates = mutableListOf<File>()
        File(usr, "lib/jvm").listFiles()?.let { candidates += it }
        File(usr, "opt").listFiles()?.let { candidates += it }
        return candidates.firstOrNull { File(it, "bin/java").isFile && File(it, "lib").isDirectory }
            ?: usr.walkTopDown().maxDepth(5).firstOrNull { it.name == "java" && it.parentFile?.name == "bin" && it.isFile }
                ?.parentFile?.parentFile
    }

    fun libraryPath(javaHome: File): String {
        val usrLib = File(AppPaths.runtimeDir, "usr/lib")
        return listOf(File(javaHome, "lib/server"), File(javaHome, "lib"), usrLib).joinToString(":") { it.path }
    }

    fun environment(javaHome: File): Map<String, String> = mapOf(
        "JAVA_HOME" to javaHome.path,
        "LD_LIBRARY_PATH" to libraryPath(javaHome),
        "HOME" to AppPaths.serverDir.path,
        "TMPDIR" to AppPaths.tmpDir.path,
        "LANG" to "C.UTF-8",
        "TERM" to "dumb",
        "PATH" to com.lalocf.cubehost.server.AndroidFixes.binPath(),
    )

    fun command(javaHome: File, mode: String, args: List<String>): List<String> {
        val bin = File(javaHome, "bin/java").path
        return if (mode == "linker") {
            val linker = if (android.os.Process.is64Bit()) "/system/bin/linker64" else "/system/bin/linker"
            listOf(linker, bin) + args
        } else listOf(bin) + args
    }

    private fun runJavaVersion(javaHome: File, mode: String): String {
        AppPaths.tmpDir.mkdirs()
        val pb = ProcessBuilder(command(javaHome, mode, listOf("-Xshare:auto", "-version")))
            .redirectErrorStream(true)
            .directory(AppPaths.tmpDir)
        pb.environment().putAll(environment(javaHome))
        val p = pb.start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroy(); throw IOException("java -version tardó demasiado")
        }
        if (p.exitValue() != 0 || !out.contains("version", ignoreCase = true)) {
            throw IOException("Java no arrancó (modo $mode, código ${p.exitValue()}):\n${out.take(1500)}")
        }
        return out
    }

    /**
     * Las opciones -XX que tiene esta Java. Algunos teléfonos (32 bits o con Java "mínima") no traen el recolector G1
     * y Java se niega a arrancar si le pasas una opción que no conoce. Se pregunta una vez y se guarda.
     */
    fun supportedFlags(javaHome: File, mode: String): Set<String>? {
        val cache = File(AppPaths.runtimeDir, "flags-" + (javaHome.path + mode).hashCode() + ".txt")
        if (cache.exists() && cache.length() > 100) return cache.readLines().toSet()
        return try {
            val pb = ProcessBuilder(command(javaHome, mode, listOf("-XX:+UnlockExperimentalVMOptions", "-XX:+UnlockDiagnosticVMOptions", "-XX:+PrintFlagsFinal", "-version")))
                .redirectErrorStream(true).directory(AppPaths.tmpDir.apply { mkdirs() })
            pb.environment().putAll(environment(javaHome))
            val p = pb.start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(60, TimeUnit.SECONDS)
            // Formato: "     bool UseG1GC          = true    {product} {default}"
            val names = out.lineSequence().mapNotNull { Regex("""^\s*\S+\s+(\w+)\s+:?=""").find(it)?.groupValues?.get(1) }.toSet()
            if (names.size < 100) null else {
                cache.parentFile?.mkdirs(); cache.writeText(names.joinToString("\n")); names
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Quita las -XX que esta Java no conoce. Si no hay G1, usa el recolector en serie (el más ligero). */
    fun filterFlags(javaHome: File, mode: String, args: List<String>, log: (String) -> Unit): List<String> {
        val known = supportedFlags(javaHome, mode) ?: return args
        val removed = mutableListOf<String>()
        val out = args.filter { a ->
            if (!a.startsWith("-XX:")) return@filter true
            val name = a.removePrefix("-XX:").trimStart('+', '-').substringBefore('=')
            (name in known).also { if (!it) removed += name }
        }.toMutableList()
        if (removed.isNotEmpty()) log("Esta Java no tiene: ${removed.joinToString()} (se quitaron para que arranque)")
        val g1Gone = "UseG1GC" !in known || removed.any { it.startsWith("G1") }
        if (g1Gone) {
            out.removeAll { it.startsWith("-XX:G1") || it == "-XX:+UseG1GC" }
            if ("UseSerialGC" in known && out.none { it.startsWith("-XX:+Use") && it.endsWith("GC") }) out += "-XX:+UseSerialGC"
        }
        return out
    }

    /** Vuelve a probar Java instalado y devuelve la salida. */
    suspend fun selfTest(): String = withContext(Dispatchers.IO) {
        val i = info.value ?: throw IOException("Java no está instalado")
        runJavaVersion(File(i.javaHome), i.launchMode)
    }

    fun uninstall() {
        AppPaths.runtimeDir.deleteRecursively()
        AppPaths.runtimeInfo.delete()
        info.value = null
    }
}
