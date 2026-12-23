package com.fondos.app.wallpaper

import android.content.Context
import android.graphics.BitmapFactory
import android.media.ExifInterface
import com.fondos.app.data.AppDatabase
import com.fondos.app.data.SettingsStore
import com.fondos.app.data.WallpaperEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal data class OrientedLists<T>(
    val landscape: List<T>,
    val portrait: List<T>,
)

internal data class PickState(
    val position: Int,
    val lastId: Long,
)

internal data class PickResult<T>(
    val item: T,
    val newPosition: Int,
)

internal data class PairSelection<T>(
    val land: T,
    val port: T,
    val landPosition: Int?,
    val portPosition: Int?,
)

/** Ajusta ancho y alto según la rotación EXIF (90/270 y equivalentes intercambian ejes). */
internal fun applyExifOrientation(width: Int, height: Int, exifOrientation: Int): Pair<Int, Int> =
    when (exifOrientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
        -> height to width
        else -> width to height
    }

/** Separa en horizontales (ancho > alto) y verticales (alto > ancho); las cuadradas valen para ambas. */
internal fun <T> classifyByOrientation(
    items: List<T>,
    sizeOf: (T) -> Pair<Int, Int>?,
): OrientedLists<T> {
    val landscape = mutableListOf<T>()
    val portrait = mutableListOf<T>()
    for (item in items) {
        val (w, h) = sizeOf(item) ?: continue
        if (w <= 0 || h <= 0) continue
        when {
            w > h -> landscape += item
            h > w -> portrait += item
            else -> {
                landscape += item
                portrait += item
            }
        }
    }
    return OrientedLists(landscape, portrait)
}

/** Elige el siguiente elemento de [items]: aleatorio sin repetir el último, o en orden. */
internal fun <T> selectNext(
    items: List<T>,
    shuffle: Boolean,
    state: PickState,
    idOf: (T) -> Long,
    random: Random = Random.Default,
): PickResult<T> {
    require(items.isNotEmpty())
    val index = if (shuffle) {
        val candidates = items.indices.filter { items.size == 1 || idOf(items[it]) != state.lastId }
        val pool = candidates.ifEmpty { items.indices.toList() }
        pool[random.nextInt(pool.size)]
    } else {
        (state.position + 1).mod(items.size)
    }
    return PickResult(items[index], index)
}

/**
 * Elige un fondo horizontal y otro vertical de [items]. Si una de las dos listas está vacía,
 * usa para ambas posturas la imagen elegida de la otra.
 */
internal fun <T> selectPair(
    items: List<T>,
    sizeOf: (T) -> Pair<Int, Int>?,
    shuffle: Boolean,
    landState: PickState,
    portState: PickState,
    idOf: (T) -> Long,
    random: Random = Random.Default,
): PairSelection<T>? {
    val (landList, portList) = classifyByOrientation(items, sizeOf)
    if (landList.isEmpty() && portList.isEmpty()) return null

    val landPick = if (landList.isNotEmpty()) selectNext(landList, shuffle, landState, idOf, random) else null
    val portPick = if (portList.isNotEmpty()) selectNext(portList, shuffle, portState, idOf, random) else null

    return when {
        landPick != null && portPick != null -> PairSelection(
            land = landPick.item,
            port = portPick.item,
            landPosition = landPick.newPosition,
            portPosition = portPick.newPosition,
        )
        landPick != null -> PairSelection(
            land = landPick.item,
            port = landPick.item,
            landPosition = landPick.newPosition,
            portPosition = null,
        )
        else -> PairSelection(
            land = portPick!!.item,
            port = portPick.item,
            landPosition = null,
            portPosition = portPick.newPosition,
        )
    }
}

/** Elige el siguiente fondo de cada tema configurado y lo aplica. */
object WallpaperRotator {

    /** Devuelve true si se cambió al menos una pantalla. */
    suspend fun rotate(context: Context): Boolean {
        val settings = SettingsStore.load(context)
        val homeLive = LiveWallpaperStore.isHomeLive(context)
        val lockLive = LiveWallpaperStore.isLockLive(context)
        var changed = false

        if (settings.homeThemeId > 0) {
            val flags = if (settings.lockThemeId == SettingsStore.SAME_AS_HOME) {
                WallpaperSetter.BOTH
            } else {
                WallpaperSetter.HOME
            }
            val useLive = homeLive || (flags == WallpaperSetter.BOTH && lockLive)
            if (useLive) {
                val pair = pickPair(context, settings.homeThemeId, "home", settings.shuffle)
                if (pair != null) {
                    WallpaperSetter.applyPair(context, pair.first.filePath, pair.second.filePath, flags)
                    changed = true
                }
            } else {
                val next = pick(context, settings.homeThemeId, "home", settings.shuffle)
                if (next != null) {
                    WallpaperSetter.apply(context, next.filePath, flags)
                    changed = true
                }
            }
        }

        if (settings.lockThemeId > 0) {
            if (lockLive) {
                val pair = pickPair(context, settings.lockThemeId, "lock", settings.shuffle)
                if (pair != null) {
                    WallpaperSetter.applyPair(context, pair.first.filePath, pair.second.filePath, WallpaperSetter.LOCK)
                    changed = true
                }
            } else {
                val next = pick(context, settings.lockThemeId, "lock", settings.shuffle)
                if (next != null) {
                    WallpaperSetter.apply(context, next.filePath, WallpaperSetter.LOCK)
                    changed = true
                }
            }
        }
        return changed
    }

    /**
     * Prepara los huecos "home" y "lock" del fondo animado antes de abrir el selector del sistema,
     * sin tocar el fondo actual si el animado no está activo. Devuelve false si no hay ningún fondo.
     */
    suspend fun prepareLiveWallpaper(context: Context): Boolean {
        val dao = AppDatabase.get(context).dao()
        val settings = SettingsStore.load(context)

        var list = if (settings.homeThemeId > 0) dao.getWallpapers(settings.homeThemeId) else emptyList()
        val fromHomeTheme = list.isNotEmpty()
        if (list.isEmpty()) {
            val firstTheme = dao.getThemes().firstOrNull { it.wallpaperCount > 0 }
            if (firstTheme != null) list = dao.getWallpapers(firstTheme.theme.id)
        }
        if (list.isEmpty()) return false

        val sizes = measureSizes(list)
        val landState = if (fromHomeTheme) readState(context, "home_land") else PickState(-1, -1)
        val portState = if (fromHomeTheme) readState(context, "home_port") else PickState(-1, -1)
        val selection = selectPair(list, sizes::get, settings.shuffle, landState, portState, { it.id })
            ?: return false

        if (fromHomeTheme) {
            selection.landPosition?.let { SettingsStore.setPosition(context, "home_land", it, selection.land.id) }
            selection.portPosition?.let { SettingsStore.setPosition(context, "home_port", it, selection.port.id) }
        }

        LiveWallpaperStore.set(context, LiveWallpaperStore.SLOT_HOME, selection.land.filePath, selection.port.filePath)
        LiveWallpaperStore.set(context, LiveWallpaperStore.SLOT_LOCK, selection.land.filePath, selection.port.filePath)
        return true
    }

    private suspend fun pick(context: Context, themeId: Long, key: String, shuffle: Boolean): WallpaperEntity? {
        val list = AppDatabase.get(context).dao().getWallpapers(themeId)
        if (list.isEmpty()) return null

        val picked = selectNext(list, shuffle, readState(context, key), { it.id })
        SettingsStore.setPosition(context, key, picked.newPosition, picked.item.id)
        return picked.item
    }

    private suspend fun pickPair(
        context: Context,
        themeId: Long,
        keyPrefix: String,
        shuffle: Boolean,
    ): Pair<WallpaperEntity, WallpaperEntity>? {
        val list = AppDatabase.get(context).dao().getWallpapers(themeId)
        if (list.isEmpty()) return null

        val sizes = measureSizes(list)
        val landKey = "${keyPrefix}_land"
        val portKey = "${keyPrefix}_port"
        val selection = selectPair(
            items = list,
            sizeOf = sizes::get,
            shuffle = shuffle,
            landState = readState(context, landKey),
            portState = readState(context, portKey),
            idOf = { it.id },
        ) ?: return null

        selection.landPosition?.let { SettingsStore.setPosition(context, landKey, it, selection.land.id) }
        selection.portPosition?.let { SettingsStore.setPosition(context, portKey, it, selection.port.id) }
        return selection.land to selection.port
    }

    private fun readState(context: Context, key: String) =
        PickState(SettingsStore.getPosition(context, key), SettingsStore.getLast(context, key))

    private suspend fun measureSizes(list: List<WallpaperEntity>): Map<WallpaperEntity, Pair<Int, Int>> =
        withContext(Dispatchers.IO) {
            buildMap {
                for (item in list) {
                    measureImageSize(item.filePath)?.let { put(item, it) }
                }
            }
        }

    private fun measureImageSize(path: String): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        return applyExifOrientation(opts.outWidth, opts.outHeight, orientation)
    }
}
