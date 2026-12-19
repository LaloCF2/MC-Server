package com.lalocf.cubehost.server

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import com.lalocf.cubehost.core.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano: evita que Android cierre el servidor,
 * mantiene el Wi-Fi despierto y permite que Bedrock encuentre el servidor en la red local.
 */
class ServerService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var multicast: WifiManager.MulticastLock? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        startForeground(Notifications.ID_SERVER, Notifications.server(this, "CubeHost", "Iniciando servidor…"))
        try {
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CubeHost:server").apply { acquire() }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "CubeHost:wifi").apply { acquire() }
            multicast = wm.createMulticastLock("CubeHost:lan").apply { setReferenceCounted(false); acquire() }
        } catch (e: Exception) {
            ServerManager.system("No se pudieron activar los bloqueos de energía: ${e.message}", LogLevel.WARN)
        }

        scope.launch {
            combine(ServerManager.state, ServerManager.players, ServerManager.restarting) { s, p, r -> Triple(s, p, r) }
                .collect { (state, players, restarting) ->
                    val nm = getSystemService(NotificationManager::class.java)
                    val text = when (state) {
                        ServerState.RUNNING -> if (players.isEmpty()) "Sin jugadores conectados"
                        else "${players.size} conectado(s): " + players.joinToString { it.name }
                        else -> state.label
                    }
                    nm.notify(Notifications.ID_SERVER, Notifications.server(this@ServerService, "Servidor · ${state.label}", text))
                    if ((state == ServerState.STOPPED || state == ServerState.CRASHED) && !restarting) {
                        delay(600)
                        if (!ServerManager.isActive && !ServerManager.restarting.value) stopSelf()
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) ServerManager.stop()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        try { wake?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        try { wifi?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        try { multicast?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.lalocf.cubehost.STOP"
    }
}
