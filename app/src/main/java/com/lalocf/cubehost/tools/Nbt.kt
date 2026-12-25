package com.lalocf.cubehost.tools

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Lector mínimo de NBT de Java (level.dat, datos de jugadores). Solo lectura. */
object Nbt {
    fun read(file: File): Map<String, Any?>? = try {
        file.inputStream().use { raw -> read(raw) }
    } catch (_: Exception) {
        null
    }

    @Suppress("UNCHECKED_CAST")
    fun read(raw: InputStream): Map<String, Any?>? {
        val buf = BufferedInputStream(raw)
        buf.mark(2)
        val gz = buf.read() == 0x1f && buf.read() == 0x8b
        buf.reset()
        val inp = DataInputStream(if (gz) GZIPInputStream(buf) else buf)
        val type = inp.readByte().toInt()
        if (type != 10) return null
        inp.readUTF()
        return payload(inp, 10) as Map<String, Any?>
    }

    private fun payload(inp: DataInputStream, type: Int): Any? = when (type) {
        1 -> inp.readByte()
        2 -> inp.readShort()
        3 -> inp.readInt()
        4 -> inp.readLong()
        5 -> inp.readFloat()
        6 -> inp.readDouble()
        7 -> ByteArray(inp.readInt()).also { inp.readFully(it) }
        8 -> inp.readUTF()
        9 -> {
            val t = inp.readByte().toInt()
            val n = inp.readInt()
            List(maxOf(n, 0)) { payload(inp, t) }
        }
        10 -> {
            val m = LinkedHashMap<String, Any?>()
            while (true) {
                val t = inp.readByte().toInt()
                if (t == 0) break
                val name = inp.readUTF()
                m[name] = payload(inp, t)
            }
            m
        }
        11 -> IntArray(inp.readInt()) { inp.readInt() }
        12 -> LongArray(inp.readInt()) { inp.readLong() }
        else -> throw IllegalStateException("tipo NBT $type")
    }

    @Suppress("UNCHECKED_CAST")
    fun Map<String, Any?>.compound(key: String) = this[key] as? Map<String, Any?>
}
