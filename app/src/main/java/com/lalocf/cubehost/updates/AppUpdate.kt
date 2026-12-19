package com.lalocf.cubehost.updates

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.lalocf.cubehost.App
import com.lalocf.cubehost.BuildConfig
import com.lalocf.cubehost.core.Http
import com.lalocf.cubehost.core.VersionCmp
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Actualizaciones de la propia app: revisa el último release de GitHub (LaloCF2/MC-Server).
 * El APK lo baja el administrador de descargas de Android, que sigue en segundo plano y al terminar
 * deja una notificación que abre el instalador.
 */
object AppUpdate {
    private const val REPO = "LaloCF2/MC-Server"

    data class Release(val version: String, val notes: String, val apkUrl: String, val pageUrl: String, val size: Long)

    val available = MutableStateFlow<Release?>(null)
    val current: String get() = BuildConfig.VERSION_NAME

    suspend fun check(): Release? {
        val o = try {
            Http.json("https://api.github.com/repos/$REPO/releases/latest")
        } catch (e: Exception) {
            if (e.message?.contains("404") == true) { available.value = null; return null } else throw e
        }
        val tag = o.optString("tag_name").removePrefix("v")
        val assets = o.optJSONArray("assets")
        var apk: Pair<String, Long>? = null
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) apk = a.optString("browser_download_url") to a.optLong("size")
        }
        val rel = if (tag.isNotBlank() && apk != null && VersionCmp.compare(tag, current) > 0)
            Release(tag, o.optString("body").take(1500), apk.first, o.optString("html_url"), apk.second) else null
        available.value = rel
        return rel
    }

    /** Baja el APK con el administrador de descargas del sistema (sigue aunque cierres la app). */
    fun download(rel: Release) {
        val ctx = App.ctx
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(rel.apkUrl))
            .setTitle("CubeHost ${rel.version}")
            .setDescription("Toca al terminar para instalar")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "CubeHost-${rel.version}.apk")
        dm.enqueue(req)
    }
}
