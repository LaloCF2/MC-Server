package com.lalocf.cubehost.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import com.lalocf.cubehost.App
import com.lalocf.cubehost.MainActivity
import com.lalocf.cubehost.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Todo lo que se descarga (Java, Paper, Geyser, plugins, mundos, el convertidor…) se anota aquí.
 * Mientras haya algo bajando, [DownloadService] mantiene la app viva con una notificación de progreso,
 * así las descargas siguen aunque cierres la app o apagues la pantalla.
 */
object Downloads {
    data class Item(val id: Long, val name: String, val done: Long = 0, val total: Long = 0)

    val active = MutableStateFlow<List<Item>>(emptyList())
    private val ids = AtomicLong()

    fun begin(name: String): Long {
        val id = ids.incrementAndGet()
        active.update { it + Item(id, name) }
        DownloadService.ensure()
        return id
    }

    fun progress(id: Long, done: Long, total: Long) {
        active.update { l -> l.map { if (it.id == id) it.copy(done = done, total = total) else it } }
    }

    fun end(id: Long) {
        active.update { l -> l.filterNot { it.id == id } }
    }

    /** Para tareas largas que no son una descarga (instalar, convertir…). */
    suspend fun <T> keepAlive(name: String, block: suspend () -> T): T {
        val id = begin(name)
        try {
            return block()
        } finally {
            end(id)
        }
    }
}

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        startForeground(ID, build(this, "Descargando…", "", 0, 0))
        try {
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CubeHost:downloads").apply { acquire(2 * 60 * 60 * 1000L) }
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "CubeHost:downloads").apply { acquire() }
        } catch (_: Exception) {
        }
        scope.launch {
            Downloads.active.collect { list ->
                val nm = getSystemService(NotificationManager::class.java)
                if (list.isEmpty()) {
                    delay(1500)
                    if (Downloads.active.value.isEmpty()) {
                        stopForeground(true)
                        stopSelf()
                    }
                    return@collect
                }
                val first = list.first()
                val title = if (list.size == 1) "Descargando ${first.name}" else "Descargando ${list.size} cosas"
                val pct = if (first.total > 0) (first.done * 100 / first.total).toInt() else -1
                val text = buildString {
                    append(first.name)
                    if (first.total > 0) append(" · ${Fmt.bytes(first.done)} de ${Fmt.bytes(first.total)}")
                    if (list.size > 1) append(" (+${list.size - 1} más)")
                }
                nm.notify(ID, build(this@DownloadService, title, text, pct, list.size))
                delay(700) // no saturar el sistema de notificaciones
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        scope.cancel()
        try { wake?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        try { wifi?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    companion object {
        private const val CH = "downloads"
        private const val ID = 1004

        fun ensure() {
            try {
                val ctx = App.ctx
                ctx.startForegroundService(Intent(ctx, DownloadService::class.java))
            } catch (_: Exception) {
                // Si Android no deja, la descarga sigue igual mientras la app esté abierta
            }
        }

        private fun createChannel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CH, "Descargas", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progreso de descargas y actualizaciones en segundo plano"
                    setShowBadge(false)
                },
            )
        }

        private fun build(ctx: Context, title: String, text: String, pct: Int, count: Int): Notification {
            val open = PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(ctx, CH)
                .setSmallIcon(R.drawable.ic_stat_cube)
                .setColor(Color.parseColor("#60A5FA"))
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, pct.coerceAtLeast(0), pct < 0)
                .apply { if (count > 1) setNumber(count) }
                .setContentIntent(open)
                .build()
        }
    }
}
