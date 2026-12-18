package com.lalocf.cubehost.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lalocf.cubehost.core.Settings

/** Enciende el servidor cuando el teléfono termina de arrancar (si el usuario lo activó). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != "android.intent.action.QUICKBOOT_POWERON") return
        val s = Settings.current
        if (s.setupDone && s.startOnBoot && !ServerManager.isActive) {
            ServerManager.system("Encendido automático al iniciar el teléfono")
            ServerManager.start(context.applicationContext)
        }
    }
}
