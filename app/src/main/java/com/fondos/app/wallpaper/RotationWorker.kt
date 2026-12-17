package com.fondos.app.wallpaper

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fondos.app.data.RotationSettings
import java.util.concurrent.TimeUnit

/** Tarea periódica que cambia el fondo. WorkManager la mantiene incluso tras reiniciar el móvil. */
class RotationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            WallpaperRotator.rotate(applicationContext)
        } catch (e: Exception) {
            Log.w("Fondos", "No se pudo rotar el fondo", e)
        }
        // Aunque falle, la siguiente ejecución periódica lo volverá a intentar.
        return Result.success()
    }
}

object RotationScheduler {
    private const val WORK_NAME = "wallpaper_rotation"

    /** Programa (o cancela) la rotación según la configuración. */
    fun apply(context: Context, settings: RotationSettings) {
        val wm = WorkManager.getInstance(context)
        if (!settings.enabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        // Android no permite tareas periódicas de menos de 15 minutos.
        val minutes = settings.intervalMinutes.coerceAtLeast(15)
        val request = PeriodicWorkRequestBuilder<RotationWorker>(minutes, TimeUnit.MINUTES)
            .setInitialDelay(minutes, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresCharging(settings.onlyWhileCharging)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    }
}
