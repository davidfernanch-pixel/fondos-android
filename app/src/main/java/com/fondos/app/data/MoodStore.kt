package com.fondos.app.data

import android.content.Context
import java.time.LocalDate

/** Configuración del aviso diario "¿Qué mood tienes hoy?". */
data class MoodSettings(
    val enabled: Boolean = false,
    val hour: Int = 9,
    val minute: Int = 0,
)

object MoodStore {
    private const val PREFS = "mood_settings"
    private const val MAX_RECENT = 5

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): MoodSettings {
        val p = prefs(context)
        return MoodSettings(
            enabled = p.getBoolean("enabled", false),
            hour = p.getInt("hour", 9),
            minute = p.getInt("minute", 0),
        )
    }

    fun save(context: Context, s: MoodSettings) {
        prefs(context).edit()
            .putBoolean("enabled", s.enabled)
            .putInt("hour", s.hour)
            .putInt("minute", s.minute)
            .apply()
    }

    /** Ids de los últimos temas elegidos como mood, el más reciente primero. */
    fun recent(context: Context): List<Long> =
        prefs(context).getString("recent", "").orEmpty()
            .split(',')
            .mapNotNull { it.toLongOrNull() }

    /** Tema elegido hoy como mood, o null si hoy aún no se ha elegido. */
    fun todayMood(context: Context): Long? {
        val p = prefs(context)
        if (p.getString("today_date", null) != LocalDate.now().toString()) return null
        return p.getLong("today_theme", -1).takeIf { it > 0 }
    }

    /** Guarda [themeId] como mood de hoy y lo pone el primero de los recientes. */
    fun recordMood(context: Context, themeId: Long) {
        val recent = (listOf(themeId) + recent(context).filter { it != themeId }).take(MAX_RECENT)
        prefs(context).edit()
            .putString("today_date", LocalDate.now().toString())
            .putLong("today_theme", themeId)
            .putString("recent", recent.joinToString(","))
            .apply()
    }

    /** Para no enviar el aviso dos veces el mismo día. */
    fun notifiedToday(context: Context): Boolean =
        prefs(context).getString("notified_date", null) == LocalDate.now().toString()

    fun markNotified(context: Context) {
        prefs(context).edit().putString("notified_date", LocalDate.now().toString()).apply()
    }

    fun clearNotified(context: Context) {
        prefs(context).edit().remove("notified_date").apply()
    }

    /** Momento (epoch, ms) del próximo aviso; 0 si no hay ninguno previsto. */
    fun nextReminderAt(context: Context): Long = prefs(context).getLong("next_at", 0)
    fun setNextReminderAt(context: Context, atMillis: Long) {
        prefs(context).edit().putLong("next_at", atMillis).apply()
    }
}
