package com.fondos.app

import android.app.Application
import com.fondos.app.wallpaper.MoodManager
import com.fondos.app.wallpaper.MoodScheduler
import com.fondos.app.wallpaper.RotationScheduler

class FondosApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        MoodManager.createChannel(this)
        // Por si el sistema hubiera borrado las alarmas; no cambia las horas ya previstas.
        RotationScheduler.ensure(this)
        MoodScheduler.ensure(this)
    }
}
