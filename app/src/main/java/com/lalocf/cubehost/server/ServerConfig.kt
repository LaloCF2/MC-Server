package com.lalocf.cubehost.server

import com.lalocf.cubehost.core.AppPaths
import java.io.File

/** Lee y escribe server.properties respetando comentarios y el orden original. */
class PropertiesFile(val file: File = File(AppPaths.serverDir, "server.properties")) {
    private class Line(val raw: String, val key: String?, var value: String?)

    private val lines = mutableListOf<Line>()

    init {
        if (file.exists()) {
            file.readLines(Charsets.UTF_8).forEach { raw ->
                val t = raw.trimStart()
                if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) {
                    lines += Line(raw, null, null)
                } else {
                    val idx = findSep(t)
                    if (idx < 0) lines += Line(raw, unescape(t), "")
                    else lines += Line(raw, unescape(t.substring(0, idx).trim()), unescape(t.substring(idx + 1).trimStart()))
                }
            }
        }
    }

    private fun findSep(s: String): Int {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\') { i += 2; continue }
            if (c == '=' || c == ':') return i
            i++
        }
        return -1
    }

    val exists get() = file.exists()

    operator fun get(key: String): String? = lines.lastOrNull { it.key == key }?.value

    operator fun set(key: String, value: String) {
        val l = lines.lastOrNull { it.key == key }
        if (l != null) l.value = value else lines += Line("", key, value)
    }

    fun entries(): List<Pair<String, String>> = lines.filter { it.key != null }.map { it.key!! to (it.value ?: "") }

    fun save() {
        file.parentFile?.mkdirs()
        val sb = StringBuilder()
        for (l in lines) {
            if (l.key == null) sb.append(l.raw) else sb.append(escapeKey(l.key)).append('=').append(escapeValue(l.value ?: ""))
            sb.append('\n')
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
    }

    companion object {
        fun unescape(s: String): String {
            if (!s.contains('\\')) return s
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    val n = s[i + 1]
                    when (n) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'u' -> if (i + 5 < s.length) {
                            s.substring(i + 2, i + 6).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 6; continue
                        }
                        else -> sb.append(n)
                    }
                    i += 2
                } else {
                    sb.append(c); i++
                }
            }
            return sb.toString()
        }

        private fun escapeKey(k: String) = k.replace("=", "\\=").replace(":", "\\:")

        fun escapeValue(v: String): String {
            val sb = StringBuilder()
            for (c in v) {
                when {
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c.code > 0x7e || c.code < 0x20 -> sb.append(String.format("\\u%04x", c.code))
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        /** Valores iniciales para un servidor en teléfono. */
        fun writeDefaults(motd: String, maxPlayers: Int) {
            val p = PropertiesFile()
            if (p.exists) return
            p["motd"] = motd
            p["server-port"] = "25565"
            p["max-players"] = maxPlayers.toString()
            val power = com.lalocf.cubehost.core.PowerProfile.current
            p["view-distance"] = power.viewDistance.coerceAtMost(8).toString()
            p["simulation-distance"] = power.simulationDistance.toString()
            p["online-mode"] = "true"
            p["enforce-secure-profile"] = "false"
            p["spawn-protection"] = "0"
            // Minecraft 26.3 la trae encendida de fábrica y así no entraría nadie
            p["white-list"] = "false"
            p["network-compression-threshold"] = "256"
            p["difficulty"] = "normal"
            p.save()
        }
    }
}

/**
 * Cambia valores en archivos YAML simples sin perder comentarios.
 * La ruta es por puntos: "bedrock.port".
 */
object YamlPatch {
    private val keyLine = Regex("""^(\s*)([A-Za-z0-9_\-]+):(\s*)(.*)$""")

    fun set(file: File, path: String, value: String): Boolean {
        if (!file.exists()) return false
        val lines = file.readLines().toMutableList()
        val stack = ArrayList<Pair<Int, String>>()
        var changed = false
        for (i in lines.indices) {
            val l = lines[i]
            if (l.isBlank() || l.trimStart().startsWith("#") || l.trimStart().startsWith("-")) continue
            val m = keyLine.find(l) ?: continue
            val indent = m.groupValues[1].length
            val key = m.groupValues[2]
            val rest = m.groupValues[4]
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
            val full = (stack.map { it.second } + key).joinToString(".")
            if (full == path) {
                val comment = rest.indexOf(" #").takeIf { it >= 0 && !rest.startsWith("\"") }?.let { rest.substring(it) } ?: ""
                val newLine = "${m.groupValues[1]}$key: $value$comment"
                if (newLine != l) {
                    lines[i] = newLine; changed = true
                }
            }
            if (rest.isBlank() || rest.trimStart().startsWith("#")) stack += indent to key
        }
        if (changed) file.writeText(lines.joinToString("\n") + "\n")
        return changed
    }

    /** Como [set], pero si la clave no existe la agrega dentro de su sección (o crea las secciones). */
    fun ensure(file: File, path: String, value: String): Boolean {
        if (!file.exists()) return false
        if (get(file, path) != null) return set(file, path, value)
        val parts = path.split('.')
        val lines = file.readLines().toMutableList()
        // Buscar la sección padre más profunda que exista
        var depth = parts.size - 1
        var insertAt = -1
        var indent = 0
        while (depth > 0) {
            val found = findSection(lines, parts.take(depth))
            if (found != null) {
                insertAt = found.first; indent = found.second; break
            }
            depth--
        }
        val newLines = mutableListOf<String>()
        val childIndent = if (insertAt >= 0) indent + 2 else 0
        for (i in depth until parts.size) {
            val pad = " ".repeat(childIndent + (i - depth) * 2)
            newLines += if (i == parts.size - 1) "$pad${parts[i]}: $value" else "$pad${parts[i]}:"
        }
        if (insertAt >= 0) lines.addAll(insertAt + 1, newLines) else lines.addAll(newLines)
        file.writeText(lines.joinToString("\n") + "\n")
        return true
    }

    /** Devuelve (línea, sangría) de la sección indicada. */
    private fun findSection(lines: List<String>, path: List<String>): Pair<Int, Int>? {
        val target = path.joinToString(".")
        val stack = ArrayList<Pair<Int, String>>()
        for ((i, l) in lines.withIndex()) {
            if (l.isBlank() || l.trimStart().startsWith("#") || l.trimStart().startsWith("-")) continue
            val m = keyLine.find(l) ?: continue
            val ind = m.groupValues[1].length
            val key = m.groupValues[2]
            val rest = m.groupValues[4]
            while (stack.isNotEmpty() && stack.last().first >= ind) stack.removeAt(stack.size - 1)
            val full = (stack.map { it.second } + key).joinToString(".")
            if (full == target && (rest.isBlank() || rest.trimStart().startsWith("#"))) return i to ind
            if (rest.isBlank() || rest.trimStart().startsWith("#")) stack += ind to key
        }
        return null
    }

    fun get(file: File, path: String): String? {
        if (!file.exists()) return null
        val stack = ArrayList<Pair<Int, String>>()
        for (l in file.readLines()) {
            if (l.isBlank() || l.trimStart().startsWith("#")) continue
            val m = keyLine.find(l) ?: continue
            val indent = m.groupValues[1].length
            val key = m.groupValues[2]
            val rest = m.groupValues[4]
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
            val full = (stack.map { it.second } + key).joinToString(".")
            if (full == path) return rest.substringBefore(" #").trim().trim('"', '\'')
            if (rest.isBlank()) stack += indent to key
        }
        return null
    }
}

/** Ajustes automáticos de Geyser para que Bedrock pueda entrar sin pelearse con la configuración. */
object GeyserConfig {
    val file get() = File(AppPaths.pluginsDir, "Geyser-Spigot/config.yml")
    val floodgateInstalled get() = File(AppPaths.pluginsDir, "floodgate-spigot.jar").exists()
    val geyserInstalled get() = File(AppPaths.pluginsDir, "Geyser-Spigot.jar").exists()

    fun patch(bedrockPort: Int, online: Boolean): List<String> {
        val f = file
        if (!f.exists()) return emptyList()
        val changes = mutableListOf<String>()
        if (YamlPatch.set(f, "bedrock.port", bedrockPort.toString())) changes += "puerto Bedrock $bedrockPort"
        // Escuchar en todas las redes (Wi-Fi, zona Wi-Fi, VPN)
        if (YamlPatch.set(f, "bedrock.address", "0.0.0.0")) changes += "escucha en todas las redes"
        if (floodgateInstalled) {
            val a = YamlPatch.set(f, "remote.auth-type", "floodgate")
            val b = YamlPatch.set(f, "java.auth-type", "floodgate")
            if (a || b) changes += "auth-type floodgate"
        }
        // Evita que Bedrock se congele al abrir el chat de comandos (recomendado por Geyser)
        if (YamlPatch.set(f, "command-suggestions", "false") || YamlPatch.set(f, "gameplay.command-suggestions", "false")) {
            changes += "command-suggestions off"
        }
        // Modo en línea: el servicio de señalización de Geyser ayuda a entrar desde fuera de casa,
        // incluso sin abrir puertos en el router ("assisted joins").
        val mode = if (online) "hybrid" else "builtin"
        if (YamlPatch.ensure(f, "bedrock.signaling.mode", mode)) changes += "señalización $mode"
        if (YamlPatch.ensure(f, "advanced.nxs.assisted-joins", online.toString())) changes += "entradas asistidas ${if (online) "sí" else "no"}"
        if (online) {
            val st = com.lalocf.cubehost.core.Settings.current
            // Conservar la misma dirección entre reinicios (no darse de baja al apagar)
            if (YamlPatch.ensure(f, "advanced.nxs.deregister-on-shutdown", "false")) changes += "dirección en línea fija entre reinicios"
            val cc = st.nxsCountry.trim().uppercase()
            if (cc.length == 2 && cc.all { it in 'A'..'Z' }) {
                if (YamlPatch.ensure(f, "advanced.nxs.location", "{country: $cc}")) changes += "país $cc para el servicio en línea"
            }
            if (st.nxsToken.isNotBlank()) {
                val tok = "\"" + st.nxsToken.trim().replace("\"", "") + "\""
                if (YamlPatch.ensure(f, "bedrock.signaling.nxs.token", tok)) changes += "token del servicio en línea"
            }
        }
        // Con el puerto del módem abierto, Geyser también debe anunciar la dirección de internet
        val cur = com.lalocf.cubehost.core.Settings.current
        val key = "bedrock.signaling.advertise-addresses"
        val now = YamlPatch.get(f, key)
        val d = com.lalocf.cubehost.tools.Upnp.state.value.door
        if (cur.openPorts && d != null && !d.hidden && d.ip.isNotEmpty()) {
            val v = "[\"${d.lan}\", \"${d.ip}\"]"
            // Vacío es una lista escrita a mano: no se toca
            if (now == null || now.startsWith("[")) {
                if (YamlPatch.ensure(f, key, v)) changes += "dirección de internet"
                com.lalocf.cubehost.core.Settings.update { it.copy(doorLine = v) }
            }
        } else if (cur.doorLine.isNotEmpty() && now == cur.doorLine) {
            YamlPatch.set(f, key, "[]")
            com.lalocf.cubehost.core.Settings.update { it.copy(doorLine = "") }
        }
        return changes
    }
}

/** Ayuda para la lista blanca (el error "You are not whitelisted on this server!"). */
object Whitelist {
    /** Una sola vez: si quedó encendida de fábrica y sin nadie permitido, se apaga para que puedan entrar. */
    fun openOnce(): String? {
        val mark = File(com.lalocf.cubehost.core.AppPaths.root, "lista-revisada")
        if (mark.exists()) return null
        val p = PropertiesFile()
        if (!p.exists) return null
        runCatching { mark.createNewFile() }
        val f = File(com.lalocf.cubehost.core.AppPaths.serverDir, "whitelist.json")
        val empty = runCatching { org.json.JSONArray(f.readText()).length() == 0 }.getOrDefault(true)
        if (p["white-list"] != "true" || !empty) return null
        p["white-list"] = "false"; p.save()
        return "Minecraft había encendido la lista blanca sin nadie permitido: se apagó para que puedan entrar tus amigos. La puedes activar en Jugadores → Permitidos."
    }

    fun enabled(): Boolean = if (ServerManager.remote) com.lalocf.cubehost.remote.RemoteClient.lists.value.whitelist else PropertiesFile()["white-list"] == "true"

    fun disable() {
        if (ServerManager.isActive) ServerManager.send("whitelist off")
        if (ServerManager.remote) return
        val p = PropertiesFile()
        if (p.exists) {
            p["white-list"] = "false"; p.save()
        }
        ServerManager.whitelistKick.value = null
    }

    fun enable() {
        if (ServerManager.isActive) ServerManager.send("whitelist on")
        if (ServerManager.remote) return
        val p = PropertiesFile()
        p["white-list"] = "true"; p.save()
    }

    /** Agrega al jugador. Los de Bedrock se agregan con Floodgate (por gamertag). Devuelve el mensaje para el usuario. */
    fun allow(k: WhitelistKick): String {
        if (!ServerManager.isActive) return "Enciende el servidor para agregar a ${k.name}"
        ServerManager.send(if (k.bedrock) "fwhitelist add ${k.name}" else "whitelist add ${k.name}")
        ServerManager.whitelistKick.value = null
        return "${k.name} ya puede entrar. Que lo intente de nuevo."
    }
}
