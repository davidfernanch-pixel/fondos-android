package com.fondos.app.data

import android.content.Context

/**
 * Configuración de la rotación automática.
 *
 * [homeThemeId] y [lockThemeId] son ids de tema, o los valores especiales
 * [SettingsStore.NONE] (no cambiar esa pantalla) y [SettingsStore.SAME_AS_HOME]
 * (solo para bloqueo: poner la misma imagen que en inicio).
 */
data class RotationSettings(
    val enabled: Boolean = false,
    val homeThemeId: Long = SettingsStore.NONE,
    val lockThemeId: Long = SettingsStore.SAME_AS_HOME,
    val intervalMinutes: Long = 60,
    val shuffle: Boolean = true,
    val onlyWhileCharging: Boolean = false,
)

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
