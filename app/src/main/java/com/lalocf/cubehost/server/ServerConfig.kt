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
            p["view-distance"] = "6"
            p["simulation-distance"] = "4"
            p["online-mode"] = "true"
            p["enforce-secure-profile"] = "false"
            p["spawn-protection"] = "0"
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

    fun patch(bedrockPort: Int): List<String> {
        val f = file
        if (!f.exists()) return emptyList()
        val changes = mutableListOf<String>()
        if (YamlPatch.set(f, "bedrock.port", bedrockPort.toString())) changes += "puerto Bedrock $bedrockPort"
        if (floodgateInstalled) {
            val a = YamlPatch.set(f, "remote.auth-type", "floodgate")
            val b = YamlPatch.set(f, "java.auth-type", "floodgate")
            if (a || b) changes += "auth-type floodgate"
        }
        // Evita que Bedrock se congele al abrir el chat de comandos (recomendado por Geyser)
        if (YamlPatch.set(f, "command-suggestions", "false") || YamlPatch.set(f, "gameplay.command-suggestions", "false")) {
            changes += "command-suggestions off"
        }
        return changes
    }
}
