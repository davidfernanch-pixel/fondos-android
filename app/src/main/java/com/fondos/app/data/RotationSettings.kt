package com.fondos.app.data

import android.content.Context
import java.time.Instant
import java.time.ZoneId

/**
 * Configuración de la rotación automática.
 *
 * [homeThemeId] y [lockThemeId] son ids de tema, o los valores especiales
 * [SettingsStore.NONE] (no cambiar esa pantalla) y [SettingsStore.SAME_AS_HOME]
 * (solo para bloqueo: poner la misma imagen que en inicio).
 *
 * [pauseStart] y [pauseEnd] son minutos desde medianoche; la pausa puede cruzar la medianoche.
 */
data class RotationSettings(
    val enabled: Boolean = false,
    val homeThemeId: Long = SettingsStore.NONE,
    val lockThemeId: Long = SettingsStore.SAME_AS_HOME,
    val intervalMinutes: Long = 60,
    val shuffle: Boolean = true,
    val onlyWhileCharging: Boolean = false,
    val pauseEnabled: Boolean = false,
    val pauseStart: Int = 23 * 60,
    val pauseEnd: Int = 7 * 60,
) {
    /** Si [atMillis] cae dentro de la pausa, devuelve cuándo termina; si no, devuelve [atMillis]. */
    fun skipPause(atMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        if (!pauseEnabled || pauseStart == pauseEnd) return atMillis
        val at = Instant.ofEpochMilli(atMillis).atZone(zone)
        val minute = at.hour * 60 + at.minute
        val crossesMidnight = pauseStart > pauseEnd
        val paused = if (crossesMidnight) {
            minute >= pauseStart || minute < pauseEnd
        } else {
            minute in pauseStart until pauseEnd
        }
        if (!paused) return atMillis
        val endDay = at.toLocalDate().plusDays(if (crossesMidnight && minute >= pauseStart) 1 else 0)
        return endDay.atTime(pauseEnd / 60, pauseEnd % 60).atZone(zone).toInstant().toEpochMilli()
    }

    fun isPausedAt(atMillis: Long): Boolean = skipPause(atMillis) != atMillis
}

object SettingsStore {
    const val NONE = -1L
    const val SAME_AS_HOME = -2L

    private const val PREFS = "rotation_settings"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): RotationSettings {
        val p = prefs(context)
        return RotationSettings(
            enabled = p.getBoolean("enabled", false),
            homeThemeId = p.getLong("home", NONE),
            lockThemeId = p.getLong("lock", SAME_AS_HOME),
            intervalMinutes = p.getLong("interval", 60),
            shuffle = p.getBoolean("shuffle", true),
            onlyWhileCharging = p.getBoolean("charging", false),
            pauseEnabled = p.getBoolean("pause", false),
            pauseStart = p.getInt("pause_start", 23 * 60),
            pauseEnd = p.getInt("pause_end", 7 * 60),
        )
    }

    fun save(context: Context, s: RotationSettings) {
        prefs(context).edit()
            .putBoolean("enabled", s.enabled)
            .putLong("home", s.homeThemeId)
            .putLong("lock", s.lockThemeId)
            .putLong("interval", s.intervalMinutes)
            .putBoolean("shuffle", s.shuffle)
            .putBoolean("charging", s.onlyWhileCharging)
            .putBoolean("pause", s.pauseEnabled)
            .putInt("pause_start", s.pauseStart)
            .putInt("pause_end", s.pauseEnd)
            .apply()
    }

    /** Momento (epoch, ms) del próximo cambio automático; 0 si no hay ninguno previsto. */
    fun nextRotationAt(context: Context): Long = prefs(context).getLong("next_at", 0)
    fun setNextRotationAt(context: Context, atMillis: Long) {
        prefs(context).edit().putLong("next_at", atMillis).apply()
    }

    /** Posición en modo "en orden" y último fondo puesto, por pantalla ("home" / "lock"). */
    fun getPosition(context: Context, key: String): Int = prefs(context).getInt("pos_$key", -1)
    fun getLast(context: Context, key: String): Long = prefs(context).getLong("last_$key", -1)
    fun setPosition(context: Context, key: String, position: Int, wallpaperId: Long) {
        prefs(context).edit()
            .putInt("pos_$key", position)
            .putLong("last_$key", wallpaperId)
            .apply()
    }
}
