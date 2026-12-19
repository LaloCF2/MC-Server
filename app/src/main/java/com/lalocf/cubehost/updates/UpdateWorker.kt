package com.lalocf.cubehost.updates

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lalocf.cubehost.core.Notifications
import com.lalocf.cubehost.core.Settings
import java.util.concurrent.TimeUnit

/** Revisa actualizaciones cada 6 horas aunque la app esté cerrada. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val s = Settings.current
        if (!s.setupDone || !s.autoCheckUpdates) return Result.success()
        runCatching {
            val old = AppUpdate.available.value?.version
            AppUpdate.check()?.let { rel ->
                if (rel.version != old) Notifications.updates(applicationContext, "Nueva versión de CubeHost: ${rel.version}", "Ábrela en Ajustes → Acerca de para descargarla.")
            }
        }
        val list = try {
            UpdateRepository.checkAll()
        } catch (e: Exception) {
            return Result.retry()
        }
        val ups = list.filter { it.hasUpdate && it.kind != UpdateKind.RUNTIME && it.remote != null }
        val names = ups.joinToString { it.name }
        if (ups.isNotEmpty()) {
            if (s.autoDownloadUpdates) {
                var done = 0
                var pending = 0
                for (u in ups) {
                    when (UpdateRepository.install(u.remote!!, u.kind)) {
                        TaskState.Done -> done++
                        TaskState.PendingRestart -> pending++
                        else -> {}
                    }
                }
                val text = buildString {
                    if (done > 0) append("Instaladas: $names. ")
                    if (pending > 0) append("Se aplicarán cuando reinicies el servidor.")
                }
                if (done + pending > 0) Notifications.updates(applicationContext, "Actualizaciones descargadas", text.trim())
            } else {
                Notifications.updates(applicationContext, "Hay ${ups.size} actualización(es)", names)
            }
        }
        UpdateRepository.newerMinecraft.value?.let {
            Notifications.updates(applicationContext, "Nueva versión de Minecraft", "Paper ya soporta ${it.mcVersion}. Puedes actualizar desde la app.")
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("cubehost-updates", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
