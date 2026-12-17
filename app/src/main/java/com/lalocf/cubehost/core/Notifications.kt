package com.lalocf.cubehost.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import com.lalocf.cubehost.MainActivity
import com.lalocf.cubehost.R
import com.lalocf.cubehost.server.ServerService

object Notifications {
    const val CH_SERVER = "server"
    const val CH_UPDATES = "updates"
    const val ID_SERVER = 1001
    const val ID_UPDATES = 1002

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVER, "Servidor en ejecución", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mantiene el servidor encendido en segundo plano"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_UPDATES, "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos de nuevas versiones de Paper, Geyser, Floodgate y plugins"
            }
        )
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun server(ctx: Context, title: String, text: String): Notification {
        val stop = PendingIntent.getService(
            ctx, 1, Intent(ctx, ServerService::class.java).setAction(ServerService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(ctx, CH_SERVER)
            .setSmallIcon(R.drawable.ic_stat_cube)
            .setColor(Color.parseColor("#34D399"))
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .addAction(Notification.Action.Builder(null, "Detener", stop).build())
            .build()
    }

    fun updates(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.notify(
            ID_UPDATES,
            Notification.Builder(ctx, CH_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_cube)
                .setColor(Color.parseColor("#34D399"))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openApp(ctx))
                .build()
        )
    }
}
