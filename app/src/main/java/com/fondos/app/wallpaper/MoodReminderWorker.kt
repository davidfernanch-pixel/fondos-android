package com.fondos.app.wallpaper

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fondos.app.data.MoodSettings
import com.fondos.app.data.MoodStore
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Publica el aviso "¿Qué mood tienes hoy?" y programa el del día siguiente. */
class MoodReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val settings = MoodStore.load(context)
        if (!settings.enabled) return Result.success()

        if (!MoodStore.notifiedToday(context)) {
            try {
                if (MoodManager.postNotification(context)) MoodStore.markNotified(context)
            } catch (e: Exception) {
                Log.w("Fondos", "No se pudo publicar el aviso de mood", e)
            }
        }
        // Lo último: sustituye a esta misma tarea por la de mañana.
        MoodScheduler.apply(context, settings)
        return Result.success()
    }
}

object MoodScheduler {
    private const val WORK_NAME = "mood_reminder"

    /**
     * Programa (o cancela) el aviso diario según la configuración.
     * Con [replace] = false no toca una tarea ya programada (se usa al arrancar la app,
     * para no anular la ejecución que puede estar a punto de lanzarse).
     */
    fun apply(context: Context, settings: MoodSettings, replace: Boolean = true) {
        val wm = WorkManager.getInstance(context)
        if (!settings.enabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = OneTimeWorkRequestBuilder<MoodReminderWorker>()
            .setInitialDelay(delayUntilNext(settings.hour, settings.minute), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork(
            WORK_NAME,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** Milisegundos hasta la próxima vez que el reloj marque [hour]:[minute]. */
    private fun delayUntilNext(hour: Int, minute: Int): Long {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(hour, minute))
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis()
    }
}
