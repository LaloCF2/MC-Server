package com.lalocf.cubehost.server

import com.lalocf.cubehost.App
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.remote.RemoteClient
import com.lalocf.cubehost.remote.RemoteHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

/** Horario: minutos desde la medianoche. [days] va de lunes (0) a domingo (6). */
data class Plan(val on: Boolean = false, val from: Int = 16 * 60, val to: Int = 22 * 60, val days: Set<Int> = (0..6).toSet())

/** Enciende y apaga el servidor solo a la hora que se elija. */
object Planner {
    val plan = MutableStateFlow(Plan())
    private val file get() = File(AppPaths.root, "horario.json")
    private var done = ""

    /** Mientras haga falta, la app se queda despierta aunque el servidor esté apagado. */
    val standby get() = RemoteHost.listening || plan.value.on && !RemoteClient.on

    fun start() {
        runCatching {
            val o = JSONObject(file.readText()); val a = o.getJSONArray("days")
            plan.value = Plan(o.getBoolean("on"), o.getInt("from"), o.getInt("to"), (0 until a.length()).map { a.getInt(it) }.toSet())
        }
        Visits.load()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { while (true) { runCatching { tick() }; delay(15_000) } }
        if (plan.value.on) ServerService.ensure(App.ctx)
    }

    fun update(p: Plan) {
        plan.value = p; done = stamp()
        runCatching { file.writeText(JSONObject().put("on", p.on).put("from", p.from).put("to", p.to).put("days", JSONArray(p.days.sorted())).toString()) }
        if (standby) ServerService.ensure(App.ctx)
    }

    private fun stamp() = Calendar.getInstance().let { "${it.get(Calendar.DAY_OF_YEAR)}-${it.get(Calendar.HOUR_OF_DAY)}:${it.get(Calendar.MINUTE)}" }

    private fun tick() {
        val p = plan.value
        if (!p.on || RemoteClient.on || stamp() == done) return
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val day = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
        // Si termina después de medianoche, el apagado cuenta para el día en que empezó
        val stopDay = if (p.to <= p.from) (day + 6) % 7 else day
        if (now == p.from && day in p.days) {
            done = stamp()
            if (!ServerManager.isActive && ServerManager.readiness() == null) { ServerManager.start(); ServerManager.system("Encendido por horario") }
        } else if (now == p.to && stopDay in p.days) {
            done = stamp()
            if (ServerManager.state.value == ServerState.RUNNING) {
                ServerManager.send("say El servidor se apaga en 30 segundos", echo = false)
                CoroutineScope(Dispatchers.Default).launch { delay(30_000); if (ServerManager.state.value == ServerState.RUNNING) { ServerManager.system("Apagado por horario"); ServerManager.stop() } }
            }
        }
    }
}

/** Una visita al servidor. [out] = 0 mientras sigue jugando. */
data class Visit(val name: String, val start: Long, val out: Long)

/** Quién entró, cuándo y cuánto jugó. */
object Visits {
    val list = MutableStateFlow<List<Visit>>(emptyList())
    private val file get() = File(AppPaths.root, "visitas.json")

    fun json(l: List<Visit> = list.value) = JSONArray(l.map { JSONArray().put(it.name).put(it.start).put(it.out) })
    fun parse(a: JSONArray) = (0 until a.length()).map { a.getJSONArray(it).let { v -> Visit(v.getString(0), v.getLong(1), v.getLong(2)) } }

    fun load() {
        // Las que quedaron abiertas por un cierre de golpe no se cuentan
        runCatching { list.value = parse(JSONArray(file.readText())).filter { it.out > 0 } }
    }

    @Synchronized private fun save(l: List<Visit>) { list.value = l.takeLast(400); runCatching { file.writeText(json().toString()) } }
    fun joined(n: String) { if (list.value.none { it.name == n && it.out == 0L }) save(list.value + Visit(n, System.currentTimeMillis(), 0)) }
    fun left(n: String) = save(list.value.map { if (it.name == n && it.out == 0L) it.copy(out = System.currentTimeMillis()) else it })
    fun closed() { if (list.value.any { it.out == 0L }) save(list.value.map { if (it.out == 0L) it.copy(out = System.currentTimeMillis()) else it }) }
}

/** Al prender el teléfono: vuelve a escuchar órdenes y, si se quiere, enciende el servidor. */
class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(ctx: android.content.Context, i: android.content.Intent) {
        if (i.action != android.content.Intent.ACTION_BOOT_COMPLETED) return
        // App.onCreate ya dejó escuchando el control a distancia y el horario
        if (com.lalocf.cubehost.core.Settings.current.startOnBoot && !RemoteClient.on && !ServerManager.isActive && ServerManager.readiness() == null) ServerManager.start(ctx)
    }
}
