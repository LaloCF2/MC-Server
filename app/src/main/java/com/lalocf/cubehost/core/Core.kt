package com.lalocf.cubehost.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Todas las rutas de la app. Todo vive en la carpeta privada (files/). */
object AppPaths {
    lateinit var root: File
        private set

    fun init(ctx: Context) {
        root = ctx.filesDir
        listOf(serverDir, pluginsDir, pendingDir, backupsDir, downloadsDir, tmpDir).forEach { it.mkdirs() }
    }

    val runtimeDir get() = File(root, "runtime")
    val runtimeInfo get() = File(root, "runtime.json")
    val serverDir get() = File(root, "server")
    val pluginsDir get() = File(serverDir, "plugins")
    val paperJar get() = File(serverDir, "paper.jar")
    val pendingDir get() = File(root, "pending")
    val backupsDir get() = File(root, "backups")
    val downloadsDir get() = File(root, "dl")
    val tmpDir get() = File(root, "tmp")
    val trustStore get() = File(root, "cacerts.jks")
    val nativesDir get() = File(root, "natives")
    val installedState get() = File(root, "installed.json")
    /** Programitas que el servidor espera encontrar en el sistema. */
    val binDir get() = File(root, "bin")
}

data class AppSettings(
    val setupDone: Boolean = false,
    val eulaAccepted: Boolean = false,
    val ramMb: Int = 2048,
    val javaPackage: String = "openjdk-25",
    val mcVersion: String = "",
    val allowExperimental: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val autoDownloadUpdates: Boolean = true,
    val backupBeforeUpgrade: Boolean = true,
    val autoRestart: Boolean = true,
    val accent: Int = 0,
    val keepScreenOn: Boolean = false,
    val optimizedFlags: Boolean = true,
    val extraJvmArgs: String = "",
    val bedrockPort: Int = 19132,
    val autoPatchGeyser: Boolean = true,
    val consoleFontSize: Int = 12,
    val lastUpdateCheck: Long = 0L,
    val themeMode: Int = 0, // 0 = sistema, 1 = oscuro, 2 = claro
    val bedrockOnline: Boolean = false,
    val duckDomain: String = "",
    val duckToken: String = "",
    val duckUseLan: Boolean = true,
    val autoBackupHours: Int = 0,
    /** Cuántos respaldos guardar como máximo (0 = todos). */
    val backupKeep: Int = 10,
    val autoStartOnOpen: Boolean = false,
    val startOnBoot: Boolean = false,
    val autoStopIdleMin: Int = 0,
    val notifyPlayers: Boolean = true,
    val reduceMotion: Boolean = false,
    val protonPf: Boolean = false,
    /** Pedirle al módem que abra los puertos (UPnP). */
    val openPorts: Boolean = false,
    val doorLine: String = "",
    val nxsLockedId: String = "",
    val nxsLockedAddress: String = "",
    val nxsCountry: String = "",
    val nxsToken: String = "",
    val skinFixOnJoin: Boolean = true,
    /** all = reenviar todas las skins de Bedrock tal cual (con accesorios), persona = solo las del Creador, off = como Geyser. */
    val skinRelay: String = "all",
    val converterMaps: Boolean = true,
    /** true = la app elige la RAM según el teléfono; false = la que puso el usuario. */
    val autoRam: Boolean = true,
    val powerMode: PowerMode = PowerMode.AUTO,
    /** Con mucho calor el servidor baja el ritmo hasta que el teléfono se enfríe. */
    val heatGuard: Boolean = true,
    /** Sin jugadores el mundo se queda en pausa. Apagado de fábrica: vacío casi no gasta y algunos plugins prefieren que siga. */
    val pauseEmpty: Boolean = false,
    /** Ya se le preguntó una vez por la batería al encender. */
    val batteryAsked: Boolean = false,
    /** Mezcla de cosas que ya se ajustaron en este teléfono al actualizar la app. */
    val tuned: Int = 0,
) {
    /** La RAM que de verdad se le da al servidor. */
    val heapMb: Int get() = if (autoRam) Device.recommendedRam else ramMb.coerceIn(Device.minRam, Device.maxRam)
}

object Settings {
    private lateinit var sp: SharedPreferences
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val d = AppSettings()
        _state.value = AppSettings(
            setupDone = sp.getBoolean("setupDone", d.setupDone),
            eulaAccepted = sp.getBoolean("eulaAccepted", d.eulaAccepted),
            ramMb = sp.getInt("ramMb", d.ramMb),
            javaPackage = sp.getString("javaPackage", d.javaPackage) ?: d.javaPackage,
            mcVersion = sp.getString("mcVersion", d.mcVersion) ?: d.mcVersion,
            allowExperimental = sp.getBoolean("allowExperimental", d.allowExperimental),
            autoCheckUpdates = sp.getBoolean("autoCheckUpdates", d.autoCheckUpdates),
            autoDownloadUpdates = sp.getBoolean("autoDownloadUpdates", d.autoDownloadUpdates),
            backupBeforeUpgrade = sp.getBoolean("backupBeforeUpgrade", d.backupBeforeUpgrade),
            autoRestart = sp.getBoolean("autoRestart", d.autoRestart),
            accent = sp.getInt("accent", d.accent),
            keepScreenOn = sp.getBoolean("keepScreenOn", d.keepScreenOn),
            optimizedFlags = sp.getBoolean("optimizedFlags", d.optimizedFlags),
            extraJvmArgs = sp.getString("extraJvmArgs", d.extraJvmArgs) ?: "",
            bedrockPort = sp.getInt("bedrockPort", d.bedrockPort),
            autoPatchGeyser = sp.getBoolean("autoPatchGeyser", d.autoPatchGeyser),
            consoleFontSize = sp.getInt("consoleFontSize", d.consoleFontSize),
            lastUpdateCheck = sp.getLong("lastUpdateCheck", d.lastUpdateCheck),
            themeMode = sp.getInt("themeMode", d.themeMode),
            bedrockOnline = sp.getBoolean("bedrockOnline", d.bedrockOnline),
            duckDomain = sp.getString("duckDomain", d.duckDomain) ?: "",
            duckToken = sp.getString("duckToken", d.duckToken) ?: "",
            duckUseLan = sp.getBoolean("duckUseLan", d.duckUseLan),
            autoBackupHours = sp.getInt("autoBackupHours", d.autoBackupHours),
            backupKeep = sp.getInt("backupKeep", d.backupKeep),
            autoStartOnOpen = sp.getBoolean("autoStartOnOpen", d.autoStartOnOpen),
            startOnBoot = sp.getBoolean("startOnBoot", d.startOnBoot),
            autoStopIdleMin = sp.getInt("autoStopIdleMin", d.autoStopIdleMin),
            notifyPlayers = sp.getBoolean("notifyPlayers", d.notifyPlayers),
            reduceMotion = sp.getBoolean("reduceMotion", d.reduceMotion),
            protonPf = sp.getBoolean("protonPf", d.protonPf),
            openPorts = sp.getBoolean("openPorts", d.openPorts),
            doorLine = sp.getString("doorLine", d.doorLine) ?: "",
            nxsLockedId = sp.getString("nxsLockedId", "") ?: "",
            nxsLockedAddress = sp.getString("nxsLockedAddress", "") ?: "",
            nxsCountry = sp.getString("nxsCountry", "") ?: "",
            nxsToken = sp.getString("nxsToken", "") ?: "",
            skinFixOnJoin = sp.getBoolean("skinFixOnJoin", d.skinFixOnJoin),
            skinRelay = sp.getString("skinRelay", d.skinRelay) ?: d.skinRelay,
            converterMaps = sp.getBoolean("converterMaps", d.converterMaps),
            autoRam = sp.getBoolean("autoRam", d.autoRam),
            powerMode = runCatching { PowerMode.valueOf(sp.getString("powerMode", "") ?: "") }.getOrDefault(d.powerMode),
            heatGuard = sp.getBoolean("heatGuard", d.heatGuard),
            pauseEmpty = sp.getBoolean("pauseEmpty", d.pauseEmpty),
            batteryAsked = sp.getBoolean("batteryAsked", d.batteryAsked),
            tuned = sp.getInt("tuned", d.tuned),
        )
        // Una sola vez: en teléfonos de entrada el fondo se queda quieto para dejarle fuerza al servidor.
        // Si el usuario ya había puesto otra cantidad de RAM en un teléfono con memoria de sobra, se respeta.
        if (_state.value.tuned < 1) update {
            it.copy(
                tuned = 1,
                reduceMotion = it.reduceMotion || Device.tier == Tier.LOW,
                autoRam = !it.setupDone || Device.tier == Tier.LOW || it.ramMb == Device.recommendedRam,
            )
        }
    }

    @Synchronized
    fun update(block: (AppSettings) -> AppSettings) {
        val n = block(_state.value)
        _state.value = n
        sp.edit()
            .putBoolean("setupDone", n.setupDone)
            .putBoolean("eulaAccepted", n.eulaAccepted)
            .putInt("ramMb", n.ramMb)
            .putString("javaPackage", n.javaPackage)
            .putString("mcVersion", n.mcVersion)
            .putBoolean("allowExperimental", n.allowExperimental)
            .putBoolean("autoCheckUpdates", n.autoCheckUpdates)
            .putBoolean("autoDownloadUpdates", n.autoDownloadUpdates)
            .putBoolean("backupBeforeUpgrade", n.backupBeforeUpgrade)
            .putBoolean("autoRestart", n.autoRestart)
            .putInt("accent", n.accent)
            .putBoolean("keepScreenOn", n.keepScreenOn)
            .putBoolean("optimizedFlags", n.optimizedFlags)
            .putString("extraJvmArgs", n.extraJvmArgs)
            .putInt("bedrockPort", n.bedrockPort)
            .putBoolean("autoPatchGeyser", n.autoPatchGeyser)
            .putInt("consoleFontSize", n.consoleFontSize)
            .putLong("lastUpdateCheck", n.lastUpdateCheck)
            .putInt("themeMode", n.themeMode)
            .putBoolean("bedrockOnline", n.bedrockOnline)
            .putString("duckDomain", n.duckDomain)
            .putString("duckToken", n.duckToken)
            .putBoolean("duckUseLan", n.duckUseLan)
            .putInt("autoBackupHours", n.autoBackupHours)
            .putInt("backupKeep", n.backupKeep)
            .putBoolean("autoStartOnOpen", n.autoStartOnOpen)
            .putBoolean("startOnBoot", n.startOnBoot)
            .putInt("autoStopIdleMin", n.autoStopIdleMin)
            .putBoolean("notifyPlayers", n.notifyPlayers)
            .putBoolean("reduceMotion", n.reduceMotion)
            .putString("nxsLockedId", n.nxsLockedId)
            .putString("nxsLockedAddress", n.nxsLockedAddress)
            .putString("nxsCountry", n.nxsCountry)
            .putString("nxsToken", n.nxsToken)
            .putBoolean("skinFixOnJoin", n.skinFixOnJoin)
            .putString("skinRelay", n.skinRelay)
            .putBoolean("converterMaps", n.converterMaps)
            .putBoolean("protonPf", n.protonPf)
            .putBoolean("openPorts", n.openPorts)
            .putString("doorLine", n.doorLine)
            .putBoolean("autoRam", n.autoRam)
            .putString("powerMode", n.powerMode.name)
            .putBoolean("heatGuard", n.heatGuard)
            .putBoolean("pauseEmpty", n.pauseEmpty)
            .putBoolean("batteryAsked", n.batteryAsked)
            .putInt("tuned", n.tuned)
            .apply()
    }
}

/** Mensajes cortos para mostrar en la parte de abajo de la pantalla. */
/** Corrutinas que no se cancelan al cambiar de pantalla (descargas, respaldos, actualizaciones). */
val AppScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

object UiBus {
    /** Sube cada vez que la app vuelve al frente, para volver a revisar permisos y batería. */
    val resumeTick = MutableStateFlow(0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    fun toast(msg: String) {
        messages.tryEmit(msg)
    }
}

object Fmt {
    fun bytes(b: Long): String {
        if (b < 1024) return "$b B"
        val kb = b / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%dh %02dm", h, m)
        else String.format(Locale.US, "%02d:%02d", m, sec)
    }

    fun ago(time: Long): String {
        if (time <= 0) return "nunca"
        val d = (System.currentTimeMillis() - time) / 1000
        return when {
            d < 60 -> "hace un momento"
            d < 3600 -> "hace ${d / 60} min"
            d < 86400 -> "hace ${d / 3600} h"
            else -> "hace ${d / 86400} días"
        }
    }

    /** Fecha con hora de 12 horas, por ejemplo "18 dic 2026, 7:32 p. m.". */
    fun date(time: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", Locale("es", "MX")).format(Date(time))

    /** Minutos desde la medianoche en hora de 12 horas. */
    fun clock(min: Int) = String.format(Locale.US, "%d:%02d %s", (min / 60 + 11) % 12 + 1, min % 60, if (min < 720) "a. m." else "p. m.")

    fun time12(time: Long): String = SimpleDateFormat("h:mm a", Locale("es", "MX")).format(Date(time))

    fun dirSize(f: File): Long = if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0L)
}

/** Compara versiones tipo 26.2.1, 1.21.11, 26.1-pre2. */
object VersionCmp : Comparator<String> {
    private fun parts(v: String): Pair<List<Int>, String> {
        val main = v.substringBefore('-')
        val tag = if (v.contains('-')) v.substringAfter('-') else ""
        return main.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 } to tag
    }

    override fun compare(a: String, b: String): Int {
        val (pa, ta) = parts(a)
        val (pb, tb) = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        // Sin etiqueta (estable) es mayor que pre/rc
        if (ta.isEmpty() && tb.isNotEmpty()) return 1
        if (ta.isNotEmpty() && tb.isEmpty()) return -1
        return ta.compareTo(tb)
    }

    fun isRelease(v: String) = !v.contains('-') && !v.contains("pre", true) && !v.contains("rc", true) && !v.contains("snapshot", true)
}
