package com.lalocf.cubehost.remote

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Build
import com.lalocf.cubehost.App
import com.lalocf.cubehost.BuildConfig
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.core.Device
import com.lalocf.cubehost.core.Settings
import com.lalocf.cubehost.core.UiBus
import com.lalocf.cubehost.server.LogLevel
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerService
import com.lalocf.cubehost.server.ServerState
import com.lalocf.cubehost.tools.Backups
import com.lalocf.cubehost.tools.NetTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Un aparato que puede controlar este servidor. */
data class Paired(val id: String, val name: String, val secret: String, val full: Boolean, val seen: Long = 0, val device: String = "")

/** Un servidor de otro aparato que se controla desde aquí. */
data class FarServer(val id: String, val name: String, val secret: String, val full: Boolean, val broker: String, val nick: String = "")

data class RemoteConfig(
    val on: Boolean = false, val broker: String = "", val devices: List<Paired> = emptyList(),
    val servers: List<FarServer> = emptyList(), val using: String = "",
)

object RemoteStore {
    val state = MutableStateFlow(RemoteConfig())
    val current get() = state.value
    private val file get() = File(AppPaths.root, "control.json")

    fun load() {
        try {
            if (!file.exists()) return
            val o = JSONObject(file.readText())
            fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
            state.value = RemoteConfig(
                o.optBoolean("on"), o.optString("broker"),
                o.optJSONArray("devices")?.objects().orEmpty().map { Paired(it.getString("id"), it.getString("name"), it.getString("k"), it.optBoolean("full", true), it.optLong("seen"), it.optString("device")) },
                o.optJSONArray("servers")?.objects().orEmpty().map { FarServer(it.getString("id"), it.getString("name"), it.getString("k"), it.optBoolean("full", true), it.optString("b"), it.optString("nick")) },
                o.optString("using"),
            )
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun update(f: (RemoteConfig) -> RemoteConfig) {
        val c = f(state.value); state.value = c
        val o = JSONObject().put("on", c.on).put("broker", c.broker).put("using", c.using)
            .put("devices", JSONArray(c.devices.map { JSONObject().put("id", it.id).put("name", it.name).put("k", it.secret).put("full", it.full).put("seen", it.seen).put("device", it.device) }))
            .put("servers", JSONArray(c.servers.map { JSONObject().put("id", it.id).put("name", it.name).put("k", it.secret).put("full", it.full).put("b", it.broker).put("nick", it.nick) }))
        try {
            val t = File(file.path + ".tmp"); t.writeText(o.toString()); t.renameTo(file)
        } catch (_: Exception) {
        }
    }
}

fun phoneName(): String = runCatching { android.provider.Settings.Global.getString(App.ctx.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

private fun watchNetwork(back: () -> Unit) = try {
    App.ctx.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = back()
    })
} catch (_: Exception) {
}

/** El aparato que se queda en casa con el servidor: escucha órdenes aunque el servidor esté apagado. */
object RemoteHost {
    private class Peer(val id: String, val full: Boolean, secret: String) {
        val seal = Seal(secret.unb64())
        @Volatile var via: Mqtt? = null
        @Volatile var last = 0L
        @Volatile var sent = 0L
        @Volatile var sentAt = 0L
        var lastKey = ""; var lastState = 0L
        /** Respuestas ya dadas: una orden repetida (o copiada por alguien) no se hace dos veces. */
        val done = object : LinkedHashMap<String, JSONObject?>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, JSONObject?>) = size > 400 }
        val top = HashMap<String, Long>()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pipes = emptyList<Mqtt>()
    @Volatile private var peers = emptyList<Peer>()
    private var loop: Job? = null
    @Volatile private var session = randomBytes(9).b64()
    private var count = 0L
    private var watching = false

    /** Cuántos relevos están conectados. */
    val relays = MutableStateFlow(0)
    /** Aparatos que están mirando ahora mismo. */
    val active = MutableStateFlow<Set<String>>(emptySet())

    val listening get() = RemoteStore.current.let { it.on && it.devices.isNotEmpty() && it.using.isEmpty() }

    /** Aplica lo que diga la configuración: empieza, cambia de aparatos o termina. */
    @Synchronized
    fun sync(ctx: Context = App.ctx) {
        val c = RemoteStore.current
        val old = peers
        val changed = old.map { it.id to it.full } != c.devices.map { it.id to it.full }
        if (changed) peers = c.devices.map { d -> old.firstOrNull { it.id == d.id && it.full == d.full } ?: Peer(d.id, d.full, d.secret) }
        if (!listening) {
            pipes.forEach { it.stop() }; pipes = emptyList(); loop?.cancel(); loop = null; relays.value = 0; active.value = emptySet()
            return
        }
        val urls = Mqtt.all(c.broker)
        if (pipes.map { it.url } != urls) {
            pipes.forEach { it.stop() }
            pipes = urls.map { Mqtt(it, { peers.map { p -> p.seal.topic + "/h" } }, ::receive) }
            pipes.forEach { it.start(scope) }
        } else if (changed) pipes.forEach { it.renew() }
        if (loop?.isActive != true) loop = scope.launch { run() }
        if (!watching) { watching = true; watchNetwork { pipes.forEach { it.hurry() } } }
        ServerService.ensure(ctx)
    }

    fun pair(name: String, full: Boolean): RemoteLink {
        val k = randomBytes(32)
        RemoteStore.update { it.copy(on = true, devices = it.devices + Paired(randomBytes(6).b64(), name, k.b64(), full)) }
        sync()
        return RemoteLink(k, phoneName(), full, RemoteStore.current.broker)
    }

    fun link(d: Paired) = RemoteLink(d.secret.unb64(), phoneName(), d.full, RemoteStore.current.broker)

    private fun send(p: Peer, o: JSONObject, via: Mqtt? = p.via): Boolean {
        val m = via ?: return false
        synchronized(this) { count++; o.put("s", session).put("n", count) }
        return m.publish(p.seal.topic + "/c", p.seal.close(false, o))
    }

    private fun receive(m: Mqtt, topic: String, d: ByteArray) {
        val p = peers.firstOrNull { it.seal.topic + "/h" == topic } ?: return
        val o = p.seal.open(true, d) ?: return
        val c = o.optString("c"); val now = System.currentTimeMillis()
        if (o.optString("op") == "hola") {
            p.via = m; p.last = now; p.lastKey = ""
            val ids = ServerManager.logs.value.lastOrNull()?.id ?: 0
            p.sent = o.optLong("l").takeIf { it in 1..ids } ?: (ids - 250).coerceAtLeast(0)
            send(p, JSONObject().put("op", "hola").put("q", o.optString("q")).put("name", phoneName()).put("full", p.full).put("app", BuildConfig.VERSION_NAME).put("plat", "Android")
                .put("plg", JSONArray(AppPaths.pluginsDir.listFiles { f -> f.name.endsWith(".jar") }?.map { it.name.removeSuffix(".jar").lowercase() }.orEmpty())), m)
            RemoteStore.update { s -> s.copy(devices = s.devices.map { if (it.id == p.id) it.copy(seen = now, device = o.optString("name").take(40)) else it }) }
            return
        }
        if (o.optString("s") != session) { send(p, JSONObject().put("op", "nuevo").put("c", c), m); return }
        val n = o.optLong("n"); val key = "$c:$n"
        synchronized(p.done) {
            if (key in p.done) { p.done[key]?.let { r -> send(p, JSONObject(r.toString()), m) }; return }
            if (n < (p.top[c] ?: 0) - 200) return
            p.top[c] = maxOf(n, p.top[c] ?: 0); p.done[key] = null
        }
        p.via = m; p.last = now
        // Si se perdió un pedazo de la consola en el camino, se manda otra vez
        val have = o.optLong("l"); if (have in 1 until p.sent && now - p.sentAt > 4000) p.sent = have
        if (o.optString("op") == "vivo") return
        scope.launch {
            val r = JSONObject().put("op", "ok").put("r", n).put("c", c)
            try {
                if (!p.full && o.optString("op") != "listas") throw IllegalStateException("Este aparato solo tiene permiso de ver")
                val out = if (o.optString("op") == "listas") { r.put("data", lists()); emptyList() } else obey(p, o)
                r.put("ok", true).put("out", JSONArray(out))
            } catch (e: Exception) {
                r.put("ok", false).put("err", e.message ?: "No se pudo")
            }
            synchronized(p.done) { p.done[key] = r }
            send(p, JSONObject(r.toString())); p.lastKey = ""
        }
    }

    /** Administradores, permitidos, baneados, conocidos y visitas. */
    private fun lists(): JSONObject {
        fun read(f: String, k: String) = JSONArray(runCatching { JSONArray(File(AppPaths.serverDir, f).readText()) }.getOrNull()?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { JSONArray().put(it.optString("name")).put(it.optString(k)) } }.orEmpty().take(200))
        return JSONObject().put("ops", read("ops.json", "level")).put("white", read("whitelist.json", "uuid")).put("ban", read("banned-players.json", "reason"))
            .put("known", JSONArray(com.lalocf.cubehost.tools.KnownPlayers.all().map { it.name })).put("wl", com.lalocf.cubehost.server.Whitelist.enabled())
            .put("visits", com.lalocf.cubehost.server.Visits.json(com.lalocf.cubehost.server.Visits.list.value.takeLast(150)))
    }

    private suspend fun obey(p: Peer, o: JSONObject): List<String> {
        val who = RemoteStore.current.devices.firstOrNull { it.id == p.id }?.name ?: "Otro aparato"
        when (o.optString("op")) {
            "enc" -> {
                if (ServerManager.isActive) return listOf("Ya estaba encendido")
                ServerManager.readiness()?.let { throw IllegalStateException(it) }
                ServerManager.start(); ServerManager.system("$who encendió el servidor a distancia")
            }
            "apa" -> { ServerManager.system("$who apagó el servidor a distancia"); ServerManager.stop() }
            "rei" -> { ServerManager.system("$who reinició el servidor a distancia"); ServerManager.restart() }
            "cmd" -> {
                if (ServerManager.state.value != ServerState.RUNNING) throw IllegalStateException("El servidor no está en línea")
                return ServerManager.sendAndListen(
                    o.optString("cmd").lines().filter { it.isNotBlank() }.take(60), o.optLong("ms", 2500).coerceIn(200, 30_000),
                    o.optLong("q", 450).coerceIn(60, 3000), o.optBoolean("e", true),
                )
            }
            "copia" -> {
                val w = Backups.worlds().map { it.name }
                if (w.isEmpty()) throw IllegalStateException("Aún no hay mundos para respaldar")
                Backups.create(w, "a-distancia"); return listOf("Respaldo creado")
            }
            else -> throw IllegalStateException("El otro CubeHost es más viejo: actualízalo")
        }
        return emptyList()
    }

    private suspend fun run() {
        while (scope.isActive) {
            delay(1000)
            relays.value = pipes.count { it.online.value }
            val now = System.currentTimeMillis()
            val live = peers.filter { it.via != null && now - it.last < 45_000 }
            active.value = live.map { it.id }.toSet()
            if (live.isEmpty()) continue
            val st = state(); val key = listOf("st", "stage", "tps", "pl", "bd").joinToString { st.opt(it)?.toString().orEmpty() }
            for (p in live) {
                val new = ServerManager.logs.value.takeLastWhile { it.id > p.sent }
                if (new.isNotEmpty()) {
                    val a = JSONArray(); var size = 0; var top = p.sent
                    for (l in new) {
                        val t = l.text.take(1500); size += t.length + 20
                        if (size > 24_000 || a.length() >= 150) break
                        a.put(JSONArray().put(l.id).put(l.num).put(l.level.name.lowercase()).put(t)); top = l.id
                    }
                    if (send(p, JSONObject().put("op", "log").put("ls", a))) { p.sent = top; p.sentAt = now }
                }
                if (key != p.lastKey || now - p.lastState > 4000) if (send(p, JSONObject(st.toString()))) { p.lastKey = key; p.lastState = now }
            }
        }
    }

    private fun state(): JSONObject {
        val s = ServerManager; val now = System.currentTimeMillis(); val last = s.samples.value.lastOrNull(); val on = s.isActive
        val b = App.ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        // La dirección que sirve desde fuera, si la hay
        val bed = Settings.current.bedrockPort; val door = com.lalocf.cubehost.tools.Upnp.state.value.door
        val best = s.onlineAddress.value?.let { NetTools.split(it, bed) } ?: door?.takeIf { !it.hidden && it.ip.isNotEmpty() }?.let { it.ip to it.bedrock } ?: (NetTools.bestLanIp().orEmpty() to bed)
        return JSONObject().put("op", "est")
            .put("st", when (s.state.value) { ServerState.STOPPED -> "off"; ServerState.STARTING -> "starting"; ServerState.RUNNING -> "on"; ServerState.STOPPING -> "stopping"; ServerState.CRASHED -> "failed" })
            .put("stage", if (s.state.value == ServerState.STARTING) s.bootStage.value else "")
            .put("tps", s.tps.value?.toDouble() ?: JSONObject.NULL)
            .put("ram", if (on) last?.rssMb?.toInt() ?: 0 else 0).put("cpu", if (on) last?.cpu?.toInt() ?: 0 else 0).put("heap", s.heapNow).put("tot", Device.totalMb)
            .put("up", if (on && s.startedAt.value > 0) (now - s.startedAt.value) / 1000 else 0)
            .put("max", s.maxPlayers.value).put("pl", JSONArray(s.players.value.map { JSONArray().put(it.name).put((now - it.joinedAt) / 1000) }))
            .put("bd", s.bedrockReady.value).put("ver", s.versionLine.value ?: com.lalocf.cubehost.updates.InstalledState.paper.value?.mcVersion.orEmpty())
            .put("bat", b?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: -1)
            .put("chg", (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0).put("tmp", if (temp > 0) String.format(java.util.Locale.US, "%.1f °C", temp) else "")
            .put("addr", best.first).put("port", best.second)
    }
}

data class FarLists(
    val ops: List<Pair<String, String>> = emptyList(), val white: List<Pair<String, String>> = emptyList(), val banned: List<Pair<String, String>> = emptyList(),
    val known: List<String> = emptyList(), val whitelist: Boolean = false, val visits: List<com.lalocf.cubehost.server.Visit> = emptyList(),
)

enum class FarLink(val label: String) { OFF("Desconectado"), LOOKING("Buscándolo…"), ON("Conectado"), LOST("No contesta") }

data class FarInfo(
    val name: String = "", val full: Boolean = true, val plugins: List<String> = emptyList(), val ramMb: Int = 0, val heapMb: Int = 0, val totalMb: Int = 0,
    val battery: Int = -1, val charging: Boolean = false, val temp: String = "", val address: String = "", val port: Int = 19132, val version: String = "",
)

/** El aparato que se lleva uno: maneja el servidor que se quedó en otro. */
object RemoteClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pipes = emptyList<Mqtt>()
    private var loop: Job? = null
    @Volatile private var seal: Seal? = null
    @Volatile private var via: Mqtt? = null
    private val me = randomBytes(9).b64()
    @Volatile private var session = ""
    @Volatile private var ask = ""
    @Volatile private var last = 0L
    @Volatile private var lastId = 0L
    @Volatile private var lastState = 0L
    private val num = java.util.concurrent.atomic.AtomicLong()
    private val waits = ConcurrentHashMap<Long, CompletableDeferred<JSONObject>>()
    private var watching = false

    val link = MutableStateFlow(FarLink.OFF)
    val info = MutableStateFlow(FarInfo())
    val current: FarServer? get() = RemoteStore.current.let { c -> c.servers.firstOrNull { it.id == c.using } }
    /** Se está manejando el servidor de otro aparato. */
    val on: Boolean get() = RemoteStore.current.using.isNotEmpty()

    /** Guarda el servidor de un enlace y empieza a controlarlo. */
    fun add(l: RemoteLink) {
        if (ServerManager.isActive && !on) { UiBus.toast("Apaga primero el servidor de este teléfono"); return }
        val k = l.secret.b64()
        if (RemoteStore.current.devices.any { it.secret == k }) { UiBus.toast("Ese código es de este mismo teléfono: ábrelo en el otro"); return }
        val s = RemoteStore.current.servers.firstOrNull { it.secret == k } ?: FarServer(randomBytes(6).b64(), l.name, k, l.full, l.broker).also { n -> RemoteStore.update { it.copy(servers = it.servers + n) } }
        use(s.id)
    }

    fun forget(id: String) { if (RemoteStore.current.using == id) use(""); RemoteStore.update { c -> c.copy(servers = c.servers.filter { it.id != id }) } }

    /** Cambia entre el servidor de este teléfono ("") y el de otro aparato. */
    fun use(id: String) {
        if (id.isNotEmpty() && ServerManager.isActive && !on) { UiBus.toast("Apaga primero el servidor de este teléfono"); return }
        stop()
        RemoteStore.update { it.copy(using = id) }
        ServerManager.resetView(); lists.value = FarLists(); listsAt = 0; lastSession = ""
        // Si nunca se preparó un servidor aquí, al volver toca hacerlo
        if (id.isEmpty() && com.lalocf.cubehost.runtime.JavaRuntime.info.value == null) Settings.update { it.copy(setupDone = false) }
        if (id.isNotEmpty() && !Settings.current.setupDone) Settings.update { it.copy(setupDone = true) }
        RemoteHost.sync()
        if (id.isNotEmpty()) start()
    }

    @Synchronized
    fun start() {
        val f = current ?: return
        if (loop?.isActive == true) return
        val x = Seal(f.secret.unb64()); seal = x
        session = ""; last = 0; lastId = 0; via = null; info.value = FarInfo(f.name, f.full); link.value = FarLink.LOOKING
        pipes = Mqtt.all(f.broker).map { Mqtt(it, { listOf(x.topic + "/c") }, ::receive) }
        pipes.forEach { it.start(scope) }
        loop = scope.launch { run() }
        if (!watching) { watching = true; watchNetwork { wake() } }
    }

    @Synchronized
    private fun stop() {
        pipes.forEach { it.stop() }; pipes = emptyList(); loop?.cancel(); loop = null; link.value = FarLink.OFF
        waits.values.forEach { it.cancel() }; waits.clear()
    }

    /** La app volvió al frente o cambió la red. */
    fun wake() { if (on) { start(); pipes.forEach { it.hurry() }; if (System.currentTimeMillis() - last > 8000) session = "" } }

    private fun hello() {
        val x = seal ?: return
        ask = randomBytes(9).b64()
        val d = x.close(true, JSONObject().put("op", "hola").put("c", me).put("q", ask).put("name", phoneName()).put("l", lastId))
        pipes.forEach { it.publish(x.topic + "/h", d) }
    }

    private suspend fun run() {
        var t = 0
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            if (session.isNotEmpty() && now - last > 20_000) { session = ""; link.value = FarLink.LOST; t = 0 }
            if (session.isEmpty()) {
                if (t % 4 == 0 && pipes.any { it.online.value }) hello()
                if (t == 25 && link.value == FarLink.LOOKING) link.value = FarLink.LOST
            } else if (t % 10 == 0) post(num.incrementAndGet(), "vivo", JSONObject())
            t++
            delay(1000)
        }
    }

    private fun post(n: Long, op: String, o: JSONObject): Boolean {
        val x = seal ?: return false; val s = session.ifEmpty { return false }
        val m = JSONObject(o.toString()).put("op", op).put("c", me).put("s", s).put("n", n).put("l", lastId)
        return via?.publish(x.topic + "/h", x.close(true, m)) == true
    }

    private fun receive(m: Mqtt, topic: String, d: ByteArray) {
        val o = seal?.open(false, d) ?: return
        when (o.optString("op")) {
            "hola" -> {
                if (o.optString("q") != ask || session.isNotEmpty()) return
                val s = o.optString("s")
                if (s != lastSession) { lastSession = s; lastId = 0; ServerManager.resetView() }
                lastState = 0; via = m; last = System.currentTimeMillis(); session = s
                val name = o.optString("name").take(60)
                info.value = info.value.copy(name = name, full = o.optBoolean("full", true), plugins = o.optJSONArray("plg")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty())
                RemoteStore.update { c -> c.copy(servers = c.servers.map { if (it.id == c.using) it.copy(name = name, full = o.optBoolean("full", true)) else it }) }
                link.value = FarLink.ON
            }
            "nuevo" -> if (o.optString("c") == me) session = ""
            else -> {
                if (o.optString("s") != session || session.isEmpty()) return
                last = System.currentTimeMillis()
                when (o.optString("op")) {
                    "est" -> { val n = o.optLong("n"); if (n > lastState) { lastState = n; state(o) } }
                    "log" -> {
                        val a = o.optJSONArray("ls") ?: return
                        val new = (0 until a.length()).map { a.getJSONArray(it) }.filter { it.optLong(0) > lastId }
                        if (new.isEmpty()) return
                        lastId = new.last().optLong(0)
                        ServerManager.remoteLines(new.map { Triple(it.optInt(1), runCatching { LogLevel.valueOf(it.optString(2).uppercase()) }.getOrDefault(LogLevel.INFO), it.optString(3)) })
                    }
                    "ok" -> if (o.optString("c", me) == me) waits.remove(o.optLong("r"))?.complete(o)
                }
            }
        }
    }
    private var lastSession = ""

    private fun state(o: JSONObject) {
        info.value = info.value.copy(
            ramMb = o.optInt("ram"), heapMb = o.optInt("heap"), totalMb = o.optInt("tot"), battery = o.optInt("bat", -1), charging = o.optBoolean("chg"),
            temp = o.optString("tmp"), address = o.optString("addr"), port = o.optInt("port", 19132), version = o.optString("ver"),
        )
        val a = o.optJSONArray("pl") ?: JSONArray()
        ServerManager.remoteState(
            when (o.optString("st")) { "starting" -> ServerState.STARTING; "on" -> ServerState.RUNNING; "stopping" -> ServerState.STOPPING; "failed" -> ServerState.CRASHED; else -> ServerState.STOPPED },
            o.optString("stage"), if (o.isNull("tps")) null else o.optDouble("tps").toFloat(), o.optInt("ram"), o.optInt("cpu"), o.optLong("up"), o.optInt("max", 10),
            (0 until a.length()).map { a.getJSONArray(it).let { p -> p.optString(0) to p.optLong(1) } }, o.optBoolean("bd"), o.optString("ver"),
        )
    }

    /** Manda una orden y espera la respuesta. Si se pierde en el camino la repite; el otro lado nunca la hace dos veces. */
    suspend fun ask(op: String, args: JSONObject = JSONObject(), timeoutMs: Long = 14_000): JSONObject? {
        val n = num.incrementAndGet(); val w = CompletableDeferred<JSONObject>(); waits[n] = w
        try {
            return withTimeoutOrNull(timeoutMs) {
                val again = launch { while (true) { post(n, op, args); delay(3500) } }
                try { w.await() } finally { again.cancel() }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (w.isCancelled) return null
            throw e
        } finally {
            waits.remove(n)
        }
    }

    /** Orden con aviso en pantalla. */
    fun order(op: String, done: String) {
        scope.launch {
            if (link.value != FarLink.ON) { UiBus.toast("${info.value.name} no contesta. Revisa que tenga internet y CubeHost abierto."); return@launch }
            val r = ask(op, timeoutMs = if (op == "copia") 180_000 else 14_000)
            UiBus.toast(if (r == null) "No contestó. Intenta otra vez." else if (!r.optBoolean("ok")) r.optString("err") else r.optJSONArray("out")?.optString(0)?.takeIf { it.isNotEmpty() } ?: done)
        }
    }

    suspend fun command(lines: List<String>, ms: Long, quiet: Long, echo: Boolean): List<String> {
        val r = ask("cmd", JSONObject().put("cmd", lines.joinToString("\n")).put("ms", ms).put("q", quiet).put("e", echo), ms + 8000)
        if (r == null) { UiBus.toast("El otro aparato no contestó"); return emptyList() }
        if (!r.optBoolean("ok")) { UiBus.toast(r.optString("err")); return emptyList() }
        val a = r.optJSONArray("out") ?: return emptyList()
        return (0 until a.length()).map { a.optString(it) }
    }

    val lists = MutableStateFlow(FarLists())
    private var listsAt = 0L
    /** Pide las listas de jugadores (como mucho cada 4 segundos). */
    fun refreshLists() {
        val now = System.currentTimeMillis()
        if (link.value != FarLink.ON || now - listsAt < 4000) return
        listsAt = now
        scope.launch {
            val d = ask("listas")?.optJSONObject("data") ?: return@launch
            fun pairs(k: String) = d.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONArray(it).let { p -> p.optString(0) to p.optString(1) } } }.orEmpty()
            lists.value = FarLists(pairs("ops"), pairs("white").map { it.first to "" }, pairs("ban"), d.optJSONArray("known")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(), d.optBoolean("wl"),
                runCatching { com.lalocf.cubehost.server.Visits.parse(d.getJSONArray("visits")) }.getOrDefault(emptyList()))
        }
    }

    fun has(plugin: String) = info.value.plugins.any { it.startsWith(plugin) }
}
