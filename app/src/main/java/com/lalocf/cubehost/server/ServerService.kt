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
import com.lalocf.cubehost.remote.RemoteHost
import com.lalocf.cubehost.remote.RemoteStore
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
        startForeground(Notifications.ID_SERVER, Notifications.server(this, "CubeHost", if (ServerManager.isActive) "Iniciando servidor…" else "Listo", ServerManager.isActive))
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
            combine(ServerManager.state, ServerManager.players, ServerManager.restarting, RemoteStore.state, Planner.plan) { s, p, r, _, _ -> Triple(s, p, r) }
                .collect { (state, players, restarting) ->
                    if (RemoteStore.current.using.isNotEmpty()) { stopSelf(); return@collect }
                    val nm = getSystemService(NotificationManager::class.java)
                    val text = when (state) {
                        ServerState.RUNNING -> if (players.isEmpty()) "Sin jugadores conectados"
                        else "${players.size} conectado(s): " + players.joinToString { it.name }
                        else -> if (RemoteHost.listening && !ServerManager.isActive) "Listo para encenderlo a distancia" else if (Planner.plan.value.on && !ServerManager.isActive) "Se enciende solo a las ${com.lalocf.cubehost.core.Fmt.clock(Planner.plan.value.from)}" else state.label
                    }
                    nm.notify(Notifications.ID_SERVER, Notifications.server(this@ServerService, "Servidor · ${state.label}", text, ServerManager.isActive))
                    if ((state == ServerState.STOPPED || state == ServerState.CRASHED) && !restarting) {
                        delay(600)
                        if (!ServerManager.isActive && !ServerManager.restarting.value && !Planner.standby) stopSelf()
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) ServerManager.stop()
        // Mientras escucha órdenes a distancia, Android lo vuelve a abrir si lo cierra
        return if (Planner.standby) START_STICKY else START_NOT_STICKY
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

        /** Deja la app viva con el servidor apagado, para que otro aparato lo pueda encender. */
        fun ensure(ctx: Context) = try {
            ctx.startForegroundService(Intent(ctx, ServerService::class.java)); true
        } catch (_: Exception) {
            false
        }
    }
}
