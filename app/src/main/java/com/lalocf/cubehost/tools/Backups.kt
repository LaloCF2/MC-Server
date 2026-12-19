package com.lalocf.cubehost.tools

import android.content.Context
import android.net.Uri
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Fmt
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
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class WorldInfo(val name: String, val dir: File, val size: Long, val modified: Long) {
    val kind get() = when {
        name.endsWith("_nether") -> "Nether"
        name.endsWith("_the_end") -> "El End"
        else -> "Mundo normal"
    }
}

data class BackupInfo(val file: File, val size: Long, val time: Long, val label: String, val worlds: List<String>)

object Backups {
    val busy = MutableStateFlow<String?>(null)

    fun worlds(): List<WorldInfo> =
        AppPaths.serverDir.listFiles()?.filter { it.isDirectory && File(it, "level.dat").exists() }
            ?.map { WorldInfo(it.name, it, 0L, it.lastModified()) }
            ?.sortedBy { it.name } ?: emptyList()

    suspend fun worldsWithSize(): List<WorldInfo> = withContext(Dispatchers.IO) {
        worlds().map { it.copy(size = Fmt.dirSize(it.dir)) }
    }

    fun list(): List<BackupInfo> =
        AppPaths.backupsDir.listFiles { f -> f.name.endsWith(".zip") }?.map { f ->
            val label = f.nameWithoutExtension.substringAfter("__", "").replace('_', ' ')
            val worlds = try {
                ZipFile(f).use { z -> z.comment?.removePrefix("worlds=")?.split(',')?.filter { it.isNotBlank() } ?: emptyList() }
            } catch (e: Exception) {
                emptyList()
            }
            BackupInfo(f, f.length(), f.lastModified(), label, worlds)
        }?.sortedByDescending { it.time } ?: emptyList()

    suspend fun create(names: List<String>, label: String? = null): File = withContext(Dispatchers.IO) {
        busy.value = "Preparando respaldo…"
        val running = ServerManager.state.value == ServerState.RUNNING
        try {
            if (running) {
                ServerManager.send("save-off", echo = false)
                busy.value = "Guardando el mundo…"
                ServerManager.saveAllAndWait()
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val safeLabel = label?.replace(Regex("[^A-Za-z0-9áéíóúñÁÉÍÓÚÑ .-]"), "")?.trim()?.replace(' ', '_')
            val out = File(AppPaths.backupsDir, "respaldo_$stamp" + (if (!safeLabel.isNullOrEmpty()) "__$safeLabel" else "") + ".zip")
            var count = 0
            Zips.zipDirs(AppPaths.serverDir, names, out) {
                count++
                if (count % 25 == 0) busy.value = "Comprimiendo… $count archivos"
            }
            out
        } finally {
            if (running) ServerManager.send("save-on", echo = false)
            busy.value = null
        }
    }

    suspend fun restore(b: BackupInfo) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor antes de restaurar")
        busy.value = "Restaurando…"
        try {
            val dirs = Zips.topLevelDirs(b.file)
            dirs.forEach { File(AppPaths.serverDir, it).deleteRecursively() }
            b.file.inputStream().use { Zips.unzip(it, AppPaths.serverDir) }
        } finally {
            busy.value = null
        }
    }

    fun delete(b: BackupInfo) = b.file.delete()

    /** Mundos "principales" (sin las carpetas _nether y _the_end de Paper 1.x). */
    fun mainWorlds(): List<WorldInfo> = worlds().filter { !it.name.endsWith("_nether") && !it.name.endsWith("_the_end") }

    private fun companions(name: String) = listOf(name, "${name}_nether", "${name}_the_end").map { File(AppPaths.serverDir, it) }

    suspend fun renameWorld(old: String, newRaw: String): String = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor para renombrar")
        val new = newRaw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        if (new.isEmpty()) throw IOException("Nombre vacío")
        if (File(AppPaths.serverDir, new).exists()) throw IOException("Ya existe un mundo llamado $new")
        companions(old).zip(companions(new)).forEach { (a, b) -> if (a.exists()) a.renameTo(b) }
        val props = com.lalocf.cubehost.server.PropertiesFile()
        if (props["level-name"] == old) { props["level-name"] = new; props.save() }
        new
    }

    suspend fun duplicateWorld(name: String, newRaw: String): String = withContext(Dispatchers.IO) {
        val new = newRaw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        if (new.isEmpty() || File(AppPaths.serverDir, new).exists()) throw IOException("Ese nombre ya existe")
        busy.value = "Copiando $name…"
        try {
            if (ServerManager.state.value == ServerState.RUNNING) ServerManager.saveAllAndWait()
            companions(name).zip(companions(new)).forEach { (a, b) -> if (a.exists()) a.copyRecursively(b, overwrite = true) }
            File(AppPaths.serverDir, "$new/session.lock").delete()
            File(AppPaths.serverDir, "$new/uid.dat").delete()
        } finally {
            busy.value = null
        }
        new
    }

    suspend fun deleteWorldAll(name: String) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor antes de borrar un mundo")
        companions(name).forEach { it.deleteRecursively() }
    }

    fun pruneKeep(keep: Int) {
        if (keep <= 0) return
        list().drop(keep).forEach { it.file.delete() }
    }

    /** Deja solo los [keep] respaldos automáticos más recientes. */
    fun prune(keep: Int) {
        list().filter { it.label.contains("automatico") }.drop(keep).forEach { it.file.delete() }
    }

    suspend fun deleteWorld(w: WorldInfo) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor antes de borrar un mundo")
        w.dir.deleteRecursively()
    }

    /** Importa un mundo .zip (de Java) como el mundo principal [target]. */
    suspend fun importWorld(ctx: Context, uri: Uri, target: String) = withContext(Dispatchers.IO) {
        if (ServerManager.isActive) throw IOException("Detén el servidor antes de importar")
        busy.value = "Importando mundo…"
        try {
            // Buscar dónde está level.dat dentro del zip
            var prefix: String? = null
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                ZipInputStream(ins.buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        val n = e.name.replace('\\', '/')
                        if (n == "level.dat" || n.endsWith("/level.dat")) {
                            val p = n.removeSuffix("level.dat")
                            if (prefix == null || p.length < prefix!!.length) prefix = p
                        }
                    }
                }
            } ?: throw IOException("No se pudo abrir el archivo")
            val pre = prefix ?: throw IOException("El zip no contiene un mundo de Minecraft Java (falta level.dat)")
            val dest = File(AppPaths.serverDir, target)
            if (dest.exists()) dest.deleteRecursively()
            dest.mkdirs()
            ctx.contentResolver.openInputStream(uri)?.use { Zips.unzip(it, dest, pre.ifEmpty { null }) }
        } finally {
            busy.value = null
        }
    }

    suspend fun exportTo(ctx: Context, file: File, uri: Uri) = withContext(Dispatchers.IO) {
        busy.value = "Exportando…"
        try {
            ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out, 64 * 1024) } }
                ?: throw IOException("No se pudo escribir el archivo")
        } finally {
            busy.value = null
        }
    }

    suspend fun exportWorld(ctx: Context, w: WorldInfo, uri: Uri) = withContext(Dispatchers.IO) {
        val tmp = File(AppPaths.tmpDir, "export_${w.name}.zip")
        busy.value = "Comprimiendo ${w.name}…"
        try {
            if (ServerManager.state.value == ServerState.RUNNING) ServerManager.saveAllAndWait()
            Zips.zipDirs(AppPaths.serverDir, listOf(w.name), tmp)
            ctx.contentResolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out, 64 * 1024) } }
        } finally {
            tmp.delete(); busy.value = null
        }
    }
}
