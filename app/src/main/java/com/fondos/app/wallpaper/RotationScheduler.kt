package com.fondos.app.wallpaper

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.fondos.app.data.RotationSettings
import com.fondos.app.data.SettingsStore
import java.util.concurrent.TimeUnit

/** Programa los cambios automáticos de fondo. La hora del próximo se guarda en [SettingsStore]. */
object RotationScheduler {

    /** Empieza a contar el intervalo desde ahora (o cancela la rotación si está desactivada). */
    fun restart(context: Context, settings: RotationSettings) {
        if (!settings.enabled) {
            SettingsStore.setNextRotationAt(context, 0)
            Alarms.cancel(context, ScheduleReceiver.ACTION_ROTATE)
            return
        }
        scheduleAt(context, System.currentTimeMillis() + interval(settings))
    }

    /**
     * Vuelve a poner la alarma sin cambiar la hora prevista. Si esa hora ya pasó (p. ej. con el
     * móvil apagado), el cambio se hace enseguida.
     */
    fun ensure(context: Context) {
        val settings = SettingsStore.load(context)
        val now = System.currentTimeMillis()
        val next = SettingsStore.nextRotationAt(context)
        val valid = next > 0 && next <= now + interval(settings)
        if (!settings.enabled || !valid) restart(context, settings) else scheduleAt(context, next)
    }

    /** Se ejecuta al saltar la alarma. */
    suspend fun onAlarm(context: Context) {
        val settings = SettingsStore.load(context)
        val now = System.currentTimeMillis()
        val due = SettingsStore.nextRotationAt(context)
        if (!settings.enabled || due == 0L || now < due) {
            ensure(context)
            return
        }

        if (settings.onlyWhileCharging && !isPluggedIn(context)) {
            scheduleAt(context, now + CHARGING_RETRY)
            return
        }

        // Se programa el siguiente antes de cambiar el fondo: así un fallo no corta la cadena.
        // Se cuenta desde la hora prevista para no ir acumulando retraso, salvo que sea ya muy tarde.
        val interval = interval(settings)
        scheduleAt(context, if (now - due < interval / 2) due + interval else now + interval)
        WallpaperRotator.rotate(context)
    }

    private fun scheduleAt(context: Context, atMillis: Long) {
        SettingsStore.setNextRotationAt(context, atMillis)
        Alarms.set(context, ScheduleReceiver.ACTION_ROTATE, atMillis)
    }

    private fun interval(settings: RotationSettings): Long =
        TimeUnit.MINUTES.toMillis(settings.intervalMinutes.coerceAtLeast(15))

    private fun isPluggedIn(context: Context): Boolean {
        val battery = context.applicationContext
            .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    private val CHARGING_RETRY = TimeUnit.MINUTES.toMillis(15)
}
