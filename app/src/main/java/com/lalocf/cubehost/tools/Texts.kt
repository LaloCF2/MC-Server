package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Textos propios: frases para la Arena PvP, títulos en pantalla y mensajes automáticos. */
object Texts {
    data class Phrase(val id: String, val text: String, val color: String = "gold", val bold: Boolean = true)

    enum class Where(val label: String) { TITLE("Título grande"), SUBTITLE("Subtítulo"), ACTIONBAR("Sobre la barra"), CHAT("Chat") }

    val phrases = MutableStateFlow<List<Phrase>>(emptyList())
    val startText = MutableStateFlow("¡A PELEAR!")
    val endText = MutableStateFlow("¡Fin de la ronda!")
    val autoOn = MutableStateFlow(false)
    val autoMinutes = MutableStateFlow(10)
    private var autoJob: Job? = null
    private var loaded = false

    private val file get() = File(AppPaths.root, "textos.json")

    private val DEFAULTS = listOf(
        Phrase("d1", "¡Que gane el mejor!", "gold"),
        Phrase("d2", "Último en pie gana 👑", "yellow"),
        Phrase("d3", "⚔ MUERTE SÚBITA ⚔", "dark_red"),
        Phrase("d4", "GG, buena pelea", "aqua", false),
        Phrase("d5", "Nadie sale de la arena", "red"),
    )

    fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val o = JSONObject(file.readText())
            val a = o.optJSONArray("phrases") ?: JSONArray()
            phrases.value = List(a.length()) { i ->
                a.getJSONObject(i).let { Phrase(it.getString("id"), it.getString("text"), it.optString("color", "gold"), it.optBoolean("bold", true)) }
            }
            startText.value = o.optString("start", startText.value)
            endText.value = o.optString("end", endText.value)
            autoMinutes.value = o.optInt("autoMinutes", 10)
            autoOn.value = o.optBoolean("auto", false)
        }.onFailure { phrases.value = DEFAULTS }
        if (autoOn.value) startAuto()
    }

    fun save() {
        val o = JSONObject()
            .put("phrases", JSONArray(phrases.value.map { JSONObject().put("id", it.id).put("text", it.text).put("color", it.color).put("bold", it.bold) }))
            .put("start", startText.value).put("end", endText.value)
            .put("auto", autoOn.value).put("autoMinutes", autoMinutes.value)
        file.writeText(o.toString())
    }

    fun upsert(p: Phrase) {
        phrases.value = if (phrases.value.any { it.id == p.id }) phrases.value.map { if (it.id == p.id) p else it } else phrases.value + p
        save()
    }

    fun remove(id: String) {
        phrases.value = phrases.value.filter { it.id != id }; save()
    }

    fun component(text: String, color: String = "gold", bold: Boolean = true): String =
        JSONObject().put("text", text).put("color", color).put("bold", bold).toString()

    /** El comando para mostrar la frase. */
    fun command(p: Phrase, where: Where, target: String = "@a"): List<String> {
        val c = component(p.text, p.color, p.bold)
        return when (where) {
            Where.TITLE -> listOf("title $target times 10 60 15", "title $target title $c")
            Where.SUBTITLE -> listOf("title $target times 10 60 15", "title $target subtitle $c", "title $target title {\"text\":\"\"}")
            Where.ACTIONBAR -> listOf("title $target actionbar $c")
            Where.CHAT -> listOf("tellraw $target $c")
        }
    }

    /** Manda las frases al chat una por una cada [autoMinutes] minutos mientras el servidor esté encendido. */
    fun startAuto() {
        autoJob?.cancel()
        autoJob = AppScope.launch {
            var i = 0
            while (isActive) {
                delay(autoMinutes.value.coerceAtLeast(1) * 60_000L)
                val list = phrases.value
                if (list.isNotEmpty() && ServerManager.state.value == ServerState.RUNNING && ServerManager.players.value.isNotEmpty()) {
                    val p = list[i % list.size]; i++
                    command(p, Where.CHAT).forEach { ServerManager.send(it, echo = false) }
                }
            }
        }
    }

    fun setAuto(on: Boolean) {
        autoOn.value = on
        if (on) startAuto() else autoJob?.cancel()
        save()
    }
}
