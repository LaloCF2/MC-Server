package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.AppScope
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Cosas que el servidor hace solo mientras está en línea. */
data class AutoPlan(
    val welcome: Boolean = false, val welcomeText: String = "&6¡Hola, {jugador}! &fBienvenido al servidor.",
    val kit: Boolean = false, val kitId: String = "inicio", val given: List<String> = emptyList(),
    val cleanMin: Int = 0, val saveMin: Int = 0, val restartHours: Int = 0,
    val newsMin: Int = 0, val news: List<String> = emptyList(),
    val onStart: List<String> = emptyList(), val onJoin: List<String> = emptyList(),
)

/** Ajuste fino: cambia a mano lo que pone el modo de energía. */
data class FineTune(val on: Boolean = false, val view: Int = 6, val sim: Int = 4, val monsters: Int = 40, val animals: Int = 8, val range: Int = 4)

object Automations {
    private val file get() = File(AppPaths.root, "automatico.json")
    val plan = MutableStateFlow(AutoPlan())
    val fine = MutableStateFlow(FineTune())
    private var loaded = false

    private var clean = 0L
    private var news = 0L
    private var save = 0L
    private var start = 0L
    private var warnedClean = false
    private val warned = mutableSetOf<Int>()
    private var turn = 0

    @Synchronized fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val o = JSONObject(file.readText())
            fun list(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
            val d = AutoPlan()
            plan.value = AutoPlan(
                o.optBoolean("welcome"), o.optString("welcomeText", d.welcomeText), o.optBoolean("kit"), o.optString("kitId", d.kitId), list("given"),
                o.optInt("cleanMin"), o.optInt("saveMin"), o.optInt("restartHours"), o.optInt("newsMin"), list("news"), list("onStart"), list("onJoin"),
            )
            o.optJSONObject("fine")?.let { f -> fine.value = FineTune(f.optBoolean("on"), f.optInt("view", 6), f.optInt("sim", 4), f.optInt("monsters", 40), f.optInt("animals", 8), f.optInt("range", 4)) }
        }
    }

    @Synchronized private fun store() {
        val p = plan.value
        val f = fine.value
        runCatching {
            file.writeText(
                JSONObject().put("welcome", p.welcome).put("welcomeText", p.welcomeText).put("kit", p.kit).put("kitId", p.kitId).put("given", JSONArray(p.given))
                    .put("cleanMin", p.cleanMin).put("saveMin", p.saveMin).put("restartHours", p.restartHours).put("newsMin", p.newsMin)
                    .put("news", JSONArray(p.news)).put("onStart", JSONArray(p.onStart)).put("onJoin", JSONArray(p.onJoin))
                    .put("fine", JSONObject().put("on", f.on).put("view", f.view).put("sim", f.sim).put("monsters", f.monsters).put("animals", f.animals).put("range", f.range))
                    .toString(),
            )
        }
    }

    fun update(f: (AutoPlan) -> AutoPlan) { load(); plan.value = f(plan.value); store() }
    fun tune(f: (FineTune) -> FineTune) { load(); fine.value = f(fine.value); store() }

    /** "&6" → color dorado, como en los plugins. */
    fun paint(s: String) = s.replace(Regex("&([0-9a-fk-or])", RegexOption.IGNORE_CASE), "§$1")
    private fun raw(s: String) = "[\"\"," + JSONObject().put("text", paint(s)).toString() + "]"
    private fun say(s: String, to: String = "@a") = ServerManager.send("tellraw $to ${raw(s)}", echo = false)

    /** El servidor acaba de quedar en línea. */
    fun online() {
        load()
        val now = System.currentTimeMillis()
        clean = now; news = now; save = now; start = now; warnedClean = false; warned.clear()
        plan.value.onStart.filter { it.isNotBlank() }.forEach { ServerManager.send(it) }
    }

    fun joined(name: String) {
        load()
        val p = plan.value
        if (!p.welcome && !p.kit && p.onJoin.isEmpty()) return
        AppScope.launch {
            // Se espera a que termine de cargar para que sí lo vea
            delay(5000)
            if (ServerManager.players.value.none { it.name == name }) return@launch
            if (p.welcome) say(p.welcomeText.replace("{jugador}", name.removePrefix(".")), name)
            if (p.kit && name !in plan.value.given) (ItemForge.BUILTIN_KITS + ItemForge.customKits.value).firstOrNull { it.id == p.kitId }?.let { k ->
                update { it.copy(given = it.given + name) }
                ItemForge.kitCommands(name, k, false).forEach { ServerManager.send(it, echo = false) }
                ServerManager.system("Regalo de bienvenida (${k.name}) para $name")
            }
            p.onJoin.filter { it.isNotBlank() }.forEach { ServerManager.send(it.replace("{jugador}", name)) }
        }
    }

    /** Se llama cada par de segundos. */
    fun tick() {
        if (ServerManager.state.value != ServerState.RUNNING || start == 0L) return
        val p = plan.value
        val now = System.currentTimeMillis()
        if (p.cleanMin > 0) {
            val left = p.cleanMin * 60_000L - (now - clean)
            if (left in 1..30_000 && !warnedClean) { warnedClean = true; say("&eEn 30 segundos se borra lo que esté tirado en el suelo.") }
            if (left <= 0) { clean = now; warnedClean = false; ServerManager.send("kill @e[type=item]", echo = false); say("&aSuelo limpio.") }
        }
        if (p.saveMin > 0 && now - save >= p.saveMin * 60_000L) { save = now; ServerManager.send("save-all", echo = false) }
        val n = p.news.filter { it.isNotBlank() }
        if (p.newsMin > 0 && n.isNotEmpty() && now - news >= p.newsMin * 60_000L) { news = now; say(n[turn % n.size]); turn++ }
        if (p.restartHours > 0) {
            val left = (p.restartHours * 3_600_000L - (now - start)) / 1000
            for ((s, t) in listOf(300 to "5 minutos", 60 to "1 minuto", 10 to "10 segundos")) {
                if (left <= s && left > s - 60 && s !in warned) { warned += s; say("&cEl servidor se reinicia en $t.") }
            }
            if (left <= 0) { start = now; ServerManager.system("Reinicio programado"); ServerManager.restart() }
        }
    }
}
