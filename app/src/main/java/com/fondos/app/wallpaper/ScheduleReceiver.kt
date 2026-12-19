package com.fondos.app.wallpaper

import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Recibe las alarmas de la app y los avisos del sistema tras los que hay que volver a ponerlas
 * (reinicio, actualización de la app o cambio de hora).
 */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ACTION_ROTATE -> runAsync { RotationScheduler.onAlarm(app) }
            ACTION_MOOD_REMINDER -> runAsync { MoodScheduler.onAlarm(app) }
            else -> {
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    // Las versiones antiguas usaban WorkManager: se quitan sus tareas pendientes.
                    app.getSystemService(JobScheduler::class.java).cancelAll()
                }
                RotationScheduler.ensure(app)
                MoodScheduler.ensure(app)
            }
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                block()
            } catch (e: Exception) {
                Log.w("Fondos", "Falló la tarea programada", e)
            } finally {
                MoodManager.notifyChanged()
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ROTATE = "com.fondos.app.action.ROTATE"
        const val ACTION_MOOD_REMINDER = "com.fondos.app.action.MOOD_REMINDER"
    }
}
