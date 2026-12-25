package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.TrustStore
import com.lalocf.cubehost.server.PropertiesFile
import com.lalocf.cubehost.updates.Catalog
import com.lalocf.cubehost.updates.PaperSource
import com.lalocf.cubehost.updates.TaskState
import com.lalocf.cubehost.updates.UpdateKind
import com.lalocf.cubehost.updates.UpdateRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

enum class StepStatus { WAITING, RUNNING, DONE, FAILED, SKIPPED }

data class SetupStep(
    val id: String,
    val title: String,
    val status: StepStatus = StepStatus.WAITING,
    val detail: String = "",
    val progress: Float = -1f,
)

data class SetupChoices(
    val motd: String,
    val mcVersion: String?,        // null = la más nueva
    val ramMb: Int,
    val maxPlayers: Int,
    val plugins: Set<String>,      // ids del catálogo
    val javaPackage: String,
)

/** Hace toda la instalación inicial paso a paso. */
object Installer {
    val steps = MutableStateFlow<List<SetupStep>>(emptyList())
    val running = MutableStateFlow(false)

    private fun upd(id: String, f: (SetupStep) -> SetupStep) {
        steps.value = steps.value.map { if (it.id == id) f(it) else it }
    }

    fun plan(c: SetupChoices) {
        val list = mutableListOf(
            SetupStep("certs", "Certificados de seguridad"),
            SetupStep("java", "Java para Android (${c.javaPackage})"),
            SetupStep("paper", "Servidor Paper ${c.mcVersion ?: "(última versión)"}"),
        )
        Catalog.core.filter { it.id in c.plugins }.forEach { list += SetupStep(it.id, it.name) }
        if ("geyser" in c.plugins) list += SetupStep("webrtc", "WebRTC para Bedrock (NetherNet)")
        list += SetupStep("config", "Configuración inicial")
        steps.value = list
    }

    /** Devuelve true si todo salió bien. Los pasos ya terminados no se repiten al reintentar. */
    suspend fun run(c: SetupChoices): Boolean = withContext(Dispatchers.IO) {
        if (running.value) return@withContext false
        running.value = true
        try {
            Settings.update { it.copy(ramMb = c.ramMb, autoRam = c.ramMb == com.lalocf.cubehost.core.Device.recommendedRam, javaPackage = c.javaPackage, mcVersion = c.mcVersion ?: "") }
            for (step in steps.value.toList()) {
                if (step.status == StepStatus.DONE || step.status == StepStatus.SKIPPED) continue
                upd(step.id) { it.copy(status = StepStatus.RUNNING, detail = "", progress = -1f) }
                try {
                    val skipped = runStep(step.id, c)
                    upd(step.id) { it.copy(status = if (skipped) StepStatus.SKIPPED else StepStatus.DONE, progress = 1f) }
                } catch (e: Exception) {
                    upd(step.id) { it.copy(status = StepStatus.FAILED, detail = e.message ?: "Error") }
                    return@withContext false
                }
            }
            Settings.update { it.copy(setupDone = true) }
            true
        } finally {
            running.value = false
        }
    }

    /** Devuelve true si el paso se saltó (no es grave). */
    private suspend fun runStep(id: String, c: SetupChoices): Boolean {
        when (id) {
            "webrtc" -> {
                return try {
                    val msg = com.lalocf.cubehost.runtime.WebRtcNatives.ensure { f -> upd(id) { it.copy(progress = f) } }
                    upd(id) { it.copy(detail = msg) }
                    false
                } catch (e: Exception) {
                    upd(id) { it.copy(detail = "Se descargará después: ${e.message}") }
                    true
                }
            }
            "certs" -> {
                val n = TrustStore.build(AppPaths.trustStore)
                upd(id) { it.copy(detail = "$n certificados de Android") }
            }
            "java" -> {
                val current = JavaRuntime.info.value
                if (current != null && current.pkg == c.javaPackage) {
                    upd(id) { it.copy(detail = "Ya instalado (${current.version})") }
                    return false
                }
                JavaRuntime.install(c.javaPackage) { p ->
                    upd(id) { it.copy(detail = if (p.detail.isNotEmpty()) "${p.stage}: ${p.detail}" else p.stage, progress = p.fraction) }
                }
            }
            "paper" -> {
                upd(id) { it.copy(detail = "Buscando el build más reciente…") }
                val s = Settings.current
                val r = if (c.mcVersion != null) PaperSource.latestFor(c.mcVersion, true)
                    ?: throw IOException("No hay builds de Paper para ${c.mcVersion}")
                else PaperSource.newest(s.allowExperimental)
                val minJava = r.mcVersion?.let { PaperSource.minJava(it) }
                val have = JavaRuntime.info.value?.major ?: 0
                if (minJava != null && have in 1 until minJava) {
                    throw IOException("Paper ${r.mcVersion} necesita Java $minJava y tienes Java $have. Elige openjdk-$minJava en el paso anterior.")
                }
                upd(id) { it.copy(detail = r.versionLabel) }
                awaitTask(id = "paper") { UpdateRepository.install(r, UpdateKind.PAPER) }
            }
            "config" -> {
                PropertiesFile.writeDefaults(c.motd, c.maxPlayers)
                val p = PropertiesFile()
                p["motd"] = c.motd
                p["max-players"] = c.maxPlayers.toString()
                p.save()
                upd(id) { it.copy(detail = "server.properties listo") }
            }
            else -> {
                val def = Catalog.find(id) ?: return false
                upd(id) { it.copy(detail = "Descargando…") }
                awaitTask(id) { UpdateRepository.installPlugin(def) }
            }
        }
        return false
    }

    private suspend fun awaitTask(id: String, block: suspend () -> TaskState) = coroutineScope {
        // Refleja el progreso de la descarga en el paso
        val watcher = launch {
            UpdateRepository.tasks.collect { m ->
                val t = m[id]
                if (t is TaskState.Downloading) {
                    upd(id) { it.copy(progress = t.progress, detail = "Descargando… ${(t.progress * 100).toInt().coerceAtLeast(0)}%") }
                }
            }
        }
        try {
            val r = block()
            if (r is TaskState.Failed) throw IOException(r.message)
        } finally {
            watcher.cancel()
            UpdateRepository.clearTask(id)
        }
    }
}
