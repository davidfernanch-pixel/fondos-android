package com.fondos.app.wallpaper

import android.content.Context
import com.fondos.app.data.AppDatabase
import com.fondos.app.data.SettingsStore
import com.fondos.app.data.WallpaperEntity

/** Elige el siguiente fondo de cada tema configurado y lo aplica. */
object WallpaperRotator {

    /** Devuelve true si se cambió al menos una pantalla. */
    suspend fun rotate(context: Context): Boolean {
        val settings = SettingsStore.load(context)
        var changed = false

        if (settings.homeThemeId > 0) {
            val next = pick(context, settings.homeThemeId, "home", settings.shuffle)
            if (next != null) {
                val flags = if (settings.lockThemeId == SettingsStore.SAME_AS_HOME) {
                    WallpaperSetter.BOTH
                } else {
                    WallpaperSetter.HOME
                }
                WallpaperSetter.apply(context, next.filePath, flags)
                changed = true
            }
        }

        if (settings.lockThemeId > 0) {
            val next = pick(context, settings.lockThemeId, "lock", settings.shuffle)
            if (next != null) {
                WallpaperSetter.apply(context, next.filePath, WallpaperSetter.LOCK)
                changed = true
            }
        }
        return changed
    }

    private suspend fun pick(context: Context, themeId: Long, key: String, shuffle: Boolean): WallpaperEntity? {
        val list = AppDatabase.get(context).dao().getWallpapers(themeId)
        if (list.isEmpty()) return null

        val index = if (shuffle) {
            // Aleatorio, pero sin repetir el que ya está puesto.
            val last = SettingsStore.getLast(context, key)
            val candidates = list.indices.filter { list.size == 1 || list[it].id != last }
            candidates.random()
        } else {
            (SettingsStore.getPosition(context, key) + 1).mod(list.size)
        }
        SettingsStore.setPosition(context, key, index, list[index].id)
        return list[index]
    }
}
