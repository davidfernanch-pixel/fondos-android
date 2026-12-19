package com.fondos.app.wallpaper

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fondos.app.MainActivity
import com.fondos.app.R
import com.fondos.app.data.AppDatabase
import com.fondos.app.data.MoodStore
import com.fondos.app.data.SettingsStore
import com.fondos.app.data.ThemeWithCount
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** "Mood del día": cada tema es un mood; elegir uno lo pone como tema de la rotación. */
object MoodManager {
    const val CHANNEL_ID = "mood_del_dia"
    const val EXTRA_OPEN_MOOD_PICKER = "open_mood_picker"
    private const val NOTIFICATION_ID = 1001
    private const val MAX_ACTIONS = 3

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emite cuando algo cambia fuera de la pantalla: un mood elegido en la notificación o una alarma. */
    val changes: SharedFlow<Unit> = _changes

    fun notifyChanged() {
        _changes.tryEmit(Unit)
    }

    /**
     * Pone [themeId] como tema de la rotación (inicio, y bloqueo igual que inicio), cambia el fondo
     * ahora mismo y lo guarda como mood de hoy. Devuelve true si se pudo cambiar el fondo.
     */
    suspend fun applyMood(context: Context, themeId: Long): Boolean {
        val settings = SettingsStore.load(context)
            .copy(homeThemeId = themeId, lockThemeId = SettingsStore.SAME_AS_HOME)
        SettingsStore.save(context, settings)
        RotationScheduler.restart(context, settings)
        MoodStore.recordMood(context, themeId)
        cancelNotification(context)

        val changed = try {
            WallpaperRotator.rotate(context)
        } catch (e: Exception) {
            Log.w("Fondos", "No se pudo aplicar el mood", e)
            false
        }
        notifyChanged()
        return changed
    }

    /** Temas que se pueden elegir como mood: los que tienen al menos un fondo. */
    suspend fun moodThemes(context: Context): List<ThemeWithCount> =
        AppDatabase.get(context).dao().getThemes().filter { it.wallpaperCount > 0 }

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Mood del día", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Te pregunta cada mañana qué tema de fondos quieres" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val nm = NotificationManagerCompat.from(context)
        val channelBlocked =
            nm.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        return nm.areNotificationsEnabled() && !channelBlocked
    }

    /** Publica el aviso. Devuelve false si no hay temas con fondos o no se permiten notificaciones. */
    suspend fun postNotification(context: Context): Boolean {
        val themes = moodThemes(context)
        if (themes.isEmpty() || !canNotify(context)) return false

        // Botones: primero los moods recientes que aún existen; si faltan, el resto de temas en orden.
        val byId = themes.associateBy { it.theme.id }
        val recent = MoodStore.recent(context).mapNotNull { byId[it] }
        val choices = (recent + themes).distinctBy { it.theme.id }.take(MAX_ACTIONS)

        val openIntent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_MOOD_PICKER, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mood)
            .setContentTitle("¿Qué mood tienes hoy?")
            .setContentText("Elige un tema y cambiaré tu fondo")
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        choices.forEach { item ->
            val id = item.theme.id
            val intent = Intent(context, MoodActionReceiver::class.java)
                .setAction(MoodActionReceiver.ACTION_APPLY_MOOD)
                .putExtra(MoodActionReceiver.EXTRA_THEME_ID, id)
            val pending = PendingIntent.getBroadcast(
                context,
                id.toInt(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, item.theme.name, pending)
        }

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
            true
        } catch (e: SecurityException) {
            Log.w("Fondos", "Sin permiso para notificar", e)
            false
        }
    }

    fun cancelNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
