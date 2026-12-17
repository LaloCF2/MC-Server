package com.lalocf.cubehost.server

import android.content.Context
import android.content.Intent
import android.system.Os
import android.system.OsConstants
import com.lalocf.cubehost.App
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.TrustStore
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

enum class ServerState(val label: String) {
    STOPPED("Detenido"), STARTING("Iniciando…"), RUNNING("En línea"), STOPPING("Deteniendo…"), CRASHED("Se detuvo con error")
}

enum class LogLevel { INFO, WARN, ERROR, CMD, SYSTEM, BEDROCK }

data class LogLine(val id: Long, val text: String, val level: LogLevel)

data class OnlinePlayer(val name: String, val joinedAt: Long, val ip: String?) {
    val bedrock get() = name.startsWith(".") || name.startsWith("*")
}

data class ResourceSample(val time: Long, val rssMb: Float, val cpu: Float)

sealed interface ServerEvent {
    data class Message(val text: String) : ServerEvent
    data class Killed(val code: Int) : ServerEvent
}

object ServerManager {
    private const val MAX_LINES = 2500
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val state = MutableStateFlow(ServerState.STOPPED)
    val logs = MutableStateFlow<List<LogLine>>(emptyList())
    val players = MutableStateFlow<List<OnlinePlayer>>(emptyList())
    val startedAt = MutableStateFlow(0L)
    val javaReady = MutableStateFlow(false)
    val bedrockReady = MutableStateFlow(false)
    val tps = MutableStateFlow<Float?>(null)
    val samples = MutableStateFlow<List<ResourceSample>>(emptyList())
    val maxPlayers = MutableStateFlow(10)
    val versionLine = MutableStateFlow<String?>(null)
    val restarting = MutableStateFlow(false)
    val events = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 8)

    @Volatile private var process: Process? = null
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var userStop = false
    private var monitorJob: Job? = null
    private val pending = ConcurrentLinkedQueue<LogLine>()
    private val ids = AtomicLong()
    private val crashTimes = ArrayDeque<Long>()
    private val lineListeners = mutableListOf<(String) -> Unit>()

    private val ansi = Regex("""\u001B\[[;\d?]*[A-Za-z]""")
    private val levelRx = Regex("""^\[\d{2}:\d{2}:\d{2} (INFO|WARN|ERROR|FATAL|DEBUG)]""")
    private val joinRx = Regex("""]: ([^\s\[]+) joined the game""")
    private val leftRx = Regex("""]: ([^\s\[]+) left the game""")
    private val loginRx = Regex("""]: ([^\s\[]+)\[/([0-9a-fA-F.:]+)] logged in""")
    private val tpsRx = Regex("""TPS from last 1m, 5m, 15m: [^\d]*([\d.]+)""")
    private val versionRx = Regex("""Starting minecraft server version (\S+)""")

    init {
        scope.launch {
            while (true) {
                delay(120)
                if (pending.isEmpty()) continue
                val batch = ArrayList<LogLine>()
                while (true) batch += pending.poll() ?: break
                val merged = logs.value + batch
                logs.value = if (merged.size > MAX_LINES) merged.takeLast(MAX_LINES) else merged
            }
        }
    }

    val isActive get() = state.value == ServerState.STARTING || state.value == ServerState.RUNNING || state.value == ServerState.STOPPING

    fun system(msg: String, level: LogLevel = LogLevel.SYSTEM) {
        pending += LogLine(ids.incrementAndGet(), msg, level)
    }

    fun clearLogs() {
        pending.clear(); logs.value = emptyList()
    }

    /** Revisa que todo esté listo para arrancar. Devuelve el problema o null. */
    fun readiness(): String? = when {
        JavaRuntime.info.value == null -> "Java no está instalado. Termina la instalación en Ajustes."
        !AppPaths.paperJar.exists() -> "Falta el núcleo de Paper. Instálalo desde Plugins → Actualizaciones."
        !Settings.current.eulaAccepted -> "Debes aceptar el EULA de Minecraft."
        else -> null
    }

    fun start(ctx: Context = App.ctx) {
        if (isActive) return
        val problem = readiness()
        if (problem != null) {
            events.tryEmit(ServerEvent.Message(problem)); return
        }
        state.value = ServerState.STARTING
        scope.launch(Dispatchers.IO) {
            try {
                launchProcess(ctx)
            } catch (e: Exception) {
                system("No se pudo iniciar: ${e.message}", LogLevel.ERROR)
                state.value = ServerState.CRASHED
                events.tryEmit(ServerEvent.Message("No se pudo iniciar el servidor: ${e.message}"))
            }
        }
    }

    private fun jvmArgs(): List<String> {
        val s = Settings.current
        val args = mutableListOf(
            "-Xms${minOf(1024, s.ramMb)}M",
            "-Xmx${s.ramMb}M",
            "-Djava.io.tmpdir=${AppPaths.tmpDir.path}",
            "-Duser.home=${AppPaths.serverDir.path}",
            "-Dfile.encoding=UTF-8",
            "-Dterminal.jline=false",
            "-Dterminal.ansi=false",
            "-Djavax.net.ssl.trustStore=${AppPaths.trustStore.path}",
            "-Djavax.net.ssl.trustStorePassword=${TrustStore.PASSWORD}",
            "-Djavax.net.ssl.trustStoreType=JKS",
            "-Dpaper.disableChannelLimit=true",
            "-Dcom.mojang.eula.agree=true",
        )
        if (s.optimizedFlags) {
            args += listOf(
                "-XX:+UseG1GC", "-XX:+ParallelRefProcEnabled", "-XX:MaxGCPauseMillis=200",
                "-XX:+UnlockExperimentalVMOptions", "-XX:+DisableExplicitGC", "-XX:+AlwaysPreTouch",
                "-XX:G1NewSizePercent=30", "-XX:G1MaxNewSizePercent=40", "-XX:G1HeapRegionSize=8M",
                "-XX:G1ReservePercent=20", "-XX:G1HeapWastePercent=5", "-XX:G1MixedGCCountTarget=4",
                "-XX:InitiatingHeapOccupancyPercent=15", "-XX:G1MixedGCLiveThresholdPercent=90",
                "-XX:G1RSetUpdatingPauseTimePercent=5", "-XX:SurvivorRatio=32", "-XX:+PerfDisableSharedMem",
                "-XX:MaxTenuringThreshold=1",
            )
            // AlwaysPreTouch tarda mucho en teléfonos con poca RAM libre
            args.remove("-XX:+AlwaysPreTouch")
        }
        s.extraJvmArgs.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { args += it }
        return args
    }

    private fun launchProcess(ctx: Context) {
        val rt = JavaRuntime.info.value ?: throw IOException("Java no está instalado")
        val javaHome = File(rt.javaHome)
        AppPaths.tmpDir.mkdirs()
        if (!AppPaths.trustStore.exists()) TrustStore.build(AppPaths.trustStore)

        // Actualizaciones descargadas mientras el servidor corría
        val applied = UpdateRepository.applyPending()
        applied.forEach { system("Actualización aplicada: $it") }

        File(AppPaths.serverDir, "eula.txt").writeText("# Aceptado desde CubeHost\neula=true\n")
        PropertiesFile.writeDefaults("§aServidor de CubeHost", 10)
        val props = PropertiesFile()
        maxPlayers.value = props["max-players"]?.toIntOrNull() ?: 10
        if (Settings.current.autoPatchGeyser) {
            GeyserConfig.patch(Settings.current.bedrockPort).forEach { system("Geyser ajustado: $it") }
        }

        val args = jvmArgs() + listOf("-jar", AppPaths.paperJar.name, "--nogui")
        val env = JavaRuntime.environment(javaHome)
        fun build(mode: String) = ProcessBuilder(JavaRuntime.command(javaHome, mode, args))
            .directory(AppPaths.serverDir)
            .redirectErrorStream(true)
            .also { it.environment().putAll(env) }

        system("▶ Iniciando con Java ${rt.major} y ${Settings.current.ramMb} MB de RAM…")
        val p = try {
            build(rt.launchMode).start()
        } catch (e: IOException) {
            if (rt.launchMode == "direct") build("linker").start() else throw e
        }
        process = p
        writer = BufferedWriter(OutputStreamWriter(p.outputStream, Charsets.UTF_8))
        userStop = false
        startedAt.value = System.currentTimeMillis()
        players.value = emptyList()
        javaReady.value = false
        bedrockReady.value = false
        tps.value = null
        samples.value = emptyList()

        withMain { ctx.startForegroundServiceCompat() }

        scope.launch(Dispatchers.IO) {
            try {
                p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { handleLine(it) }
            } catch (_: Exception) {
            }
        }
        scope.launch(Dispatchers.IO) {
            val code = p.waitFor()
            onExit(code)
        }
        monitorJob?.cancel()
        monitorJob = scope.launch(Dispatchers.IO) { monitor(p) }
    }

    private fun withMain(block: () -> Unit) {
        scope.launch(Dispatchers.Main) { block() }
    }

    private fun Context.startForegroundServiceCompat() {
        try {
            startForegroundService(Intent(this, ServerService::class.java))
        } catch (e: Exception) {
            system("No se pudo crear la notificación del servidor: ${e.message}", LogLevel.WARN)
        }
    }

    private fun handleLine(rawLine: String) {
        val line = rawLine.replace(ansi, "").trimEnd()
        if (line.isEmpty()) return
        val lvl = levelRx.find(line)?.groupValues?.get(1)
        val level = when {
            lvl == "WARN" -> LogLevel.WARN
            lvl == "ERROR" || lvl == "FATAL" -> LogLevel.ERROR
            line.contains("[Geyser", true) || line.contains("[floodgate", true) -> LogLevel.BEDROCK
            else -> LogLevel.INFO
        }
        pending += LogLine(ids.incrementAndGet(), line, level)

        if (state.value == ServerState.STARTING && line.contains("Done (") && line.contains("help")) {
            state.value = ServerState.RUNNING
            javaReady.value = true
        }
        if (line.contains("Started Geyser on")) bedrockReady.value = true
        versionRx.find(line)?.let { versionLine.value = it.groupValues[1] }

        loginRx.find(line)?.let { m ->
            val name = m.groupValues[1]
            players.value = players.value.filter { it.name != name } + OnlinePlayer(name, System.currentTimeMillis(), m.groupValues[2])
        }
        joinRx.find(line)?.let { m ->
            val name = m.groupValues[1]
            if (players.value.none { it.name == name }) players.value = players.value + OnlinePlayer(name, System.currentTimeMillis(), null)
        }
        leftRx.find(line)?.let { m -> players.value = players.value.filter { it.name != m.groupValues[1] } }
        tpsRx.find(line)?.let { m -> tps.value = m.groupValues[1].toFloatOrNull() }

        synchronized(lineListeners) { lineListeners.toList() }.forEach { it(line) }
    }

    /** Espera una línea de la consola que cumpla [predicate]. */
    suspend fun awaitLine(timeoutMs: Long, predicate: (String) -> Boolean): Boolean {
        var found = false
        val l: (String) -> Unit = { if (predicate(it)) found = true }
        synchronized(lineListeners) { lineListeners += l }
        try {
            val end = System.currentTimeMillis() + timeoutMs
            while (!found && System.currentTimeMillis() < end) delay(150)
        } finally {
            synchronized(lineListeners) { lineListeners -= l }
        }
        return found
    }

    private fun onExit(code: Int) {
        monitorJob?.cancel()
        process = null
        writer = null
        val wasUser = userStop
        players.value = emptyList()
        javaReady.value = false
        bedrockReady.value = false
        tps.value = null
        system("■ El servidor se cerró (código $code)", if (code == 0 || wasUser) LogLevel.SYSTEM else LogLevel.ERROR)
        val crashed = !wasUser && code != 0
        state.value = if (crashed) ServerState.CRASHED else ServerState.STOPPED
        if (code == 137 || code == 9) events.tryEmit(ServerEvent.Killed(code))

        if (crashed && Settings.current.autoRestart) {
            val now = System.currentTimeMillis()
            while (crashTimes.isNotEmpty() && now - crashTimes.first() > 10 * 60_000) crashTimes.removeFirst()
            crashTimes.addLast(now)
            if (crashTimes.size <= 3) {
                restarting.value = true
                system("Reinicio automático en 5 segundos…")
                scope.launch {
                    delay(5000)
                    restarting.value = false
                    start()
                }
            } else {
                system("Se cerró varias veces seguidas; no se reiniciará solo. Revisa la consola.", LogLevel.ERROR)
            }
        }
    }

    fun send(command: String, echo: Boolean = true) {
        val cmd = command.trim().removePrefix("/")
        if (cmd.isEmpty()) return
        val w = writer
        if (w == null) {
            events.tryEmit(ServerEvent.Message("El servidor no está encendido")); return
        }
        if (echo) system("> $cmd", LogLevel.CMD)
        scope.launch(Dispatchers.IO) {
            try {
                w.write(cmd); w.newLine(); w.flush()
            } catch (e: IOException) {
                system("No se pudo enviar el comando: ${e.message}", LogLevel.ERROR)
            }
        }
    }

    fun stop() {
        val p = process ?: run {
            if (state.value == ServerState.CRASHED) state.value = ServerState.STOPPED
            return
        }
        if (state.value == ServerState.STOPPING) return
        userStop = true
        state.value = ServerState.STOPPING
        send("stop", echo = false)
        system("Guardando mundos y deteniendo…")
        scope.launch(Dispatchers.IO) {
            delay(60_000)
            if (process === p) {
                system("El servidor no respondió, forzando cierre…", LogLevel.WARN); p.destroy()
            }
            delay(8_000)
            if (process === p) p.destroyForcibly()
        }
    }

    fun kill() {
        userStop = true
        process?.destroyForcibly()
    }

    fun restart() {
        if (!isActive) {
            start(); return
        }
        scope.launch {
            stop()
            while (isActive) delay(300)
            delay(800)
            start()
        }
    }

    // ---- Monitor de recursos ----
    private fun pidOf(p: Process): Int? {
        var c: Class<*>? = p.javaClass
        while (c != null) {
            try {
                val f = c.getDeclaredField("pid"); f.isAccessible = true
                return f.getInt(p)
            } catch (_: Exception) {
            }
            c = c.superclass
        }
        return null
    }

    private suspend fun monitor(p: Process) {
        val pid = pidOf(p) ?: return
        val ticks = try { Os.sysconf(OsConstants._SC_CLK_TCK).toFloat() } catch (e: Exception) { 100f }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        var lastCpu = -1L
        var lastTime = 0L
        while (process === p) {
            try {
                val stat = File("/proc/$pid/stat").readText()
                val fields = stat.substringAfterLast(')').trim().split(' ')
                val cpuTicks = fields[11].toLong() + fields[12].toLong()
                val rssKb = File("/proc/$pid/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
                    ?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
                val now = System.currentTimeMillis()
                val cpu = if (lastCpu >= 0) {
                    val dt = (now - lastTime) / 1000f
                    ((cpuTicks - lastCpu) / ticks / dt / cores * 100f).coerceIn(0f, 100f)
                } else 0f
                lastCpu = cpuTicks; lastTime = now
                samples.value = (samples.value + ResourceSample(now, rssKb / 1024f, cpu)).takeLast(60)
            } catch (_: Exception) {
            }
            delay(2000)
        }
    }

    /** Pide el TPS a Paper sin llenar la consola del usuario. */
    fun requestTps() {
        if (state.value == ServerState.RUNNING) send("tps", echo = false)
    }

    suspend fun saveAllAndWait(): Boolean = withContext(Dispatchers.IO) {
        if (state.value != ServerState.RUNNING) return@withContext false
        send("save-all flush", echo = false)
        awaitLine(20_000) { it.contains("Saved the game") || it.contains("saved", true) && it.contains("world", true) }
    }
}
