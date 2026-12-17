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
    val installedState get() = File(root, "installed.json")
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
)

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
        )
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
            .apply()
    }
}

/** Mensajes cortos para mostrar en la parte de abajo de la pantalla. */
object UiBus {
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

    fun date(time: Long): String = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("es", "MX")).format(Date(time))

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
