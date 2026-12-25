package com.lalocf.cubehost.updates

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.VersionCmp
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.WebRtcNatives
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.Backups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class InstalledItem(
    val id: String,
    val name: String,
    val source: String,
    val projectId: String?,
    val versionKey: String,
    val versionLabel: String,
    val file: String,
    val iconUrl: String?,
    val mcVersion: String?,
    val installedAt: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("source", source).put("projectId", projectId)
        .put("versionKey", versionKey).put("versionLabel", versionLabel).put("file", file)
        .put("iconUrl", iconUrl).put("mcVersion", mcVersion).put("installedAt", installedAt)

    companion object {
        fun fromJson(o: JSONObject) = InstalledItem(
            o.getString("id"), o.optString("name"), o.optString("source"),
            o.optString("projectId").ifEmpty { null }, o.optString("versionKey"), o.optString("versionLabel"),
            o.optString("file"), o.optString("iconUrl").ifEmpty { null }, o.optString("mcVersion").ifEmpty { null },
            o.optLong("installedAt"),
        )

        fun from(a: RemoteArtifact) = InstalledItem(
            a.id, a.name, a.source, a.projectId, a.versionKey, a.versionLabel, a.fileName, a.iconUrl, a.mcVersion,
            System.currentTimeMillis(),
        )
    }
}

/** Qué está instalado (Paper y plugins que la app administra). */
object InstalledState {
    val paper = MutableStateFlow<InstalledItem?>(null)
    val plugins = MutableStateFlow<Map<String, InstalledItem>>(emptyMap())

    fun load() {
        try {
            val f = AppPaths.installedState
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            paper.value = o.optJSONObject("paper")?.let { InstalledItem.fromJson(it) }
            val p = o.optJSONObject("plugins")
            val map = LinkedHashMap<String, InstalledItem>()
            p?.keys()?.forEach { k -> map[k] = InstalledItem.fromJson(p.getJSONObject(k)) }
            plugins.value = map
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun save() {
        val o = JSONObject()
        paper.value?.let { o.put("paper", it.toJson()) }
        val p = JSONObject()
        plugins.value.forEach { (k, v) -> p.put(k, v.toJson()) }
        o.put("plugins", p)
        AppPaths.installedState.writeText(o.toString(2))
    }

    fun setPlugin(item: InstalledItem) {
        plugins.value = plugins.value + (item.id to item); save()
    }

    fun removePlugin(id: String) {
        plugins.value = plugins.value - id; save()
    }

    fun setPaper(item: InstalledItem) {
        paper.value = item; save()
    }
}

enum class UpdateKind { PAPER, PLUGIN, RUNTIME, NATIVE }

data class UpdateEntry(
    val id: String,
    val name: String,
    val kind: UpdateKind,
    val current: String?,
    val remote: RemoteArtifact?,
    val hasUpdate: Boolean,
    val error: String? = null,
)

sealed interface TaskState {
    data class Downloading(val progress: Float) : TaskState
    data object Installing : TaskState
    data object PendingRestart : TaskState
    data object Done : TaskState
    data class Failed(val message: String) : TaskState
}

object UpdateRepository {
    val entries = MutableStateFlow<List<UpdateEntry>>(emptyList())
    val tasks = MutableStateFlow<Map<String, TaskState>>(emptyMap())
    val checking = MutableStateFlow(false)
    val newerMinecraft = MutableStateFlow<RemoteArtifact?>(null)
    val pendingIds = MutableStateFlow<Set<String>>(emptySet())
    private val lock = Mutex()

    init {
        refreshPending()
    }

    private fun setTask(id: String, t: TaskState?) {
        tasks.value = if (t == null) tasks.value - id else tasks.value + (id to t)
    }

    val updatesAvailable get() = entries.value.count { it.hasUpdate }

    /** Busca actualizaciones de todo lo instalado. */
    suspend fun checkAll(): List<UpdateEntry> = lock.withLock {
        checking.value = true
        try {
            val s = Settings.current
            val paper = InstalledState.paper.value
            val mc = paper?.mcVersion ?: s.mcVersion.ifEmpty { null }
            val result = coroutineScope {
                val jobs = mutableListOf<kotlinx.coroutines.Deferred<UpdateEntry>>()
                // Paper (misma versión de Minecraft, build más nuevo)
                jobs += async {
                    try {
                        val r = if (mc != null) PaperSource.latestFor(mc, s.allowExperimental) else PaperSource.newest(s.allowExperimental)
                        UpdateEntry("paper", "Paper", UpdateKind.PAPER, paper?.versionLabel, r,
                            r != null && (paper == null || buildOf(r.versionKey) > buildOf(paper.versionKey) || !AppPaths.paperJar.exists()))
                    } catch (e: Exception) {
                        UpdateEntry("paper", "Paper", UpdateKind.PAPER, paper?.versionLabel, null, false, e.message)
                    }
                }
                // Plugins administrados
                for (item in InstalledState.plugins.value.values) {
                    jobs += async {
                        try {
                            val def = Catalog.find(item.id)
                            val r = if (def != null) Catalog.remote(def, mc)
                            else ModrinthSource.latest(item.projectId ?: item.id, mc, item.id, item.name, item.file, item.iconUrl)
                            val fileGone = !File(AppPaths.pluginsDir, item.file).exists() && !File(AppPaths.pluginsDir, item.file + ".disabled").exists()
                            UpdateEntry(item.id, item.name, UpdateKind.PLUGIN, item.versionLabel, r, r.versionKey != item.versionKey || fileGone)
                        } catch (e: Exception) {
                            UpdateEntry(item.id, item.name, UpdateKind.PLUGIN, item.versionLabel, null, false, e.message)
                        }
                    }
                }
                // Java
                jobs += async {
                    val rt = JavaRuntime.info.value
                    val latest = rt?.let { JavaRuntime.latestVersion(it.pkg) }
                    UpdateEntry("java", "Java (${rt?.pkg ?: s.javaPackage})", UpdateKind.RUNTIME, rt?.version,
                        latest?.let {
                            RemoteArtifact("java", "Java", "termux", it, it, "", "", null, null)
                        }, rt != null && latest != null && latest != rt.version)
                }
                // Librería WebRTC para Bedrock (solo si hay Geyser)
                if (InstalledState.plugins.value.containsKey("geyser")) {
                    jobs += async {
                        val cur = WebRtcNatives.state.value
                        val remote = WebRtcNatives.remoteVersion()
                        UpdateEntry(
                            "webrtc", "WebRTC para Bedrock", UpdateKind.NATIVE, cur?.version,
                            remote?.let { RemoteArtifact("webrtc", "WebRTC para Bedrock", "github", it, it, "", "", null, null) },
                            remote != null && (cur == null || (cur.version != remote && cur.version != "manual")),
                            if (remote == null && cur == null) "Aún no está publicada; se compila sola en GitHub Actions" else null,
                        )
                    }
                }
                jobs.awaitAll()
            }
            // ¿Hay una versión de Minecraft más nueva?
            newerMinecraft.value = try {
                val newest = PaperSource.newest(false)
                if (mc != null && VersionCmp.compare(newest.mcVersion ?: "", mc) > 0) newest else null
            } catch (_: Exception) {
                null
            }
            entries.value = result
            Settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis()) }
            result
        } finally {
            checking.value = false
        }
    }

    private fun buildOf(key: String) = key.substringAfter('#').toIntOrNull() ?: 0

    private val serverBusy get() = ServerManager.isActive

    /** Descarga e instala (o deja pendiente si el servidor está encendido). */
    suspend fun install(remote: RemoteArtifact, kind: UpdateKind): TaskState =
        com.lalocf.cubehost.core.Downloads.keepAlive("Instalando ${remote.id}") { installInner(remote, kind) }

    private suspend fun installInner(remote: RemoteArtifact, kind: UpdateKind): TaskState = withContext(Dispatchers.IO) {
        val id = remote.id
        try {
            if (kind == UpdateKind.NATIVE) {
                setTask(id, TaskState.Downloading(-1f))
                WebRtcNatives.ensure(force = true) { f -> setTask(id, TaskState.Downloading(f)) }
                setTask(id, if (serverBusy) TaskState.PendingRestart else TaskState.Done)
                markUpdated(id)
                return@withContext tasks.value[id] ?: TaskState.Done
            }
            if (kind == UpdateKind.RUNTIME) {
                if (serverBusy) throw IOException("Detén el servidor para actualizar Java")
                setTask(id, TaskState.Downloading(0f))
                JavaRuntime.install(JavaRuntime.info.value?.pkg ?: Settings.current.javaPackage) { p ->
                    if (p.fraction >= 0) setTask(id, TaskState.Downloading(p.fraction))
                }
                setTask(id, TaskState.Done)
                markUpdated(id)
                return@withContext TaskState.Done
            }
            setTask(id, TaskState.Downloading(0f))
            val tmp = File(AppPaths.downloadsDir, "$id-${System.currentTimeMillis()}.jar")
            Http.download(remote.url, tmp, remote.hashAlgo, remote.hash) { d, t ->
                setTask(id, TaskState.Downloading(if (t > 0) d.toFloat() / t else -1f))
            }
            setTask(id, TaskState.Installing)
            val result = if (serverBusy) {
                stage(remote, kind, tmp); TaskState.PendingRestart
            } else {
                place(remote, kind, tmp); TaskState.Done
            }
            setTask(id, result)
            markUpdated(id)
            result
        } catch (e: Exception) {
            val t = TaskState.Failed(e.message ?: "Error desconocido")
            setTask(id, t)
            t
        }
    }

    private fun markUpdated(id: String) {
        entries.value = entries.value.map { if (it.id == id) it.copy(hasUpdate = false) else it }
    }

    private suspend fun place(remote: RemoteArtifact, kind: UpdateKind, tmp: File) {
        if (kind == UpdateKind.PAPER) {
            val old = InstalledState.paper.value
            val changingMc = old?.mcVersion != null && remote.mcVersion != null && old.mcVersion != remote.mcVersion
            if (changingMc && Settings.current.backupBeforeUpgrade && Backups.worlds().isNotEmpty()) {
                Backups.create(Backups.worlds().map { it.name }, "antes de ${remote.mcVersion}")
            }
            moveInto(tmp, AppPaths.paperJar)
            InstalledState.setPaper(InstalledItem.from(remote))
            if (remote.mcVersion != null) Settings.update { it.copy(mcVersion = remote.mcVersion) }
        } else {
            val prev = InstalledState.plugins.value[remote.id]
            AppPaths.pluginsDir.mkdirs()
            val wasDisabled = prev != null && File(AppPaths.pluginsDir, prev.file + ".disabled").exists()
            if (prev != null && prev.file != remote.fileName) {
                File(AppPaths.pluginsDir, prev.file).delete()
                File(AppPaths.pluginsDir, prev.file + ".disabled").delete()
            }
            val target = File(AppPaths.pluginsDir, remote.fileName + if (wasDisabled) ".disabled" else "")
            moveInto(tmp, target)
            InstalledState.setPlugin(InstalledItem.from(remote))
            if (remote.id == "geyser" && !WebRtcNatives.installed) {
                try {
                    WebRtcNatives.ensure()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun moveInto(src: File, dest: File) {
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        if (!src.renameTo(dest)) {
            src.copyTo(dest, true); src.delete()
        }
    }

    // ---- Pendientes (se aplican al siguiente arranque) ----
    private fun stage(remote: RemoteArtifact, kind: UpdateKind, tmp: File) {
        AppPaths.pendingDir.mkdirs()
        val jar = File(AppPaths.pendingDir, "${remote.id}.jar")
        moveInto(tmp, jar)
        val meta = JSONObject().put("kind", kind.name).put("item", InstalledItem.from(remote).toJson())
        File(AppPaths.pendingDir, "${remote.id}.json").writeText(meta.toString())
        refreshPending()
    }

    fun refreshPending() {
        pendingIds.value = AppPaths.pendingDir.listFiles { f -> f.name.endsWith(".json") }
            ?.map { it.nameWithoutExtension }?.toSet() ?: emptySet()
    }

    /** Llamado justo antes de arrancar el servidor. */
    fun applyPending(): List<String> {
        val out = mutableListOf<String>()
        val metas = AppPaths.pendingDir.listFiles { f -> f.name.endsWith(".json") } ?: return out
        for (m in metas) {
            try {
                val o = JSONObject(m.readText())
                val item = InstalledItem.fromJson(o.getJSONObject("item"))
                val jar = File(AppPaths.pendingDir, "${item.id}.jar")
                if (!jar.exists()) {
                    m.delete(); continue
                }
                if (UpdateKind.valueOf(o.getString("kind")) == UpdateKind.PAPER) {
                    moveInto(jar, AppPaths.paperJar)
                    InstalledState.setPaper(item)
                    item.mcVersion?.let { v -> Settings.update { it.copy(mcVersion = v) } }
                } else {
                    val prev = InstalledState.plugins.value[item.id]
                    if (prev != null && prev.file != item.file) File(AppPaths.pluginsDir, prev.file).delete()
                    moveInto(jar, File(AppPaths.pluginsDir, item.file))
                    InstalledState.setPlugin(item)
                }
                out += "${item.name} ${item.versionLabel}"
                setTask(item.id, TaskState.Done)
            } catch (_: Exception) {
            } finally {
                m.delete()
            }
        }
        refreshPending()
        return out
    }

    /** Actualiza todo lo que tenga versión nueva (menos Java, que se hace a mano). */
    suspend fun updateAll(includeRuntime: Boolean = false): Int {
        var n = 0
        for (e in entries.value) {
            if (!e.hasUpdate || e.remote == null) continue
            if (e.kind == UpdateKind.RUNTIME && !includeRuntime) continue
            val r = install(e.remote, e.kind)
            if (r == TaskState.Done || r == TaskState.PendingRestart) n++
        }
        return n
    }

    /** Instala un plugin del catálogo o de Modrinth. */
    suspend fun installPlugin(def: PluginDef): TaskState {
        return try {
            val mc = InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion.ifEmpty { null }
            install(Catalog.remote(def, mc), UpdateKind.PLUGIN)
        } catch (e: Exception) {
            TaskState.Failed(e.message ?: "Error").also { setTask(def.id, it) }
        }
    }

    suspend fun installModrinth(hit: ModrinthHit): TaskState {
        val id = hit.slug.ifEmpty { hit.projectId }
        return try {
            val mc = InstalledState.paper.value?.mcVersion ?: Settings.current.mcVersion.ifEmpty { null }
            val safe = hit.title.replace(Regex("[^A-Za-z0-9._-]"), "")
            val r = ModrinthSource.latest(hit.projectId, mc, id, hit.title, "${safe.ifEmpty { id }}.jar", hit.iconUrl)
            install(r, UpdateKind.PLUGIN)
        } catch (e: Exception) {
            TaskState.Failed(e.message ?: "Error").also { setTask(id, it) }
        }
    }

    /** Cambia a otra versión de Minecraft (por ejemplo la más nueva). */
    suspend fun switchMinecraft(mc: String): TaskState {
        return try {
            val r = PaperSource.latestFor(mc, true) ?: throw IOException("No hay builds de Paper para $mc")
            val st = install(r, UpdateKind.PAPER)
            if (st == TaskState.Done || st == TaskState.PendingRestart) {
                Settings.update { it.copy(mcVersion = mc) }
                newerMinecraft.value = null
                // Los plugins dependientes de la versión también se revisan
                checkAll()
            }
            st
        } catch (e: Exception) {
            TaskState.Failed(e.message ?: "Error").also { setTask("paper", it) }
        }
    }

    fun clearTask(id: String) = setTask(id, null)

    val isServerRunning get() = ServerManager.state.value == ServerState.RUNNING
}
