package com.lalocf.cubehost.tools

import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** Qué plugins de protección y administración hay, si de verdad cargaron, y cómo hablar con ellos. */
object Protection {
    private fun has(vararg prefixes: String) = if (com.lalocf.cubehost.server.ServerManager.remote) prefixes.any { com.lalocf.cubehost.remote.RemoteClient.has(it) } else AppPaths.pluginsDir.listFiles()?.any { f ->
        f.isFile && f.name.endsWith(".jar") && prefixes.any { f.name.lowercase().startsWith(it) }
    } ?: false

    val coreprotect get() = has("coreprotect")
    val griefprevention get() = has("griefprevention")
    val essentials get() = has("essentialsx", "essentials")
    val grim get() = has("grim")
    val authme get() = has("authme")
    val openinv get() = has("openinv")
    val luckperms get() = has("luckperms")

    /** [runtime] es el nombre con el que sale en la lista de plugins del servidor. */
    data class Item(val id: String, val title: String, val plugin: String, val runtime: String, val icon: String, val what: String, val installed: () -> Boolean)

    val ITEMS = listOf(
        Item("coreprotect", "Historial y deshacer", "CoreProtect", "CoreProtect", "History", "Guarda cada bloque puesto o roto y lo que se saca de los cofres. Si alguien destruye algo, se deshace con un toque.") { coreprotect },
        Item("griefprevention", "Terrenos protegidos", "GriefPrevention", "GriefPrevention", "ShieldHome", "Cada jugador protege su casa con una pala de oro. También funciona en Bedrock.") { griefprevention },
        Item("essentialsx", "Comandos de admin", "EssentialsX", "Essentials", "Toolbox", "Volar, modo dios, silenciar, ocultarse, /home, /spawn, /tpa y más.") { essentials },
        Item("openinv", "Ver inventarios", "OpenInv", "OpenInv", "Backpack", "Abre el inventario y el cofre de ender de cualquiera, aunque esté desconectado.") { openinv },
        Item("grimac", "Anti-trampas", "Grim", "GrimAC", "Alert", "Frena hacks de vuelo, velocidad y combate. Sabe distinguir a los de Bedrock.") { grim },
        Item("authmereloaded", "Contraseña al entrar", "AuthMe", "AuthMe", "Key", "Indispensable si aceptas cuentas no originales: nadie entra con el nombre de un admin.") { authme },
        Item("luckperms", "Rangos y permisos", "LuckPerms", "LuckPerms", "Medal", "Crea rangos (VIP, ayudante…) y decide qué puede usar cada uno.") { luckperms },
    )

    enum class Status(val label: String) {
        MISSING("Sin instalar"), PENDING("Se activa al reiniciar"), OFF("Listo, enciende el servidor"), CHECKING("Revisando…"), OK("Funcionando"), FAILED("No cargó")
    }

    /** Plugins que el servidor dice tener cargados. null = todavía no se pregunta. */
    val loaded = MutableStateFlow<Set<String>?>(null)

    suspend fun refreshLoaded() {
        if (ServerManager.state.value != ServerState.RUNNING) { loaded.value = null; return }
        val out = ServerManager.sendAndAwait("plugins", 6000, 500, echo = false) { it.contains(" - ") }
        val names = out.filter { it.trimStart().startsWith("- ") || it.contains(", ") }
            .flatMap { it.trim().removePrefix("- ").split(',') }.map { it.trim().trimStart('*') }.filter { it.isNotEmpty() }.toSet()
        if (names.isNotEmpty()) loaded.value = names
    }

    fun status(i: Item): Status {
        val pending = File(AppPaths.pendingDir, "${i.id}.jar").exists()
        val state = ServerManager.state.value
        return when {
            pending -> Status.PENDING
            !i.installed() -> Status.MISSING
            state != ServerState.RUNNING -> Status.OFF
            loaded.value == null -> Status.CHECKING
            loaded.value!!.any { it.equals(i.runtime, true) } -> Status.OK
            else -> Status.FAILED
        }
    }
}

/** Habla con CoreProtect: manda el comando, espera la respuesta completa y la pasa a español. */
object CoreProtect {
    /** Algo que pasó en el mundo. [count] junta lo que se repite seguido. */
    data class Entry(val who: String, val verb: String, val what: String, val ago: String, val where: String?, val count: Int = 1)
    data class Result(val title: String, val entries: List<Entry>, val message: String?, val ok: Boolean)

    private val rowRx = Regex("""([\d.]+)/([smhd]) ago - (.+)$""")
    private val whereRx = Regex("""\(x(-?\d+)/y(-?\d+)/z(-?\d+)(?:/([^)]+))?\)""")
    private val actRx = Regex("""^(\S+) (placed|broke|added|removed|picked up|dropped|deposited|withdrew|killed|clicked|spawned|crafted|threw|shot|logged in|logged out|opened|used)\s*(.*?)\.?$""")
    private val doneRx = Regex("""ago - |No results|not found|Please |busy|Invalid|not available|Page \d+/""", RegexOption.IGNORE_CASE)
    private val rollbackDoneRx = Regex("""Time taken|not found|Please |busy|No (?:previous|pending)|No results|Invalid""", RegexOption.IGNORE_CASE)

    private val VERBS = mapOf(
        "placed" to "puso", "broke" to "rompió", "added" to "metió", "removed" to "sacó", "picked up" to "recogió", "dropped" to "tiró",
        "deposited" to "metió", "withdrew" to "sacó", "killed" to "mató", "clicked" to "usó", "spawned" to "creó", "crafted" to "fabricó",
        "threw" to "lanzó", "shot" to "disparó", "logged in" to "entró", "logged out" to "salió", "opened" to "abrió", "used" to "usó",
    )

    fun who(n: String) = when (n.lowercase()) {
        "#creeper" -> "Creeper"; "#tnt" -> "TNT"; "#fire" -> "Fuego"; "#enderman" -> "Enderman"; "#water" -> "Agua"; "#lava" -> "Lava"
        "#ender_dragon", "#enderdragon" -> "Dragón"; "#wither" -> "Wither"; "#explosion" -> "Explosión"
        else -> n
    }

    private fun ago(n: String, u: String): String {
        val sec = (n.toDoubleOrNull() ?: 0.0) * when (u) { "s" -> 1.0; "m" -> 60.0; "h" -> 3600.0; else -> 86400.0 }
        return when {
            sec < 60 -> "hace un momento"
            sec < 3600 -> "hace ${(sec / 60).toInt()} min"
            sec < 86400 -> "hace ${(sec / 3600).toInt()} h"
            else -> "hace ${(sec / 86400).toInt()} d"
        }
    }

    private fun parse(lines: List<String>): List<Entry> {
        val out = mutableListOf<Entry>()
        for (l in lines) {
            val m = rowRx.find(l)
            if (m != null) {
                val rest = m.groupValues[3].trim()
                val t = ago(m.groupValues[1], m.groupValues[2])
                val a = actRx.find(rest)
                out += if (a != null) Entry(who(a.groupValues[1]), VERBS[a.groupValues[2]] ?: a.groupValues[2], item(a.groupValues[3]), t, null)
                else Entry(who(rest.substringBefore(':')), "dijo", rest.substringAfter(':', rest).trim(), t, null)
                continue
            }
            val w = whereRx.find(l)
            if (w != null && out.isNotEmpty() && out.last().where == null) {
                val (x, y, z) = w.destructured
                out[out.size - 1] = out.last().copy(where = "$x, $y, $z")
            }
        }
        // Lo mismo repetido seguido se junta: "rompió 12 × stone"
        val joined = mutableListOf<Entry>()
        for (e in out) {
            val p = joined.lastOrNull()
            if (p != null && p.verb != "dijo" && p.who == e.who && p.verb == e.verb && p.what == e.what) joined[joined.size - 1] = p.copy(count = p.count + 1)
            else joined += e
        }
        return joined
    }

    private fun item(s: String) = s.trim().trimEnd('.').replace("minecraft:", "").replace('_', ' ')

    private fun explain(lines: List<String>, name: String): String? {
        val t = lines.joinToString(" ")
        return when {
            t.contains("not found", true) -> "Todavía no hay nada guardado de $name."
            t.contains("No results", true) -> "No pasó nada de eso en este tiempo."
            t.contains("busy", true) -> "CoreProtect está ocupado guardando. Intenta en unos segundos."
            t.contains("Unknown command", true) || t.contains("Unknown or incomplete", true) -> "CoreProtect no está cargado. Reinicia el servidor; si sigue igual, mira Consola → Problemas."
            lines.none { it.contains("CoreProtect", true) || it.contains(" ago - ") } -> "CoreProtect no contestó. Reinicia el servidor para que la app termine de configurarlo."
            else -> null
        }
    }

    /** [action]: a:-block (rompió), a:+block (puso), a:-container (sacó), a:chat… Con varios nombres se pregunta uno por uno. */
    suspend fun lookup(title: String, users: List<String>, time: String, action: String?): Result {
        val all = mutableListOf<Entry>()
        var msg: String? = null
        for (u in users) {
            val out = ServerManager.sendAndAwait("co lookup u:$u t:$time" + (action?.let { " $it" } ?: "") + " rows:60", 15_000, 900) { doneRx.containsMatchIn(it) }
            val e = parse(out)
            all += e
            if (e.isEmpty()) explain(out, who(u))?.let { x ->
                if (x.startsWith("CoreProtect ")) return Result(title, emptyList(), x, false)
                if (msg == null) msg = x
            }
        }
        return Result(title, all, if (all.isEmpty()) (if (users.size > 1) "No pasó nada de eso en este tiempo." else msg ?: "No pasó nada de eso en este tiempo.") else null, true)
    }

    /** Deshacer o volver a poner. Devuelve cuántos bloques cambió, en español. */
    suspend fun change(title: String, commands: List<Pair<String, String>>): Result {
        val lines = mutableListOf<String>()
        for ((name, cmd) in commands) {
            val out = ServerManager.sendAndAwait(cmd, 90_000, 500) { rollbackDoneRx.containsMatchIn(it) }
            val mod = out.lastOrNull { it.contains("Modified", true) && !it.contains(Regex("""\d+/\d+ chunk""")) }
            val blocks = mod?.let { Regex("""(\d[\d,.]*) (?:blocks?|bloques?)""").find(it)?.groupValues?.get(1) }
            val items = mod?.let { Regex("""(\d[\d,.]*) items?""").find(it)?.groupValues?.get(1) }
            lines += when {
                blocks != null || items != null -> "$name: " + listOfNotNull(blocks?.let { "$it bloques" }, items?.let { "$it objetos" }).joinToString(" y ") + " cambiados"
                out.any { it.contains("Time taken", true) } -> "$name: no había nada que cambiar"
                out.any { it.contains("No previous", true) || it.contains("No pending", true) } -> "No hay ningún deshacer que cancelar"
                else -> {
                    val x = explain(out, name) ?: "$name: no se pudo terminar. Mira la consola."
                    if (x.startsWith("CoreProtect ")) return Result(title, emptyList(), x, false)
                    x
                }
            }
        }
        return Result(title, emptyList(), lines.joinToString("\n"), true)
    }
}
