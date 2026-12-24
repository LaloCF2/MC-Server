package com.lalocf.cubehost.server

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Qué tan grave es. [NOTE] = aviso normal que se puede ignorar. */
enum class IssueLevel(val label: String) { FATAL("Grave"), ERROR("Error"), WARN("Advertencia"), NOTE("Normal") }

/** Qué se puede hacer con un toque desde el problema. */
enum class IssueFix(val label: String) {
    NONE(""), RAM("Ajustar RAM y energía"), PLUGINS("Ver plugins"), UPDATES("Buscar actualizaciones"), DIAGNOSE("Diagnosticar"),
    BATTERY("Quitar límite de batería"), WORLDS("Ver mundos y respaldos"), PROPS("Abrir propiedades"), RESTART("Reiniciar servidor"), PROTECTION("Abrir Protección"),
}

/** Un problema de la consola ya explicado. Si se repite, solo sube [count]. */
data class Issue(
    val key: String, val level: IssueLevel, val title: String, val meaning: String, val solution: String,
    val source: String, val line: Int, val lineId: Long, val text: String, val time: Long,
    val count: Int = 1, val lastLine: Int = line, val detail: List<String> = emptyList(), val fix: IssueFix = IssueFix.NONE,
)

/** Lee la consola y explica en español qué falló, en qué línea y cómo se arregla. */
object LogDoctor {
    val issues = MutableStateFlow<List<Issue>>(emptyList())
    private val map = LinkedHashMap<String, Issue>()
    private var lastKey: String? = null
    private var traceLeft = 0
    @Volatile private var dirty = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // Se publica de a poco para no redibujar la pantalla con cada línea
        scope.launch {
            while (true) {
                delay(400)
                if (dirty) {
                    dirty = false
                    issues.value = synchronized(map) { map.values.toList() }
                }
            }
        }
    }

    fun clear() {
        synchronized(map) { map.clear(); lastKey = null; traceLeft = 0 }
        issues.value = emptyList()
    }

    private val traceRx = Regex("""^\s+at |^\s*\.\.\. \d+ more|^\s*Caused by: |^\s*Suppressed: |^[a-zA-Z_][\w$]*(\.[a-zA-Z_][\w$]*)+(Exception|Error|Throwable)\b""")
    fun isTrace(line: String) = traceRx.containsMatchIn(line)

    private data class Rule(
        val rx: Regex, val level: IssueLevel, val title: String, val meaning: String, val solution: String, val fix: IssueFix = IssueFix.NONE,
    )

    private fun r(p: String, l: IssueLevel, title: String, meaning: String, solution: String, fix: IssueFix = IssueFix.NONE) =
        Rule(Regex(p, RegexOption.IGNORE_CASE), l, title, meaning, solution, fix)

    /** {1}, {2}… se cambian por lo que encontró la expresión. */
    private val rules = listOf(
        // Ruido normal de Paper dentro de Android: va primero para que no se confunda con errores de verdad
        r("""oshi\.|\bJNA\b|com\.sun\.jna|Failed retrieving info for group|Failed to get system info|EULA agreement|By using this setting|If you do not agree to the above|MacAddressUtil|\[spark]|async-profiler|udev library""", IssueLevel.NOTE, "Aviso normal en Android",
            "Paper busca datos de la computadora que en un teléfono no existen.", "No hay que hacer nada."),
        r("""WorldFolderMigration|World storage migration|Migrating world folder""", IssueLevel.NOTE, "Paper acomodó las carpetas del mundo",
            "Las versiones nuevas guardan el Nether y el End dentro de la carpeta del mundo. Se hace una sola vez y no se pierde nada.", "No hay que hacer nada."),
        r("""This crash report has been saved to""", IssueLevel.NOTE, "Se guardó un reporte del fallo",
            "Paper escribió los detalles en la carpeta crash-reports.", "Va incluido cuando compartes el informe."),
        r("""world gen settings file for dimension""", IssueLevel.FATAL, "El mundo quedó a medias",
            "Un encendido anterior se cortó mientras se creaba el mundo y le faltan archivos.", "Vuelve a encender: CubeHost lo repara solo. Si ya habían construido algo, se conserva.", IssueFix.WORLDS),
        r("""OutOfMemoryError|There is insufficient memory for the Java Runtime|Could not reserve enough space""", IssueLevel.FATAL, "Se acabó la memoria RAM",
            "El servidor necesitó más memoria de la que tiene permitida.", "Sube un poco la RAM, baja la distancia de visión o quita plugins pesados.", IssueFix.RAM),
        r("""Unrecognized VM option '([^']+)'""", IssueLevel.ERROR, "Java no conoce una opción",
            "La Java de este teléfono no tiene \"{1}\".", "No hagas nada: la app la quita sola y vuelve a encender."),
        r("""FAILED TO BIND TO PORT|Address already in use""", IssueLevel.FATAL, "El puerto ya está ocupado",
            "Otra app (o un servidor que no se cerró bien) usa el mismo puerto.", "Reinicia el teléfono o cambia el puerto en Propiedades.", IssueFix.PROPS),
        r("""session\.lock|already locked""", IssueLevel.FATAL, "El mundo está abierto en otro lado",
            "El servidor anterior todavía no soltaba el mundo.", "Espera un minuto y vuelve a encender. Si sigue, reinicia el teléfono.", IssueFix.RESTART),
        r("""No space left on device|ENOSPC""", IssueLevel.FATAL, "No queda espacio en el teléfono",
            "No se puede guardar el mundo y se podría dañar.", "Borra respaldos viejos o archivos del teléfono ya mismo.", IssueFix.WORLDS),
        r("""UnsupportedClassVersionError|class file version""", IssueLevel.ERROR, "Un plugin pide una Java más nueva",
            "Fue hecho para una versión de Java más nueva que la instalada.", "Cambia la versión de Java en Ajustes o usa otra versión del plugin.", IssueFix.PLUGINS),
        r("""UnsatisfiedLinkError|DuckDB.*(unavailable|not found|failed)|native library""", IssueLevel.ERROR, "Un plugin trae una pieza que no funciona en Android",
            "Intentó abrir una librería hecha para computadoras.", "Reinicia el servidor: la app ajusta CoreProtect sola. Si es otro plugin, busca una alternativa.", IssueFix.PLUGINS),
        r("""Could not load (?:plugin )?'?(?:plugins[/\\])?([\w .\-]+?)(?:\.jar)?'? in folder|Could not load plugin '([^']+)'""", IssueLevel.ERROR, "No se pudo cargar el plugin {1}{2}",
            "El archivo está dañado, le falta otro plugin o no es para tu versión de Minecraft.", "Actualízalo o quítalo en Plugins.", IssueFix.PLUGINS),
        r("""Unknown/missing dependency plugins: \[([^\]]+)]|UnknownDependencyException: ?(.*)""", IssueLevel.ERROR, "Falta un plugin que otro necesita",
            "Hace falta: {1}{2}.", "Instala el que falta desde Plugins → Explorar.", IssueFix.PLUGINS),
        r("""Error occurred while enabling (\S+)""", IssueLevel.ERROR, "{1} falló al encender",
            "El plugin tuvo un error y se quedó apagado. Lo demás sigue funcionando.", "Actualízalo. Si ya es el más nuevo, quítalo hasta que saquen una versión compatible.", IssueFix.PLUGINS),
        r("""Could not pass event (\S+) to (\S+)""", IssueLevel.ERROR, "{2} tuvo un error durante el juego",
            "Falló al atender el evento {1}. Puede que algo de ese plugin no haga nada.", "Busca una actualización del plugin.", IssueFix.UPDATES),
        r("""Can't keep up! .*Running (\d+)ms or (\d+) ticks behind""", IssueLevel.WARN, "El servidor va con lag",
            "Se atrasó {1} ms: hay más cosas que hacer de las que alcanza el teléfono.", "Es normal al encender o explorar. Si pasa seguido, usa el modo Fresco o baja la distancia de visión.", IssueFix.RAM),
        r("""has stopped responding""", IssueLevel.FATAL, "El servidor se congeló",
            "Pasó un minuto sin avanzar y Paper lo cerró.", "Suele ser falta de RAM o un plugin pesado. Prueba el modo Fresco.", IssueFix.RAM),
        r("""has not responded for (\d+) seconds""", IssueLevel.WARN, "El servidor se trabó unos segundos",
            "Estuvo {1} segundos sin avanzar y luego siguió.", "Es normal justo al encender o al explorar lejos. Si pasa jugando, usa el modo Fresco o quita plugins pesados.", IssueFix.RAM),
        r("""NetherNet will not start|signaling could not start""", IssueLevel.ERROR, "Bedrock no puede entrar",
            "Geyser no encontró la librería WebRTC para Android.", "Abre Diagnóstico y toca \"Arreglar todo automáticamente\".", IssueFix.DIAGNOSE),
        r("""STUN.*(?:fail|no answer|timed out|could not)|Failed to discover""", IssueLevel.WARN, "Internet no dejó revisar la conexión",
            "Geyser no pudo averiguar tu dirección pública.", "En la misma red funciona igual. Para jugar desde fuera usa una VPN o el modo en línea.", IssueFix.DIAGNOSE),
        r("""not whitelisted""", IssueLevel.WARN, "La lista blanca no dejó entrar a alguien",
            "Solo entran los jugadores permitidos.", "Permítelo desde Inicio o apaga la lista blanca.", IssueFix.DIAGNOSE),
        r("""(?:OFFLINE/INSECURE MODE|make no attempt to authenticate|opens up the ability for hackers|set "online-mode" to)""", IssueLevel.WARN, "Se aceptan cuentas no originales",
            "Cualquiera en Java podría entrar con el nombre de otro.", "Instala AuthMe en Protección para pedir contraseña.", IssueFix.PROTECTION),
        r("""Chunk file at .* is missing|Couldn't load chunk|RegionFile|Corrupt|region file""", IssueLevel.ERROR, "Un pedazo del mundo está dañado",
            "No se pudo leer una zona del mundo, casi siempre por un apagado de golpe.", "Si ves algo raro, restaura un respaldo.", IssueFix.WORLDS),
        r("""Mismatch in destroy block pos|moved too quickly|moved wrongly|vehicle""", IssueLevel.NOTE, "Movimiento raro de un jugador",
            "Su internet va lento o lo empujó algo.", "No hay que hacer nada."),
        r("""Unknown or incomplete command|Unknown command|Incorrect argument""", IssueLevel.WARN, "Un comando no se entendió",
            "Está mal escrito o es de un plugin que no está instalado.", "Revisa el comando en Más → Comandos."),
        r("""UnknownHostException|ConnectException|SocketTimeout|Connection (?:refused|reset|timed out)|Could not (?:download|check|fetch)|Failed to (?:download|check|fetch)""", IssueLevel.WARN, "Sin conexión con una página",
            "Algo quiso buscar actualizaciones o datos en internet y no pudo.", "Revisa tu internet. El servidor sigue funcionando."),
        r("""outdated|new version|update available|is available to be downloaded|newer version""", IssueLevel.NOTE, "Hay una versión más nueva",
            "Un plugin avisa que salió una actualización.", "La app las busca y las instala desde Plugins → Actualizaciones.", IssueFix.UPDATES),
        r("""sun\.misc\.Unsafe|terminally deprecated|restricted method|enable-native-access|Please consider reporting this|will be removed in a future|Use --enable|will be blocked in a future""", IssueLevel.NOTE, "Aviso técnico de Java",
            "Un programa usa funciones viejas de Java. No afecta el juego.", "Ignóralo."),
        r("""Vault|has registered a listener for|legacy|deprecat|locale|userdata folder|MaxMind|GeoLite|GeoIp|PacketEvents|No key layers|Advanced terminal|jline|Unable to instantiate""", IssueLevel.NOTE, "Aviso normal al encender",
            "Un plugin cuenta qué función opcional no va a usar.", "No hay que hacer nada."),
    )

    private val sourceRx = Regex("""^\[[^\]]+]:?\s*\[([A-Za-z][\w .$\-]{1,90})]""")
    private val dumpRx = Regex("""^-{3,}|^Current Thread:|^PID: |^(?:Stack|Monitors?|Thread is waiting|Locked on)\b|Server thread dump \(|^Entire Thread Dump|^\[ChunkTaskScheduler] Chunk (?:wait|holder)\b|DO NOT REPORT THIS TO PAPER|\((?:[\w$]+\.java:\d+|Native Method|Unknown Source)\)\s*$""")
    private val headRx = Regex("""^\[[^\]]*]:?\s*""")
    private val exRx = Regex("""([A-Za-z_][\w$]*(?:Exception|Error))\b:?\s*(.*)""")

    /** Nombre común de los errores de Java, para cuando ninguna regla los reconoce. */
    private fun exceptionHelp(name: String) = when (name) {
        "NullPointerException" -> "Un plugin esperaba un dato que no estaba."
        "NoSuchMethodError", "NoClassDefFoundError", "ClassNotFoundException", "NoSuchFieldError", "AbstractMethodError" -> "El plugin no es compatible con esta versión de Minecraft."
        "FileNotFoundException", "NoSuchFileException" -> "No encontró un archivo que necesitaba."
        "AccessDeniedException" -> "Android no lo dejó usar un archivo."
        "SQLException", "SQLiteException" -> "Falló su base de datos."
        "InvalidConfigurationException", "ScannerException", "ParserException" -> "Su archivo de configuración tiene un error de escritura."
        else -> "Es un error interno del servidor o de un plugin."
    }

    fun feed(l: LogLine) {
        val text = l.text
        synchronized(map) {
            // Cuando se traba, Paper escribe cientos de líneas técnicas: son parte del mismo problema
            if (l.level == LogLevel.ERROR && text.startsWith("[") && dumpRx.containsMatchIn(text.replace(headRx, ""))) return
            // Líneas que siguen a un error: se guardan como detalle
            if (lastKey != null && isTrace(text)) {
                val cur = map[lastKey]
                if (cur != null && traceLeft > 0 && cur.level == IssueLevel.NOTE) traceLeft--
                else if (cur != null && traceLeft > 0) {
                    traceLeft--
                    var next = cur.copy(detail = cur.detail + text.trim())
                    if (text.contains("Caused by") || cur.detail.isEmpty()) improve(next, text)?.let { next = it }
                    map[lastKey!!] = next; dirty = true
                }
                return
            }
            if (l.level != LogLevel.WARN && l.level != LogLevel.ERROR) {
                // Errores que Java imprime sin nivel, y respuestas que sí importan
                val raw = rules.firstOrNull { (it.level == IssueLevel.FATAL || it.title.startsWith("Java no conoce") || it.title.startsWith("Aviso técnico") || it.title.startsWith("La lista blanca")) && it.rx.containsMatchIn(text) }
                if (raw == null || l.level == LogLevel.CMD || l.level == LogLevel.SYSTEM) { lastKey = null; return }
                add(l, raw); return
            }
            if (l.level == LogLevel.ERROR && text.startsWith("El servidor se cerró")) return
            val rule = rules.firstOrNull { it.rx.containsMatchIn(text) }
            if (rule != null) add(l, rule) else generic(l)
        }
    }

    // Los nombres con puntos (com.algo.Clase) son piezas internas, no plugins
    private fun source(text: String) = sourceRx.find(text)?.groupValues?.get(1)?.takeIf { !it.contains('.') } ?: "Servidor"

    private fun fill(s: String, m: MatchResult?): String {
        var t = s
        for (i in 1..3) t = t.replace("{$i}", m?.groupValues?.getOrNull(i).orEmpty())
        return t
    }

    private fun add(l: LogLine, rule: Rule) {
        val m = rule.rx.find(l.text)
        val title = fill(rule.title, m)
        val src = source(l.text)
        put(Issue(
            "$title|${if (rule.level == IssueLevel.NOTE) "" else src}", rule.level, title, fill(rule.meaning, m), rule.solution, src,
            l.num, l.id, l.text.replace(headRx, ""), l.time, fix = rule.fix,
        ))
    }

    private fun generic(l: LogLine) {
        val src = source(l.text)
        val body = l.text.replace(headRx, "").replace(Regex("""^\[[^\]]+]\s*"""), "")
        val own = l.level == LogLevel.ERROR && !l.text.startsWith("[")
        val ex = exRx.find(body)?.groupValues?.get(1)
        put(Issue(
            src + "|" + body.replace(Regex("""[\d.]+|0x\w+|"[^"]*""""), "#").take(70),
            if (l.level == LogLevel.ERROR) IssueLevel.ERROR else IssueLevel.WARN,
            if (own) body.substringBefore(". ").take(90) else if (src == "Servidor") (if (l.level == LogLevel.ERROR) "Error del servidor" else "Advertencia del servidor") else if (l.level == LogLevel.ERROR) "$src reportó un error" else "$src avisa algo",
            if (own) body else if (ex != null) exceptionHelp(ex) else "Dice: " + body.take(180),
            if (src == "Servidor") "Si todo funciona bien, puedes ignorarlo. Si no, toca \"Ver en la consola\" y comparte esa parte."
            else "Si $src funciona bien, ignóralo. Si no, actualízalo o revisa su configuración en Archivos.",
            src, l.num, l.id, body, l.time, fix = if (src == "Servidor") IssueFix.NONE else IssueFix.PLUGINS,
        ))
    }

    /** Con la causa real (la segunda línea o "Caused by") se puede explicar mejor un error genérico. */
    private fun improve(i: Issue, trace: String): Issue? {
        val ex = exRx.find(trace) ?: return null
        rules.firstOrNull { (it.level == IssueLevel.FATAL || it.level == IssueLevel.ERROR) && it.rx.containsMatchIn(trace) }?.let { r ->
            val m = r.rx.find(trace)
            if (r.title.contains("{") || i.title.contains("falló al encender")) return i.copy(meaning = i.meaning.substringBefore(" Causa:") + " Causa: " + fill(r.meaning, m), fix = i.fix)
            return i.copy(level = r.level, title = r.title, meaning = fill(r.meaning, m), solution = r.solution, fix = r.fix)
        }
        return i.copy(meaning = i.meaning.substringBefore(" Causa:") + " Causa: " + exceptionHelp(ex.groupValues[1]))
    }

    private fun put(i: Issue) {
        val old = map[i.key]
        lastKey = i.key
        traceLeft = if (old == null) 30 else 0
        map[i.key] = old?.copy(count = old.count + 1, lastLine = i.line, lineId = i.lineId, time = i.time) ?: i
        while (map.size > 80) map.remove(map.keys.first())
        dirty = true
    }

    val badCount get() = issues.value.count { it.level == IssueLevel.FATAL || it.level == IssueLevel.ERROR }
}
