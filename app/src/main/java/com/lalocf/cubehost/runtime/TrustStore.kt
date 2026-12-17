package com.lalocf.cubehost.runtime

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate

/**
 * Crea un archivo de certificados (formato JKS) con los certificados que ya confía Android.
 * Java lo usa para las conexiones HTTPS del servidor (descargas de Mojang, Geyser, etc).
 */
object TrustStore {
    const val PASSWORD = "changeit"

    fun build(out: File): Int {
        val ks = KeyStore.getInstance("AndroidCAStore")
        ks.load(null)
        val certs = mutableListOf<Pair<String, X509Certificate>>()
        val used = HashSet<String>()
        for (alias in ks.aliases().toList()) {
            val c = ks.getCertificate(alias) as? X509Certificate ?: continue
            var a = alias.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
            while (!used.add(a)) a += "_"
            certs += a to c
        }
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).use { dos ->
            dos.writeInt(0xFEEDFEED.toInt())
            dos.writeInt(2)
            dos.writeInt(certs.size)
            val now = System.currentTimeMillis()
            for ((alias, c) in certs) {
                dos.writeInt(2) // entrada de certificado confiable
                dos.writeUTF(alias)
                dos.writeLong(now)
                dos.writeUTF("X.509")
                val enc = c.encoded
                dos.writeInt(enc.size)
                dos.write(enc)
            }
        }
        val body = bos.toByteArray()
        val md = MessageDigest.getInstance("SHA-1")
        for (ch in PASSWORD) {
            md.update((ch.code shr 8).toByte()); md.update(ch.code.toByte())
        }
        md.update("Mighty Aphrodite".toByteArray(Charsets.UTF_8))
        md.update(body)
        out.parentFile?.mkdirs()
        out.outputStream().use { it.write(body); it.write(md.digest()) }
        return certs.size
    }
}
