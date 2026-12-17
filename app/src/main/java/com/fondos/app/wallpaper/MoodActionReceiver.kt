package com.fondos.app.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Recibe la pulsación de un botón de mood de la notificación. */
class MoodActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_APPLY_MOOD) return
        val themeId = intent.getLongExtra(EXTRA_THEME_ID, -1)
        if (themeId <= 0) return

        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                MoodManager.applyMood(appContext, themeId)
            } catch (e: Exception) {
                Log.w("Fondos", "No se pudo aplicar el mood", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_APPLY_MOOD = "com.fondos.app.action.APPLY_MOOD"
        const val EXTRA_THEME_ID = "theme_id"
    }
}
