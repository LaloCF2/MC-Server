package com.lalocf.cubehost.runtime

import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal fun InputStream.readFully(buf: ByteArray, off: Int = 0, len: Int = buf.size): Boolean {
    var read = 0
    while (read < len) {
        val n = read(buf, off + read, len - read)
        if (n < 0) {
            if (read == 0) return false
            throw EOFException("Archivo incompleto")
        }
        read += n
    }
    return true
}

internal fun InputStream.skipFully(count: Long) {
    var left = count
    val tmp = ByteArray(16 * 1024)
    while (left > 0) {
        val s = skip(left)
        if (s > 0) {
            left -= s; continue
        }
        val n = read(tmp, 0, minOf(tmp.size.toLong(), left).toInt())
        if (n < 0) throw EOFException("Archivo incompleto")
        left -= n
    }
}

/** Limita la lectura a [limit] bytes sin cerrar el stream de abajo. */
internal class BoundedInputStream(input: InputStream, private var limit: Long) : FilterInputStream(input) {
    override fun read(): Int {
        if (limit <= 0) return -1
        val r = super.read()
        if (r >= 0) limit--
        return r
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (limit <= 0) return -1
        val n = super.read(b, off, minOf(len.toLong(), limit).toInt())
        if (n > 0) limit -= n
        return n
    }

    override fun skip(n: Long): Long {
        val s = super.skip(minOf(n, limit))
        if (s > 0) limit -= s
        return s
    }

    override fun available(): Int = minOf(super.available().toLong(), limit).toInt()
    override fun close() { /* no cerrar el stream padre */ }
}

/** Lee el data.tar.* de un paquete .deb (formato ar). */
object DebReader {
    fun openData(deb: File): InputStream {
        val ins = BufferedInputStream(FileInputStream(deb), 1 shl 16)
        val magic = ByteArray(8)
        if (!ins.readFully(magic) || String(magic, Charsets.US_ASCII) != "!<arch>\n") {
            ins.close(); throw IOException("${deb.name} no es un paquete .deb válido")
        }
        val hdr = ByteArray(60)
        while (true) {
            if (!ins.readFully(hdr)) {
                ins.close(); throw IOException("No se encontró data.tar dentro de ${deb.name}")
            }
            val name = String(hdr, 0, 16, Charsets.US_ASCII).trim().removeSuffix("/")
            val size = String(hdr, 48, 10, Charsets.US_ASCII).trim().toLong()
            if (name.startsWith("data.tar")) {
                val bounded = BoundedInputStream(ins, size)
                return when {
                    name.endsWith(".xz") -> XZInputStream(bounded)
                    name.endsWith(".gz") -> GZIPInputStream(bounded, 1 shl 16)
                    name.endsWith(".zst") -> throw IOException("El paquete usa compresión zstd, que aún no es compatible")
                    else -> bounded
                }
            }
            ins.skipFully(size + (size and 1L))
        }
    }
}

class TarEntry(val name: String, val type: Char, val size: Long, val mode: Int, val linkName: String) {
    val isFile get() = type == '0' || type == '\u0000' || type == '7'
    val isDir get() = type == '5'
    val isSymlink get() = type == '2'
    val isHardLink get() = type == '1'
}

/** Lector de tar sencillo (ustar + nombres largos GNU + pax). */
class TarReader(private val ins: InputStream) {
    private var remaining = 0L
    private var padding = 0L

    private fun cstr(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end] != 0.toByte()) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    private fun num(b: ByteArray, off: Int, len: Int): Long {
        if ((b[off].toInt() and 0x80) != 0) {
            var v = (b[off].toLong() and 0x7f)
            for (i in off + 1 until off + len) v = (v shl 8) or (b[i].toLong() and 0xff)
            return v
        }
        val s = cstr(b, off, len).trim()
        return if (s.isEmpty()) 0 else s.toLong(8)
    }

    private fun readBytes(n: Long): ByteArray {
        val arr = ByteArray(n.toInt())
        ins.readFully(arr)
        return arr
    }

    private fun parsePax(data: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        var i = 0
        while (i < data.size) {
            var sp = i
            while (sp < data.size && data[sp] != ' '.code.toByte()) sp++
            val len = String(data, i, sp - i, Charsets.US_ASCII).toIntOrNull() ?: break
            if (len <= 0 || i + len > data.size) break
            val rec = String(data, sp + 1, i + len - sp - 2, Charsets.UTF_8)
            val eq = rec.indexOf('=')
            if (eq > 0) out[rec.substring(0, eq)] = rec.substring(eq + 1)
            i += len
        }
        return out
    }

    fun next(): TarEntry? {
        ins.skipFully(remaining + padding)
        remaining = 0; padding = 0
        var longName: String? = null
        var longLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        val h = ByteArray(512)
        while (true) {
            if (!ins.readFully(h)) return null
            if (h.all { it == 0.toByte() }) return null
            val type = (h[156].toInt() and 0xff).toChar()
            val size = num(h, 124, 12)
            val pad = (512 - size % 512) % 512
            when (type) {
                'L' -> { longName = cstr(readBytes(size), 0, size.toInt()); ins.skipFully(pad); continue }
                'K' -> { longLink = cstr(readBytes(size), 0, size.toInt()); ins.skipFully(pad); continue }
                'x' -> {
                    val m = parsePax(readBytes(size)); ins.skipFully(pad)
                    paxPath = m["path"]; paxLink = m["linkpath"]; continue
                }
                'g' -> { ins.skipFully(size + pad); continue }
            }
            var name = cstr(h, 0, 100)
            if (String(h, 257, 5, Charsets.US_ASCII) == "ustar") {
                val prefix = cstr(h, 345, 155)
                if (prefix.isNotEmpty()) name = "$prefix/$name"
            }
            name = paxPath ?: longName ?: name
            val link = paxLink ?: longLink ?: cstr(h, 157, 100)
            val mode = num(h, 100, 8).toInt()
            val e = TarEntry(name, type, size, mode, link)
            remaining = if (e.isFile) size else size
            padding = pad
            return e
        }
    }

    fun copyTo(out: OutputStream) {
        val buf = ByteArray(64 * 1024)
        while (remaining > 0) {
            val n = ins.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n < 0) throw EOFException("Archivo incompleto")
            out.write(buf, 0, n)
            remaining -= n
        }
    }
}

object Zips {
    /** Comprime carpetas dentro de [base] (por nombre) en [out]. */
    fun zipDirs(base: File, names: List<String>, out: File, onFile: (String) -> Unit = {}) {
        out.parentFile?.mkdirs()
        ZipOutputStream(out.outputStream().buffered(1 shl 16)).use { zos ->
            zos.setLevel(5)
            zos.setComment("worlds=" + names.joinToString(","))
            for (n in names) {
                val dir = File(base, n)
                if (!dir.exists()) continue
                dir.walkTopDown().forEach { f ->
                    val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
                    if (f.isDirectory) {
                        zos.putNextEntry(ZipEntry("$rel/")); zos.closeEntry()
                    } else if (f.name != "session.lock") {
                        onFile(rel)
                        zos.putNextEntry(ZipEntry(rel).apply { time = f.lastModified() })
                        f.inputStream().use { it.copyTo(zos, 64 * 1024) }
                        zos.closeEntry()
                    }
                }
            }
        }
    }

    /** Lista las carpetas principales de un zip. */
    fun topLevelDirs(zip: File): Set<String> {
        val out = LinkedHashSet<String>()
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val first = e.name.trimStart('/').substringBefore('/')
                if (first.isNotEmpty() && e.name.contains('/')) out += first
            }
        }
        return out
    }

    /**
     * Extrae [input] en [dest]. Si [stripPrefix] no es null se quita ese prefijo de cada ruta.
     * Protegido contra rutas que intentan salir de la carpeta (zip-slip).
     */
    fun unzip(input: InputStream, dest: File, stripPrefix: String? = null, onFile: (String) -> Unit = {}) {
        val canon = dest.canonicalPath
        ZipInputStream(input.buffered(1 shl 16)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                var name = e.name.replace('\\', '/').trimStart('/')
                if (stripPrefix != null) {
                    if (!name.startsWith(stripPrefix)) continue
                    name = name.removePrefix(stripPrefix).trimStart('/')
                }
                if (name.isEmpty()) continue
                val f = File(dest, name)
                if (!f.canonicalPath.startsWith(canon)) continue
                if (e.isDirectory) {
                    f.mkdirs()
                } else {
                    onFile(name)
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zis.copyTo(it, 64 * 1024) }
                }
            }
        }
    }
}
