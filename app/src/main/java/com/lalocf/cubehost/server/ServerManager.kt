package com.lalocf.cubehost.server

import android.content.Context
import android.content.Intent
import android.system.Os
import android.system.OsConstants
import com.lalocf.cubehost.App
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.PlayerAlerts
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

/** [num] es el número de línea desde el último encendido (lo que se ve en la consola). */
data class LogLine(val id: Long, val text: String, val level: LogLevel, val num: Int = 0, val time: Long = System.currentTimeMillis())

data class OnlinePlayer(val name: String, val joinedAt: Long, val ip: String?) {
    val bedrock get() = name.startsWith(".") || name.startsWith("*")
}

data class ResourceSample(val time: Long, val rssMb: Float, val cpu: Float)

sealed interface ServerEvent {
    data class Message(val text: String) : ServerEvent
    data class Killed(val code: Int) : ServerEvent
    data class WhitelistBlocked(val kick: WhitelistKick) : ServerEvent
    data class PlayerJoined(val name: String) : ServerEvent
    data class PlayerLeft(val name: String) : ServerEvent
}

/** Alguien intentó entrar y la lista blanca lo sacó. */
data class WhitelistKick(val name: String, val bedrock: Boolean, val time: Long = System.currentTimeMillis())

/** Lo que Geyser averiguó de la red con STUN (sirve para saber si hay CG-NAT). */
data class StunMapping(val server: String, val ip: String, val port: Int)

object ServerManager {
    private val maxLines get() = if (com.lalocf.cubehost.core.Device.tier == com.lalocf.cubehost.core.Tier.LOW) 1200 else 2500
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
    /** Por qué Bedrock no puede entrar (si Geyser lo dijo en la consola). */
    val bedrockProblem = MutableStateFlow<String?>(null)
    /** Dirección pública que da el servicio de señalización de Geyser en modo en línea. */
    val onlineAddress = MutableStateFlow<String?>(null)
    val onlineRegistered = MutableStateFlow(false)
    val skinProblem = MutableStateFlow<String?>(null)
    val whitelistKick = MutableStateFlow<WhitelistKick?>(null)
    val stun = MutableStateFlow<List<StunMapping>>(emptyList())
    /** Momento desde el que no hay jugadores (para el apagado automático). */
    @Volatile private var emptySince = 0L
    private var lastWhitelistEvent = 0L

    /** true si STUN muestra varias IP públicas o puertos cambiados: NAT estricta (casi siempre CG-NAT). */
    val strictNat: Boolean
        get() {
            val m = stun.value
            if (m.size < 2) return m.any { it.port != Settings.current.bedrockPort }
            return m.map { it.ip }.distinct().size > 1 || m.map { it.port }.distinct().size > 1
        }
    val events = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 8)

    @Volatile private var process: Process? = null
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var userStop = false
    private var monitorJob: Job? = null
    private val pending = ConcurrentLinkedQueue<LogLine>()
    private val ids = AtomicLong()
    private val lineNum = java.util.concurrent.atomic.AtomicInteger()
    /** Qué está haciendo mientras enciende ("Cargando plugins", "Preparando el mundo 40 %"). */
    val bootStage = MutableStateFlow("")
    /** El arranque lleva mucho rato sin avanzar. */
    val bootStuck = MutableStateFlow(false)
    /** true mientras el servidor va más lento a propósito para que el teléfono se enfríe. */
    val cooling = MutableStateFlow(false)
    @Volatile private var lastLineAt = 0L
    /** Encendidos seguidos que no llegaron a "En línea". */
    private var bootFails = 0
    /** Paper dijo que el mundo quedó a medias. */
    @Volatile private var brokenWorld = false
    private var repaired = false
    /** Cuánta RAM se le quitó porque Android lo cerró por falta de memoria. */
    @Volatile private var heapCut = 0
    private var stackLevel: LogLevel? = null
    private val crashTimes = ArrayDeque<Long>()
    private val lineListeners = mutableListOf<(String) -> Unit>()
    private val muted = mutableListOf<(String) -> Boolean>()

    private val ansi = Regex("""\u001B\[[;\d?]*[A-Za-z]""")
    private val levelRx = Regex("""^\[\d{2}:\d{2}:\d{2} (INFO|WARN|ERROR|FATAL|DEBUG)]""")
    private val joinRx = Regex("""]: ([^\s\[]+) joined the game""")
    private val leftRx = Regex("""]: ([^\s\[]+) left the game""")
    private val loginRx = Regex("""]: ([^\s\[]+)\[/([0-9a-fA-F.:]+)] logged in""")
    private val tpsRx = Regex("""TPS from last 1m, 5m, 15m: [^\d]*([\d.]+)""")
    private val versionRx = Regex("""Starting minecraft server version (\S+)""")
    private val geyserWlRx = Regex("""\[Geyser-[^\]]+] (\S+) has disconnected from the Java server because of .*not whitelisted""")
    private val javaWlRx = Regex("""Disconnecting ([A-Za-z0-9_]{3,16}) \(/[^)]*\): You are not whitelisted""")
    private val stunRx = Regex("""STUN discovery through (\S+) maps this host to ([0-9a-fA-F.:]+):(\d+)""")
    private val joinAtRx = Regex("""Players can join at (\S+?)(?: \(|\s*$)""")

    init {
        scope.launch {
            while (true) {
                delay(120)
                if (pending.isEmpty()) continue
                val batch = ArrayList<LogLine>()
                while (true) batch += pending.poll() ?: break
                val merged = logs.value + batch
                logs.value = if (merged.size > maxLines) merged.takeLast(maxLines) else merged
            }
        }
    }

    val isActive get() = state.value == ServerState.STARTING || state.value == ServerState.RUNNING || state.value == ServerState.STOPPING

    fun system(msg: String, level: LogLevel = LogLevel.SYSTEM) {
        pending += LogLine(ids.incrementAndGet(), msg, level, lineNum.incrementAndGet())
    }

    // ---- Servidor de otro aparato: las mismas pantallas, pero los datos y las órdenes van por el control a distancia ----

    val remote: Boolean get() = com.lalocf.cubehost.remote.RemoteClient.on

    /** Deja todo en blanco al cambiar entre este teléfono y otro aparato. */
    fun resetView() {
        clearLogs()
        state.value = ServerState.STOPPED; players.value = emptyList(); startedAt.value = 0; tps.value = null; samples.value = emptyList()
        javaReady.value = false; bedrockReady.value = false; bootStage.value = ""; bootStuck.value = false; cooling.value = false
        bedrockProblem.value = null; onlineAddress.value = null; skinProblem.value = null; versionLine.value = null; maxPlayers.value = 10
        remoteFirst = true
    }

    private var remoteFirst = true

    fun remoteState(st: ServerState, stage: String, t: Float?, ram: Int, cpu: Int, upSec: Long, max: Int, who: List<Pair<String, Long>>, bedrock: Boolean, version: String) {
        if (!remote) return
        val now = System.currentTimeMillis(); val before = players.value
        if (st == ServerState.STARTING && state.value != ServerState.STARTING) samples.value = emptyList()
        state.value = st; bootStage.value = stage; tps.value = t; maxPlayers.value = max
        javaReady.value = st == ServerState.RUNNING; bedrockReady.value = bedrock
        if (version.isNotBlank()) versionLine.value = version
        val s = if (upSec > 0) now - upSec * 1000 else 0
        if (kotlin.math.abs(s - startedAt.value) > 4000) startedAt.value = s
        if (ram > 0) samples.value = (samples.value + ResourceSample(now, ram.toFloat(), cpu.toFloat())).takeLast(60)
        val next = who.map { (n, sec) -> before.firstOrNull { it.name == n } ?: OnlinePlayer(n, now - sec * 1000, null) }
        if (next != before) players.value = next
        if (!remoteFirst) {
            next.filter { p -> before.none { it.name == p.name } }.forEach { events.tryEmit(ServerEvent.PlayerJoined(it.name)); PlayerAlerts.joined(it.name) }
            before.filter { p -> next.none { it.name == p.name } }.forEach { events.tryEmit(ServerEvent.PlayerLeft(it.name)); PlayerAlerts.left(it.name) }
        }
        remoteFirst = false
    }

    fun remoteLines(l: List<Triple<Int, LogLevel, String>>) {
        if (!remote) return
        l.forEach { (n, lv, t) ->
            val e = LogLine(ids.incrementAndGet(), t, lv, n)
            pending += e; LogDoctor.feed(e)
            synchronized(lineListeners) { lineListeners.toList() }.forEach { it(t) }
        }
    }

    /** Manda órdenes de otro aparato y junta lo que contesta el servidor, hasta que se queda callado. */
    suspend fun sendAndListen(commands: List<String>, ms: Long, quietMs: Long, echo: Boolean): List<String> {
        val got = java.util.Collections.synchronizedList(ArrayList<String>())
        var last = 0L
        val l: (String) -> Unit = { got += clean(it); last = System.currentTimeMillis() }
        // Lo que el otro aparato pregunta por su cuenta no llena la consola
        val mute: (String) -> Boolean = { it.contains("entity data") || it.contains("No entity was found") || it.contains("gamerule", true) || it.contains("Gamerule") || it.contains("TPS from last") || it.contains("The time is") || it.contains("Timeline ") || it.contains("The difficulty is") }
        synchronized(lineListeners) { lineListeners += l }
        if (!echo) synchronized(muted) { muted += mute }
        try {
            commands.forEach { send(it, echo) }
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) { delay(50); if (last > 0 && System.currentTimeMillis() - last > quietMs) break }
        } finally {
            synchronized(lineListeners) { lineListeners -= l }
            if (!echo) synchronized(muted) { muted -= mute }
        }
        return got.toList().filter { it.isNotBlank() }.take(200)
    }

    fun clearLogs() {
        pending.clear(); logs.value = emptyList(); LogDoctor.clear()
    }

    /** Revisa que todo esté listo para arrancar. Devuelve el problema o null. */
    fun readiness(): String? = when {
        remote -> null
        JavaRuntime.info.value == null -> "Java no está instalado. Termina la instalación en Ajustes."
        !AppPaths.paperJar.exists() -> "Falta el núcleo de Paper. Instálalo desde Plugins → Actualizaciones."
        !Settings.current.eulaAccepted -> "Debes aceptar el EULA de Minecraft."
        else -> null
    }

    /** Encender porque el usuario lo pidió: se olvidan los intentos fallidos anteriores. */
    fun start(ctx: Context = App.ctx) {
        if (remote) { com.lalocf.cubehost.remote.RemoteClient.order("enc", "Encendiendo…"); return }
        bootFails = 0; repaired = false
        begin(ctx)
    }

    private fun begin(ctx: Context = App.ctx) {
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

    /** Opciones -XX que esta Java rechazó (se quitan en el siguiente intento). */
    private val badFlags = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** RAM con la que se enciende: la elegida menos lo que se bajó porque Android cerró el servidor por falta de memoria. */
    val heapNow: Int get() = (Settings.current.heapMb - heapCut).coerceAtLeast(minOf(512, Settings.current.heapMb))

    private fun jvmArgs(): List<String> {
        val s = Settings.current
        val args = mutableListOf(
            "-Djava.io.tmpdir=${AppPaths.tmpDir.path}",
            "-Duser.home=${AppPaths.serverDir.path}",
            "-Dfile.encoding=UTF-8",
            "-Dterminal.jline=false",
            "-Dterminal.ansi=false",
            "-Djavax.net.ssl.trustStore=${AppPaths.trustStore.path}",
            "-Djavax.net.ssl.trustStorePassword=${TrustStore.PASSWORD}",
            "-Djavax.net.ssl.trustStoreType=JKS",
            "-Dpaper.disableChannelLimit=true",
            // Sin la espera de 30 segundos cuando Paper acomoda las carpetas del mundo
            "-Dpaper.disableMigrationDelay=true",
            // Evita el aviso "en_ is not a supported Floodgate language"
            "-Duser.language=en",
            "-Duser.country=US",
        )
        args += com.lalocf.cubehost.runtime.WebRtcNatives.jvmArgs()
        if (s.optimizedFlags) args += Tuning.jvmArgs(heapNow, Tuning.lightJava)
        else args += listOf("-Xms${minOf(512, heapNow)}M", "-Xmx${heapNow}M")
        s.extraJvmArgs.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { args += it }
        if (badFlags.isNotEmpty()) {
            args.removeAll { a -> a.startsWith("-XX:") && a.removePrefix("-XX:").trimStart('+', '-').substringBefore('=') in badFlags }
            if (badFlags.any { it.startsWith("G1") || it == "UseG1GC" }) {
                args.removeAll { it.startsWith("-XX:G1") || it == "-XX:+UseG1GC" }
                if (args.none { it.startsWith("-XX:+Use") && it.endsWith("GC") }) args += "-XX:+UseSerialGC"
            }
        }
        return args
    }

    private suspend fun launchProcess(ctx: Context) {
        lineNum.set(0); LogDoctor.clear(); stackLevel = null
        if (JavaRuntime.needsFix) {
            system("Este teléfono es de 32 bits y su Java tiene un fallo que no deja encender Paper. Se cambia por uno corregido (unos 110 MB, solo esta vez)…")
            bootStage.value = "Descargando Java corregido"
            try {
                JavaRuntime.install("openjdk-25") { p -> bootStage.value = p.stage + if (p.fraction >= 0) " ${(p.fraction * 100).toInt()} %" else "" }
            } catch (e: Exception) {
                throw IOException("no se pudo cambiar Java. Revisa tu internet y que tengas 500 MB libres. (${e.message})")
            }
            system("Java corregido listo")
        }
        val rt = JavaRuntime.info.value ?: throw IOException("Java no está instalado")
        val javaHome = File(rt.javaHome)
        AppPaths.tmpDir.mkdirs()
        if (!AppPaths.trustStore.exists()) TrustStore.build(AppPaths.trustStore)

        // Actualizaciones descargadas mientras el servidor corría
        val applied = UpdateRepository.applyPending()
        applied.forEach { system("Actualización aplicada: $it") }

        File(AppPaths.serverDir, "eula.txt").writeText("# Aceptado desde CubeHost\neula=true\n")
        PropertiesFile.writeDefaults("§aServidor de CubeHost", if (Tuning.lightJava) 5 else 10)
        Whitelist.openOnce()?.let { system(it) }
        bootStage.value = "Preparando archivos"; bootStuck.value = false
        brokenWorld = false
        com.lalocf.cubehost.tools.Automations.load()
        WorldGuard.beforeStart()?.let { system(it) }
        AndroidFixes.apply().forEach { system(it) }
        Tuning.apply().takeIf { it.isNotEmpty() }?.let { system("Optimizado para tu teléfono: ${it.joinToString()}") }
        val props = PropertiesFile()
        maxPlayers.value = props["max-players"]?.toIntOrNull() ?: 10
        // Proton VPN con puerto abierto: pedir el puerto y usarlo para Bedrock
        if (Settings.current.protonPf) {
            try {
                val (ip, port) = com.lalocf.cubehost.tools.ProtonPf.map()
                com.lalocf.cubehost.tools.ProtonPf.state.value = com.lalocf.cubehost.tools.PfState(ip, port, null, System.currentTimeMillis())
                if (port != Settings.current.bedrockPort) {
                    Settings.update { it.copy(bedrockPort = port) }
                    system("Proton VPN abrió el puerto $port: Bedrock usará $ip:$port")
                }
            } catch (e: Exception) {
                system("Proton VPN: no se pudo abrir puerto (${e.message}). ¿Está conectada la VPN de WireGuard con NAT-PMP?", LogLevel.WARN)
            }
        }
        // El puerto se pide antes: Geyser necesita saber la dirección al encender
        if (Settings.current.openPorts) {
            bootStage.value = "Abriendo el puerto del módem"
            val d = com.lalocf.cubehost.tools.Upnp.open()
            if (d == null) system("Puerto del módem: ${com.lalocf.cubehost.tools.Upnp.state.value.error}", LogLevel.WARN)
            else if (d.hidden) system("El módem abrió el puerto, pero tu compañía de internet no deja entrar desde fuera (${d.ip})", LogLevel.WARN)
            else system("Puerto abierto: tus amigos entran con ${d.ip}, puerto ${d.bedrock}")
            bootStage.value = "Preparando archivos"
        }
        if (Settings.current.bedrockOnline) {
            com.lalocf.cubehost.tools.OnlineAddress.beforeStart()?.let { system(it) }
        }
        com.lalocf.cubehost.tools.Skins.syncExtension()?.let { system(it) }
        com.lalocf.cubehost.tools.Skins.patchConfigs().takeIf { it.isNotEmpty() }?.let { system("Arreglo de skins ajustado: ${it.joinToString()}") }
        if (Settings.current.autoPatchGeyser) {
            GeyserConfig.patch(Settings.current.bedrockPort, Settings.current.bedrockOnline).forEach { system("Geyser ajustado: $it") }
        }
        // Bedrock 26.60+ necesita la librería WebRTC para Android
        if (GeyserConfig.geyserInstalled && !com.lalocf.cubehost.runtime.WebRtcNatives.installed) {
            system("Descargando la librería WebRTC para que Bedrock pueda entrar…")
            try {
                system(com.lalocf.cubehost.runtime.WebRtcNatives.ensure())
            } catch (e: Exception) {
                system("Aviso: ${e.message}", LogLevel.WARN)
            }
        }

        val args = JavaRuntime.filterFlags(javaHome, rt.launchMode, jvmArgs()) { system(it) } + listOf("-jar", AppPaths.paperJar.name, "--nogui")
        com.lalocf.cubehost.runtime.WebRtcNatives.best.let { f ->
            if (f != null) system("WebRTC para Bedrock: ${f.absolutePath} (${f.length() / 1024} KB)")
            else if (GeyserConfig.geyserInstalled) system("WebRTC para Bedrock: NO disponible, Bedrock 26.60+ no podrá entrar", LogLevel.WARN)
        }
        args.filter { it.startsWith("-Dlibdatachannel") || it.startsWith("-Djava.library.path") }.forEach { system("  $it") }
        val env = JavaRuntime.environment(javaHome)
        fun build(mode: String) = ProcessBuilder(JavaRuntime.command(javaHome, mode, args))
            .directory(AppPaths.serverDir)
            .redirectErrorStream(true)
            .also { it.environment().putAll(env) }

        system("Iniciando con Java ${rt.major} y $heapNow MB de RAM (modo ${com.lalocf.cubehost.core.PowerProfile.current.name})…")
        if (com.lalocf.cubehost.core.Device.availableMb < 350) system("Android tiene poca RAM libre (${com.lalocf.cubehost.core.Device.availableMb} MB). Cierra otras apps para que encienda más rápido.", LogLevel.WARN)
        val p = try {
            build(rt.launchMode).start()
        } catch (e: IOException) {
            if (rt.launchMode == "direct") build("linker").start() else throw e
        }
        process = p
        writer = BufferedWriter(OutputStreamWriter(p.outputStream, Charsets.UTF_8))
        userStop = false
        startedAt.value = System.currentTimeMillis()
        lastLineAt = System.currentTimeMillis()
        bootStage.value = "Abriendo Java"
        cooling.value = false
        players.value = emptyList()
        javaReady.value = false
        bedrockReady.value = false
        tps.value = null
        samples.value = emptyList()
        bedrockProblem.value = null
        onlineAddress.value = null
        onlineRegistered.value = false
        skinProblem.value = null
        stun.value = emptyList()
        emptySince = 0L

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
        scope.launch { watchBoot(p) }
        if (Settings.current.protonPf) com.lalocf.cubehost.tools.ProtonPf.startRenewing { process === p }
        if (Settings.current.openPorts) com.lalocf.cubehost.tools.Upnp.keep { process === p }
    }

    /**
     * Vigila el encendido. Si pasa mucho rato sin que la consola diga nada nuevo, es que se atoró (casi siempre por falta de
     * RAM): se apaga y se intenta una vez más con menos memoria. Así nunca se queda "Iniciando…" para siempre.
     */
    private suspend fun watchBoot(p: Process) {
        val slow = Tuning.lightJava
        val quietLimit = (if (slow) 8 else 4) * 60_000L
        val totalLimit = (if (slow) 25 else 12) * 60_000L
        while (process === p && state.value == ServerState.STARTING) {
            delay(5000)
            if (process !== p || state.value != ServerState.STARTING) break
            val now = System.currentTimeMillis()
            val quiet = now - lastLineAt
            val total = now - startedAt.value
            bootStuck.value = quiet > quietLimit / 2 || total > totalLimit * 2 / 3
            if (quiet > quietLimit || total > totalLimit) {
                bootFails++
                val again = bootFails < 2
                if (again) heapCut = (heapCut + 128).coerceAtMost(384)
                system(
                    "El encendido se atoró en \"${bootStage.value}\" (${quiet / 60_000} min sin avanzar). " +
                        if (again) "Se intenta otra vez con $heapNow MB de RAM…"
                        else "Ya no se intenta solo. Cierra otras apps, quita plugins pesados o usa el modo Fresco en Ajustes.",
                    LogLevel.ERROR,
                )
                // Java escribe en la consola qué estaba haciendo cada hilo: sirve para encontrar la causa
                pidOf(p)?.let { pid -> runCatching { Os.kill(pid, OsConstants.SIGQUIT) }; delay(2500) }
                userStop = true
                restarting.value = again
                p.destroyForcibly()
                while (process === p) delay(200)
                delay(600)
                bootStuck.value = false
                if (again) {
                    delay(2500); restarting.value = false; begin()
                } else {
                    state.value = ServerState.CRASHED
                    events.tryEmit(ServerEvent.Message("El servidor no pudo encender. Mira Consola → Problemas."))
                }
                return
            }
        }
        bootStuck.value = false
    }

    private val spawnRx = Regex("""Preparing spawn area: (\d+)%""")

    private fun trackBoot(line: String) {
        val l = line
        bootStage.value = when {
            spawnRx.containsMatchIn(l) -> "Preparando el mundo ${spawnRx.find(l)!!.groupValues[1]} %"
            l.contains("Downloading ") -> "Descargando archivos de Minecraft"
            l.contains("Applying patches") || l.contains("Unpacking") -> "Preparando Paper (solo la primera vez)"
            l.contains("Remapping") || l.contains("remapped") -> "Adaptando plugins (solo la primera vez)"
            l.contains("Starting org.bukkit") || l.contains("Bootstrap") || l.contains("Loading libraries") -> "Abriendo Paper"
            l.contains("Initializing plugins") || l.contains("Initialized ") -> "Buscando plugins"
            l.contains("Loading server plugin") -> "Cargando " + l.substringAfter("plugin ").substringBefore(" v")
            l.contains("Enabling ") -> "Encendiendo " + l.substringAfter("Enabling ").substringBefore(" v")
            l.contains("Preparing level") -> "Abriendo el mundo"
            l.contains("Preparing start region") || l.contains("Selecting spawn") || l.contains("Selecting global") -> "Preparando el mundo"
            l.contains("Starting minecraft server") -> "Encendiendo Minecraft"
            l.contains("Starting Geyser") || l.contains("Loading Geyser") -> "Encendiendo Geyser"
            else -> bootStage.value
        }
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
        // Desde Minecraft 26.3 los mensajes del juego (entradas, salidas, respuestas) traen "System chat: " adelante
        val line = rawLine.replace(ansi, "").replaceFirst("]: System chat: ", "]: ").trimEnd()
        if (line.isEmpty()) return
        lastLineAt = System.currentTimeMillis()
        if (state.value == ServerState.STARTING) trackBoot(line)
        if (line.contains("world gen settings file for dimension")) brokenWorld = true
        val lvl = levelRx.find(line)?.groupValues?.get(1)
        // Las líneas de un error largo ("at com.…", "Caused by: …") no traen nivel: siguen siendo del mismo error
        if (lvl != null) stackLevel = if (lvl == "WARN") LogLevel.WARN else if (lvl == "ERROR" || lvl == "FATAL") LogLevel.ERROR else null
        val level = when {
            lvl == null && stackLevel != null && LogDoctor.isTrace(line) -> stackLevel!!
            lvl == "WARN" -> LogLevel.WARN
            lvl == "ERROR" || lvl == "FATAL" -> LogLevel.ERROR
            line.contains("[Geyser", true) || line.contains("[floodgate", true) -> LogLevel.BEDROCK
            else -> LogLevel.INFO
        }
        // Lo que la app pregunta por su cuenta (vida, plugins…) no llena la consola
        if (synchronized(muted) { muted.none { it(line) } }) {
            val entry = LogLine(ids.incrementAndGet(), line, level, lineNum.incrementAndGet())
            pending += entry
            LogDoctor.feed(entry)
        }

        if (state.value == ServerState.STARTING && line.contains("Done (") && line.contains("help")) {
            state.value = ServerState.RUNNING
            javaReady.value = true
            bootFails = 0
            bootStage.value = ""
            scope.launch { WorldGuard.finished() }
            com.lalocf.cubehost.tools.Automations.online()
        }
        if (line.contains("Started Geyser on") || line.contains("Built-in signaling started")) bedrockReady.value = true
        if (line.contains("NetherNet will not start") || line.contains("Built-in signaling could not start")) {
            bedrockProblem.value = line.substringAfter("]: ").substringAfter("] ").take(400)
        }
        // Si Geyser no acepta la dirección de internet, Bedrock no enciende: se quita
        if (line.contains("Advertised address") && Settings.current.doorLine.isNotEmpty()) {
            YamlPatch.set(GeyserConfig.file, "bedrock.signaling.advertise-addresses", "[]")
            Settings.update { it.copy(doorLine = "", openPorts = false) }
            com.lalocf.cubehost.tools.Upnp.close()
            system("Geyser no aceptó la dirección que dio tu módem. Se quitó: reinicia el servidor y usa otra forma de jugar.", LogLevel.ERROR)
        }
        stunRx.find(line)?.let { m ->
            val sm = StunMapping(m.groupValues[1], m.groupValues[2], m.groupValues[3].toIntOrNull() ?: 0)
            stun.value = stun.value.filter { it.server != sm.server } + sm
        }
        if (line.contains("not whitelisted")) {
            val k = geyserWlRx.find(line)?.let { WhitelistKick(it.groupValues[1].removePrefix("."), true) }
                ?: javaWlRx.find(line)?.let { WhitelistKick(it.groupValues[1], false) }
            if (k != null) {
                whitelistKick.value = k
                val now = System.currentTimeMillis()
                if (now - lastWhitelistEvent > 3000) {
                    lastWhitelistEvent = now
                    events.tryEmit(ServerEvent.WhitelistBlocked(k))
                }
            }
        }
        if (line.contains("Registered with the external signaling service")) {
            onlineRegistered.value = true
            bedrockReady.value = true
            joinAtRx.find(line)?.let {
                val addr = it.groupValues[1].trimEnd('.', ',')
                onlineAddress.value = addr
                val inst = Regex("""\(instance ([^)]+)\)""").find(line)?.groupValues?.get(1)
                scope.launch { com.lalocf.cubehost.tools.OnlineAddress.onRegistered(addr, inst) }
            }
        }
        com.lalocf.cubehost.tools.XboxBroadcast.onLine(line)
        if (com.lalocf.cubehost.tools.Skins.isSkinProblem(line)) {
            skinProblem.value = line.substringAfter("]: ").take(300)
        }
        versionRx.find(line)?.let { versionLine.value = it.groupValues[1] }

        loginRx.find(line)?.let { m ->
            val name = m.groupValues[1]
            players.value = players.value.filter { it.name != name } + OnlinePlayer(name, System.currentTimeMillis(), m.groupValues[2])
        }
        joinRx.find(line)?.let { m ->
            val name = m.groupValues[1]
            if (players.value.none { it.name == name }) players.value = players.value + OnlinePlayer(name, System.currentTimeMillis(), null)
            events.tryEmit(ServerEvent.PlayerJoined(name))
            PlayerAlerts.joined(name)
            Visits.joined(name)
            com.lalocf.cubehost.tools.Automations.joined(name)
            if (Settings.current.skinFixOnJoin && name.startsWith(".") &&
                (com.lalocf.cubehost.tools.Skins.bedrockFixInstalled || com.lalocf.cubehost.tools.Skins.skinsRestorerInstalled)
            ) {
                scope.launch {
                    // Al cambiar de skin, la API de GeyserMC tarda en tener la nueva: se pide varias veces
                    for (wait in listOf(8000L, 30_000L, 90_000L)) {
                        delay(if (wait == 8000L) wait else wait - 8000L)
                        players.value.firstOrNull { it.name == name }?.let { com.lalocf.cubehost.tools.Skins.refresh(it, quiet = true) } ?: break
                    }
                }
            }
        }
        leftRx.find(line)?.let { m ->
            players.value = players.value.filter { it.name != m.groupValues[1] }
            events.tryEmit(ServerEvent.PlayerLeft(m.groupValues[1]))
            PlayerAlerts.left(m.groupValues[1])
            Visits.left(m.groupValues[1])
        }
        tpsRx.find(line)?.let { m -> tps.value = m.groupValues[1].toFloatOrNull() }

        synchronized(lineListeners) { lineListeners.toList() }.forEach { it(line) }
    }

    /** Manda comandos y devuelve lo que el servidor respondió en [ms] milisegundos (sin la hora ni el nivel). */
    suspend fun sendAndCapture(commands: List<String>, ms: Long = 1200): List<String> {
        if (remote) return com.lalocf.cubehost.remote.RemoteClient.command(commands, ms, minOf(ms, 450), true)
        val got = java.util.Collections.synchronizedList(ArrayList<String>())
        val l: (String) -> Unit = { got += clean(it) }
        synchronized(lineListeners) { lineListeners += l }
        try {
            commands.forEach { send(it) }
            delay(ms)
        } finally {
            synchronized(lineListeners) { lineListeners -= l }
        }
        return got.toList().filter { it.isNotBlank() }
    }

    /**
     * Manda un comando y espera hasta que el servidor termine de contestar: cuando sale una línea que cumple [done] y ya
     * pasó [quietMs] sin más líneas, o al llegar a [timeoutMs]. Sirve para plugins que contestan tarde (CoreProtect).
     */
    suspend fun sendAndAwait(command: String, timeoutMs: Long = 20_000, quietMs: Long = 700, echo: Boolean = true, done: (String) -> Boolean): List<String> {
        if (remote) return com.lalocf.cubehost.remote.RemoteClient.command(listOf(command), timeoutMs, quietMs, echo)
        val got = java.util.Collections.synchronizedList(ArrayList<String>())
        var last = System.currentTimeMillis()
        var finished = false
        val l: (String) -> Unit = {
            got += clean(it); last = System.currentTimeMillis()
            if (done(it)) finished = true
        }
        synchronized(lineListeners) { lineListeners += l }
        if (!echo) synchronized(muted) { muted += done }
        try {
            send(command, echo)
            val end = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < end) {
                delay(100)
                if (finished && System.currentTimeMillis() - last > quietMs) break
            }
        } finally {
            if (!echo) synchronized(muted) { muted -= done }
            synchronized(lineListeners) { lineListeners -= l }
        }
        return got.toList().filter { it.isNotBlank() }
    }

    private val prefixRx = Regex("""^\[[^\]]*]\s*(\[[^\]]*]:?\s*)?""")
    private val colorRx = Regex("§.")
    private fun clean(s: String) = s.replace(prefixRx, "").removePrefix(": ").replace(colorRx, "").trim()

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
        Visits.closed()
        players.value = emptyList()
        javaReady.value = false
        bedrockReady.value = false
        tps.value = null
        val diedStarting = state.value == ServerState.STARTING
        cooling.value = false
        system("El servidor se cerró (código $code)", if (code == 0 || wasUser) LogLevel.SYSTEM else LogLevel.ERROR)
        // Cuando Paper no puede abrir el mundo se cierra "bien" (código 0), pero no encendió
        val crashed = !wasUser && (code != 0 || diedStarting)
        state.value = if (crashed) ServerState.CRASHED else ServerState.STOPPED
        if ((code == 137 || code == 9) && !wasUser) {
            events.tryEmit(ServerEvent.Killed(code))
            // Android lo cerró, casi siempre por falta de RAM: la próxima vez pide menos
            if (Settings.current.autoRam && heapCut < 384 && heapNow > 512) {
                heapCut += 128
                system("Android cerró el servidor. La próxima vez usará $heapNow MB de RAM para dejarle espacio.", LogLevel.WARN)
            }
        }

        // El mundo quedó a medias en un encendido anterior: se repara y se enciende otra vez
        if (crashed && brokenWorld && !repaired) {
            repaired = true
            scope.launch(Dispatchers.IO) { val m = runCatching { WorldGuard.repair() }.getOrElse { "No se pudo reparar el mundo: ${it.message}" }; delay(1500); begin(); delay(500); system(m, LogLevel.WARN); events.tryEmit(ServerEvent.Message("Se reparó el mundo y se enciende otra vez")) }
            return
        }

        // Java no conoce una opción: se quita sola y se vuelve a intentar
        if (crashed) {
            val bad = logs.value.takeLast(30).firstNotNullOfOrNull { Regex("""Unrecognized VM option '([^']+)'""").find(it.text)?.groupValues?.get(1) }
            if (bad != null && badFlags.add(bad.substringBefore('=').trimStart('+', '-'))) {
                system("Java de este teléfono no tiene la opción $bad: se quita y se intenta de nuevo…")
                scope.launch { delay(1500); begin() }
                return
            }
        }

        // Si ni siquiera alcanzó a encender, repetir sin parar solo calienta el teléfono: dos intentos y ya
        if (crashed && diedStarting && ++bootFails >= 2) {
            system("No pudo encender $bootFails veces seguidas, así que ya no se intenta solo. Mira la pestaña Problemas de la consola.", LogLevel.ERROR)
            return
        }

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
                    begin()
                }
            } else {
                system("Se cerró varias veces seguidas; no se reiniciará solo. Revisa la consola.", LogLevel.ERROR)
            }
        }
    }

    fun send(command: String, echo: Boolean = true) {
        val cmd = command.trim().removePrefix("/")
        if (cmd.isEmpty()) return
        if (remote) { scope.launch { com.lalocf.cubehost.remote.RemoteClient.command(listOf(cmd), 1200, 300, echo) }; return }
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
        if (remote) { com.lalocf.cubehost.remote.RemoteClient.order("apa", "Guardando y apagando…"); return }
        val p = process ?: run {
            if (state.value == ServerState.CRASHED) state.value = ServerState.STOPPED
            return
        }
        if (state.value == ServerState.STOPPING) return
        userStop = true
        // Si apenas está encendiendo no hay nada que guardar: se cierra rápido
        val grace = if (state.value == ServerState.STARTING) 6_000L else 60_000L
        state.value = ServerState.STOPPING
        send("stop", echo = false)
        system("Guardando mundos y deteniendo…")
        scope.launch(Dispatchers.IO) {
            delay(grace)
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
        if (remote) { com.lalocf.cubehost.remote.RemoteClient.order("rei", "Reiniciando…"); return }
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
        var lastDuck = 0L
        var lastHeat = 0L
        var lastBackup = System.currentTimeMillis()
        while (process === p) {
            val nowMs = System.currentTimeMillis()
            // Nombre personalizado (DuckDNS): mantener la IP al día
            val st = Settings.current
            if (st.duckDomain.isNotBlank() && st.duckToken.isNotBlank() && nowMs - lastDuck > 10 * 60_000) {
                lastDuck = nowMs
                val r = com.lalocf.cubehost.tools.NetTools.updateDuckDns(st.duckDomain, st.duckToken, st.duckUseLan)
                if (!r.first) system("Nombre personalizado: ${r.second}", LogLevel.WARN)
            }
            // Cuidar la temperatura: con mucho calor el juego va un poco más lento hasta que se enfríe
            if (st.heatGuard && state.value == ServerState.RUNNING && nowMs - lastHeat > 20_000 && com.lalocf.cubehost.tools.Mc.hasTick) {
                lastHeat = nowMs
                val t = com.lalocf.cubehost.tools.Notices.batteryTemp(App.ctx) ?: 0f
                if (!cooling.value && t >= 45f) {
                    cooling.value = true
                    send("tick rate 14", echo = false)
                    system("El teléfono está a ${t.toInt()} °C: el juego va un poco más lento hasta que se enfríe.", LogLevel.WARN)
                } else if (cooling.value && t <= 41f) {
                    cooling.value = false
                    send("tick rate 20", echo = false)
                    system("Ya se enfrió (${t.toInt()} °C): velocidad normal otra vez.")
                }
            }
            // Apagado automático si nadie juega
            if (st.autoStopIdleMin > 0 && state.value == ServerState.RUNNING) {
                if (players.value.isEmpty()) {
                    if (emptySince == 0L) emptySince = nowMs
                    else if (nowMs - emptySince > st.autoStopIdleMin * 60_000L) {
                        system("Nadie jugó en ${st.autoStopIdleMin} min: apagando para ahorrar batería")
                        emptySince = 0L
                        stop()
                    }
                } else emptySince = 0L
            }
            com.lalocf.cubehost.tools.Automations.tick()
            // Respaldos automáticos
            if (st.autoBackupHours > 0 && state.value == ServerState.RUNNING && nowMs - lastBackup > st.autoBackupHours * 3600_000L) {
                lastBackup = nowMs
                try {
                    val worlds = com.lalocf.cubehost.tools.Backups.worlds().map { it.name }
                    if (worlds.isNotEmpty()) {
                        com.lalocf.cubehost.tools.Backups.create(worlds, "automatico")
                        com.lalocf.cubehost.tools.Backups.prune(keep = st.backupKeep.takeIf { it > 0 } ?: 1000)
                        system("Respaldo automático creado")
                    }
                } catch (e: Exception) {
                    system("Respaldo automático falló: ${e.message}", LogLevel.WARN)
                }
            }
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
        if (state.value == ServerState.RUNNING && !remote) send("tps", echo = false)
    }

    suspend fun saveAllAndWait(): Boolean = withContext(Dispatchers.IO) {
        if (state.value != ServerState.RUNNING || remote) return@withContext false
        send("save-all flush", echo = false)
        awaitLine(20_000) { it.contains("Saved the game") || it.contains("saved", true) && it.contains("world", true) }
    }
}
