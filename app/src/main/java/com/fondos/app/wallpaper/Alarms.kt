package com.fondos.app.wallpaper

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Alarmas exactas del sistema. A diferencia de WorkManager, saltan a su hora aunque el móvil esté
 * en reposo (Doze) o haga días que no se abre la app.
 *
 * Android las borra al reiniciar o al actualizar la app: [ScheduleReceiver] las vuelve a poner.
 */
internal object Alarms {

    fun set(context: Context, action: String, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val operation = pendingIntent(context, action)
        val canBeExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canBeExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        }
    }

    fun cancel(context: Context, action: String) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context, action))
    }

    private fun pendingIntent(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ScheduleReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
