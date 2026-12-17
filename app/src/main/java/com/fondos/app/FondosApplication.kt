package com.fondos.app

import android.app.Application
import com.fondos.app.data.MoodStore
import com.fondos.app.wallpaper.MoodManager
import com.fondos.app.wallpaper.MoodScheduler

class FondosApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MoodManager.createChannel(this)
        val mood = MoodStore.load(this)
        // KEEP: si ya hay un aviso programado se respeta (podría ser justo el que va a ejecutarse ahora).
        if (mood.enabled) MoodScheduler.apply(this, mood, replace = false)
    }
}
