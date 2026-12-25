package com.lalocf.cubehost.core

import android.os.SystemClock
import com.lalocf.cubehost.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object Http {
    /** PaperMC y Modrinth piden un User-Agent que identifique la app y un contacto. */
    val UA = "LaloCF2/CubeHost/${BuildConfig.VERSION_NAME} (https://github.com/LaloCF2/MC-Server)"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder().header("User-Agent", UA).build()
            var r = chain.proceed(req)
            // Páginas como la de Geyser fallan a ratos: se insiste antes de rendirse
            for (wait in listOf(2000L, 5000L, 10_000L, 15_000L)) {
                if (r.code < 500 || req.method != "GET") break
                r.close(); Thread.sleep(wait); r = chain.proceed(req)
            }
            r
        }
        .build()

    private fun problem(code: Int, url: String) =
        if (code >= 500) "La página ${url.substringAfter("://").substringBefore('/')} está fallando (error $code). No es tu internet: intenta otra vez en unos minutos." else null

    suspend fun bytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException(problem(r.code, url) ?: "HTTP ${r.code} al abrir $url")
            r.body?.bytes() ?: throw IOException("Respuesta vacía de $url")
        }
    }

    suspend fun text(url: String): String = String(bytes(url), Charsets.UTF_8)
    suspend fun json(url: String): JSONObject = JSONObject(text(url))
    suspend fun jsonArray(url: String): JSONArray = JSONArray(text(url))

    /**
     * Descarga a [dest] mostrando progreso. Verifica el hash si se da.
     * [hashAlgo]: "SHA-256", "SHA-512" o "SHA-1".
     */
    suspend fun download(
        url: String,
        dest: File,
        hashAlgo: String? = null,
        expectedHash: String? = null,
        headers: Map<String, String> = emptyMap(),
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val track = Downloads.begin(dest.name.removeSuffix(".part"))
        try {
            downloadInner(url, dest, hashAlgo, expectedHash, headers) { d, t -> Downloads.progress(track, d, t); onProgress(d, t) }
        } finally {
            Downloads.end(track)
        }
    }

    private suspend fun downloadInner(
        url: String,
        dest: File,
        hashAlgo: String?,
        expectedHash: String?,
        headers: Map<String, String>,
        onProgress: (done: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException(problem(r.code, url) ?: "HTTP ${r.code} al descargar ${dest.name}")
            val body = r.body ?: throw IOException("Respuesta vacía")
            val total = body.contentLength()
            val md = if (hashAlgo != null && expectedHash != null) MessageDigest.getInstance(hashAlgo) else null
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    var sum = 0L
                    var last = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md?.update(buf, 0, n)
                        sum += n
                        val now = SystemClock.uptimeMillis()
                        if (now - last > 120) {
                            onProgress(sum, total); last = now
                        }
                    }
                    onProgress(sum, if (total > 0) total else sum)
                }
            }
            if (md != null) {
                val got = md.digest().toHex()
                if (!got.equals(expectedHash, ignoreCase = true)) {
                    part.delete()
                    throw IOException("El archivo ${dest.name} llegó dañado (checksum distinto). Intenta de nuevo.")
                }
            }
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) {
            part.copyTo(dest, overwrite = true); part.delete()
        }
        dest
    }
}

fun ByteArray.toHex(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        sb.append("0123456789abcdef"[v shr 4]).append("0123456789abcdef"[v and 0xf])
    }
    return sb.toString()
}

fun File.sha(algo: String): String {
    val md = MessageDigest.getInstance(algo)
    inputStream().use { ins ->
        val buf = ByteArray(128 * 1024)
        while (true) {
            val n = ins.read(buf); if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().toHex()
}
