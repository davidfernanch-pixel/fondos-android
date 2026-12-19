package com.fondos.app.wallpaper

import android.content.Context
import com.fondos.app.data.MoodSettings
import com.fondos.app.data.MoodStore
import java.time.LocalDate
import java.time.ZoneId

/** Programa el aviso diario "¿Qué mood tienes hoy?". */
object MoodScheduler {

    /** Aplica una configuración nueva: el aviso saltará la próxima vez que sea esa hora, aunque hoy ya saltara. */
    fun restart(context: Context, settings: MoodSettings) {
        MoodStore.clearNotified(context)
        scheduleNext(context, settings)
    }

    /** Vuelve a poner la alarma. Si el aviso de hoy se perdió (p. ej. móvil apagado), salta enseguida. */
    fun ensure(context: Context) {
        val settings = MoodStore.load(context)
        val now = System.currentTimeMillis()
        val next = MoodStore.nextReminderAt(context)
        val missedToday = settings.enabled && next in 1..now &&
            timeOn(LocalDate.now(), settings) <= now && !MoodStore.notifiedToday(context)
        if (missedToday) {
            Alarms.set(context, ScheduleReceiver.ACTION_MOOD_REMINDER, now)
        } else {
            scheduleNext(context, settings)
        }
    }

    /** Se ejecuta al saltar la alarma. */
    suspend fun onAlarm(context: Context) {
        val settings = MoodStore.load(context)
        val due = MoodStore.nextReminderAt(context)
        val isDue = settings.enabled && due in 1..System.currentTimeMillis()
        scheduleNext(context, settings)
        if (isDue && !MoodStore.notifiedToday(context) && MoodManager.postNotification(context)) {
            MoodStore.markNotified(context)
        }
    }

    private fun scheduleNext(context: Context, settings: MoodSettings) {
        if (!settings.enabled) {
            MoodStore.setNextReminderAt(context, 0)
            Alarms.cancel(context, ScheduleReceiver.ACTION_MOOD_REMINDER)
            return
        }
        val today = LocalDate.now()
        val todayAt = timeOn(today, settings)
        val next = if (todayAt > System.currentTimeMillis()) todayAt else timeOn(today.plusDays(1), settings)
        MoodStore.setNextReminderAt(context, next)
        Alarms.set(context, ScheduleReceiver.ACTION_MOOD_REMINDER, next)
    }

    private fun timeOn(date: LocalDate, settings: MoodSettings): Long =
        date.atTime(settings.hour, settings.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
