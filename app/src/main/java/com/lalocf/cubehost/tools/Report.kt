package com.lalocf.cubehost.tools

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.lalocf.cubehost.BuildConfig
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Device
import com.lalocf.cubehost.core.PowerProfile
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.server.IssueLevel
import com.lalocf.cubehost.server.LogDoctor
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.updates.InstalledState
import java.io.File

/** Un solo texto con todo lo necesario para encontrar una falla. */
object Report {
    fun text(): String = buildString {
        val p = PropertiesFile()
        appendLine("CubeHost ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) para Android")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${Device.summary}")
        appendLine("Modo ${PowerProfile.current.name} · RAM ${ServerManager.heapNow} MB · libres ${Device.availableMb} MB · disco ${AppPaths.root.usableSpace / 1_048_576} MB")
        appendLine("Java: ${JavaRuntime.info.value?.let { "${it.pkg} ${it.version}" } ?: "no instalado"} · Paper: ${InstalledState.paper.value?.versionLabel ?: "no instalado"}")
        appendLine("Estado: ${ServerManager.state.value.label} ${ServerManager.bootStage.value} · mundo ${Content.levelName} · visión ${p["view-distance"]} · opciones extra: ${Settings.current.extraJvmArgs.ifBlank { "ninguna" }}")
        appendLine("\n== Plugins"); AppPaths.pluginsDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach { appendLine("${it.name} (${it.length() / 1024} KB)") }
        appendLine("\n== Problemas"); LogDoctor.issues.value.filter { it.level != IssueLevel.NOTE }.forEach { appendLine("[${it.level.label}] ${it.title} (línea ${it.line})\n${it.text}\n${it.detail.take(12).joinToString("\n")}") }
        File(AppPaths.serverDir, "crash-reports").listFiles()?.maxByOrNull { it.name }?.let { appendLine("\n== ${it.name}"); appendLine(it.readText().take(20_000)) }
        appendLine("\n== Consola"); ServerManager.logs.value.filter { !it.text.startsWith("\tat ") }.takeLast(400).forEach { appendLine("${it.num} ${it.text}") }
    }

    fun share(ctx: Context) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
        runCatching {
            val f = File(File(ctx.cacheDir, "compartir").apply { mkdirs() }, "informe-cubehost.txt").apply { writeText(text()) }
            i.putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure { i.putExtra(Intent.EXTRA_TEXT, text().takeLast(90_000)) }
        ctx.startActivity(Intent.createChooser(i, "Compartir informe").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
