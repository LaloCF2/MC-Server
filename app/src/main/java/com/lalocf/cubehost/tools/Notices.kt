package com.lalocf.cubehost.tools

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import com.lalocf.cubehost.core.AppPaths
import com.lalocf.cubehost.runtime.JavaRuntime
import com.lalocf.cubehost.runtime.WebRtcNatives
import com.lalocf.cubehost.server.GeyserConfig
import com.lalocf.cubehost.server.ServerManager
import com.lalocf.cubehost.server.ServerState

enum class NoticeLevel { OK, INFO, WARN, BAD }

/** Acción que se puede tocar desde un aviso. */
enum class NoticeAction { BATTERY, BACKGROUND, APP_SETTINGS, NATIVES, CONNECTION, PLUGINS, RESTART, DIAGNOSTICS, WHITELIST_OFF, ALLOW_LAST, PROBLEMS, NONE }

data class Notice(
    val id: String,
    val level: NoticeLevel,
    val title: String,
    val text: String,
    val action: NoticeAction = NoticeAction.NONE,
    val actionLabel: String = "",
)

data class PowerStatus(
    /** true = Android NO limita la batería de CubeHost (lo que queremos). */
    val ignoringOptimizations: Boolean,
    /** true = el usuario puso "Restringido" en el uso de batería de la app. */
    val backgroundRestricted: Boolean,
    val notificationsEnabled: Boolean,
)

object Notices {
    fun power(ctx: Context): PowerStatus {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val restricted = if (Build.VERSION.SDK_INT >= 28) am.isBackgroundRestricted else false
        return PowerStatus(
            ignoringOptimizations = pm.isIgnoringBatteryOptimizations(ctx.packageName),
            backgroundRestricted = restricted,
            notificationsEnabled = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
        )
    }

    fun batteryTemp(ctx: Context): Float? {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    }

    fun freeSpaceMb(): Long = try {
        StatFs(AppPaths.root.path).availableBytes / 1024 / 1024
    } catch (e: Exception) {
        -1
    }

    /** Lista de avisos para mostrar en Inicio y en Diagnóstico. */
    fun compute(ctx: Context): List<Notice> {
        val out = mutableListOf<Notice>()
        val p = power(ctx)
        if (!p.ignoringOptimizations) {
            out += Notice(
                "battery", NoticeLevel.WARN, "Optimización de batería activa",
                "Android puede pausar o cerrar el servidor con la pantalla apagada. Toca Permitir y acepta.",
                NoticeAction.BATTERY, "Permitir",
            )
        }
        if (p.backgroundRestricted) {
            out += Notice(
                "restricted", NoticeLevel.BAD, "Batería restringida para CubeHost",
                "En Ajustes → Apps → CubeHost → Batería elige \"Sin restricciones\".",
                NoticeAction.APP_SETTINGS, "Abrir ajustes",
            )
        }
        if (!p.notificationsEnabled) {
            out += Notice(
                "notif", NoticeLevel.INFO, "Notificaciones desactivadas",
                "Sin la notificación del servidor Android lo cierra más fácil y no verás avisos de actualizaciones.",
                NoticeAction.APP_SETTINGS, "Activar",
            )
        }
        ServerManager.whitelistKick.value?.takeIf { System.currentTimeMillis() - it.time < 15 * 60_000 }?.let { k ->
            out += Notice(
                "wlkick", NoticeLevel.BAD, "${k.name} no pudo entrar",
                "La lista blanca lo sacó (\"You are not whitelisted\"). Permítele entrar o desactiva la lista blanca.",
                NoticeAction.ALLOW_LAST, "Permitir",
            )
        }
        if (com.lalocf.cubehost.server.Whitelist.enabled()) {
            out += Notice(
                "whitelist", NoticeLevel.WARN, "La lista blanca está activa",
                "Solo pueden entrar los jugadores permitidos. Si tus amigos ven \"You are not whitelisted\", desactívala.",
                NoticeAction.WHITELIST_OFF, "Desactivar",
            )
        }
        if (ServerManager.state.value == ServerState.RUNNING && ServerManager.strictNat) {
            out += Notice(
                "nat", NoticeLevel.INFO, "Tu internet usa NAT estricta",
                "Geyser detectó varias IP públicas. En casa funciona normal, pero para jugar desde fuera usa una VPN (Tailscale/ZeroTier).",
                NoticeAction.CONNECTION, "Ver formas",
            )
        }
        if (JavaRuntime.info.value == null) {
            out += Notice("java", NoticeLevel.BAD, "Java no está instalado", "Instálalo desde Ajustes → Java.", NoticeAction.DIAGNOSTICS, "Revisar")
        }
        if (GeyserConfig.geyserInstalled && !WebRtcNatives.installed) {
            out += Notice(
                "natives", NoticeLevel.BAD, "Bedrock no podrá entrar todavía",
                "Falta la librería WebRTC (NetherNet) que usa Bedrock 26.60 o más nuevo.",
                NoticeAction.NATIVES, "Descargar",
            )
        }
        ServerManager.bedrockProblem.value?.let {
            out += Notice("nethernet", NoticeLevel.BAD, "Geyser no pudo abrir la entrada de Bedrock", it.take(220), NoticeAction.DIAGNOSTICS, "Diagnosticar")
        }
        if (!GeyserConfig.geyserInstalled) {
            out += Notice(
                "geyser", NoticeLevel.INFO, "Geyser no está instalado",
                "Sin Geyser solo pueden entrar jugadores de Java.", NoticeAction.PLUGINS, "Instalar",
            )
        }
        val ips = NetTools.localAddresses()
        if (ips.isEmpty()) {
            out += Notice("net", NoticeLevel.WARN, "Sin red local", "Conéctate a un Wi-Fi o activa la zona Wi-Fi para que tus amigos entren.", NoticeAction.CONNECTION, "Ver opciones")
        }
        batteryTemp(ctx)?.let { t ->
            if (t >= 43f) out += Notice("hot", NoticeLevel.WARN, "El teléfono está caliente (${t.toInt()} °C)", "Quita la funda o déjalo en un lugar fresco. El modo Fresco (Ajustes → Energía) ayuda mucho.")
        }
        val free = freeSpaceMb()
        if (free in 0..1500) {
            out += Notice("space", NoticeLevel.WARN, "Poco espacio libre (${free} MB)", "Borra respaldos viejos en Mundos para evitar que el mundo se dañe.")
        }
        if (ServerManager.state.value == ServerState.CRASHED) {
            out += Notice("crash", NoticeLevel.BAD, "El servidor se cerró con error", "Mira Consola → Problemas: ahí dice la línea y cómo se arregla.", NoticeAction.PROBLEMS, "Ver por qué")
        }
        return out
    }

    /** Muestra la ventana de Android "¿Permitir que la app se ejecute en segundo plano?" con Permitir y Rechazar. */
    @android.annotation.SuppressLint("BatteryLife")
    fun askBattery(ctx: Context): Boolean = try {
        ctx.startActivity(
            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: Exception) {
        false
    }

    /** Abre la pantalla del sistema adecuada para la acción. */
    fun open(ctx: Context, action: NoticeAction) {
        val pkg = ctx.packageName
        if (action == NoticeAction.BATTERY && askBattery(ctx)) return
        val intent = when (action) {
            NoticeAction.BATTERY, NoticeAction.APP_SETTINGS, NoticeAction.BACKGROUND -> Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            else -> return
        }
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }
}
