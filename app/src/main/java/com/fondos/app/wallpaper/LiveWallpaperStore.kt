package com.fondos.app.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Rutas a las copias internas del fondo animado para cada postura de un hueco. */
data class LiveSlotImages(
    val landPath: String?,
    val portPath: String?,
)

/** Estado actual del fondo animado en inicio y bloqueo. */
data class LiveWallpaperStatus(
    val homeLive: Boolean,
    val lockLive: Boolean,
    val lockShared: Boolean,
) {
    val active: Boolean get() = homeLive
    val lockCovered: Boolean get() = lockLive || lockShared
}

/**
 * Almacena copias independientes de las imágenes activas en el fondo animado para cada hueco
 * ("home" y "lock") y postura (horizontal y vertical), de modo que borrar un fondo de un tema
 * no deje la pantalla en negro.
 */
object LiveWallpaperStore {
    const val SLOT_HOME = "home"
    const val SLOT_LOCK = "lock"

    private const val PREFS = "live_wallpaper"
    private const val LIVE_DIR = "live"

    private val mutex = Mutex()
    private val _changes = MutableSharedFlow<String>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Emite el nombre del hueco ("home" o "lock") cada vez que cambian sus imágenes. */
    val changes: SharedFlow<String> = _changes

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun liveDir(context: Context): File =
        File(context.applicationContext.filesDir, LIVE_DIR).apply { mkdirs() }

    private fun landKey(slot: String) = "${slot}_land"
    private fun portKey(slot: String) = "${slot}_port"

    fun component(context: Context): ComponentName =
        ComponentName(context.applicationContext, FondosWallpaperService::class.java)

    fun get(context: Context, slot: String): LiveSlotImages {
        val p = prefs(context)
        return LiveSlotImages(
            landPath = p.getString(landKey(slot), null),
            portPath = p.getString(portKey(slot), null),
        )
    }

    /**
     * Guarda copias atómicas de [landPath] y [portPath] en el hueco [slot], actualiza las
     * preferencias, borra las copias anteriores y avisa al servicio.
     */
    suspend fun set(context: Context, slot: String, landPath: String, portPath: String) {
        val app = context.applicationContext
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val dir = liveDir(app)
                val old = get(app, slot)
                val otherSlot = if (slot == SLOT_HOME) SLOT_LOCK else SLOT_HOME
                val other = get(app, otherSlot)

                val newLand = copyAtomically(File(landPath), dir)
                // Si las dos posturas usan la misma imagen, basta con una sola copia en disco.
                val newPort = if (portPath == landPath) {
                    newLand
                } else {
                    try {
                        copyAtomically(File(portPath), dir)
                    } catch (e: Exception) {
                        File(newLand).delete()
                        throw e
                    }
                }

                prefs(app).edit()
                    .putString(landKey(slot), newLand)
                    .putString(portKey(slot), newPort)
                    .commit()

                // Se borran las copias viejas solo tras guardar las rutas nuevas.
                val keep = setOfNotNull(newLand, newPort, other.landPath, other.portPath)
                listOfNotNull(old.landPath, old.portPath)
                    .distinct()
                    .filter { it !in keep }
                    .forEach { File(it).delete() }
            }
        }
        _changes.tryEmit(slot)
    }

    fun isHomeLive(context: Context): Boolean = runCatching {
        WallpaperManager.getInstance(context.applicationContext)
            .wallpaperInfo?.component == component(context)
    }.getOrDefault(false)

    /** True si inicio usa nuestro servicio y bloqueo comparte ese mismo fondo animado. */
    fun isLockShared(context: Context): Boolean = runCatching {
        isHomeLive(context) &&
            WallpaperManager.getInstance(context.applicationContext)
                .getWallpaperId(WallpaperManager.FLAG_LOCK) < 0
    }.getOrDefault(false)

    /** True solo en Android 14+ cuando bloqueo tiene su propia instancia de nuestro servicio. */
    fun isLockLive(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return runCatching {
            WallpaperManager.getInstance(context.applicationContext)
                .getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component == component(context)
        }.getOrDefault(false)
    }

    fun status(context: Context): LiveWallpaperStatus {
        val homeLive = isHomeLive(context)
        val lockLive = isLockLive(context)
        val lockShared = if (homeLive) isLockShared(context) else false
        return LiveWallpaperStatus(
            homeLive = homeLive,
            lockLive = lockLive,
            lockShared = lockShared,
        )
    }

    private fun copyAtomically(src: File, dir: File): String {
        val name = UUID.randomUUID().toString()
        val tmp = File(dir, "$name.tmp")
        val dst = File(dir, name)
        try {
            src.inputStream().use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (!tmp.renameTo(dst)) {
                Files.move(tmp.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return dst.absolutePath
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }
}
