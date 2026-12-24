package com.fondos.app.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.fondos.app.data.Framing
import com.fondos.app.data.FramingStore
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WallpaperSetter {

    const val HOME = WallpaperManager.FLAG_SYSTEM
    const val LOCK = WallpaperManager.FLAG_LOCK
    const val BOTH = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK

    /** Pone la imagen [path] como fondo en las pantallas indicadas por [flags]. */
    suspend fun apply(context: Context, path: String, flags: Int) =
        applyPair(context, path, path, flags)

    /**
     * Pone un par (horizontal y vertical) en las pantallas indicadas por [flags].
     * Si el fondo animado está activo, pasa por [LiveWallpaperStore] porque `setBitmap` con
     * `FLAG_SYSTEM` lo desactivaría.
     */
    suspend fun applyPair(context: Context, landPath: String, portPath: String, flags: Int) {
        val wantHome = (flags and HOME) != 0
        val wantLock = (flags and LOCK) != 0
        if (!wantHome && !wantLock) return

        val homeLive = LiveWallpaperStore.isHomeLive(context)
        val lockLive = LiveWallpaperStore.isLockLive(context)
        val lockShared = LiveWallpaperStore.isLockShared(context)

        // Si ninguna pantalla afectada es animada, mantenemos una sola llamada a setBitmap.
        if ((!wantHome || !homeLive) && (!wantLock || !lockLive)) {
            applyStatic(context, pickForCurrentPosture(context, landPath, portPath), flags)
            return
        }

        if (wantHome) {
            if (homeLive) {
                if (!wantLock && lockShared) {
                    // Solo se quiere cambiar inicio: fijamos antes en bloqueo lo que se ve ahora.
                    val current = LiveWallpaperStore.get(context, LiveWallpaperStore.SLOT_HOME)
                    val currentPath = pickForCurrentPosture(context, current)
                    if (currentPath != null && File(currentPath).isFile) {
                        runCatching { applyStatic(context, currentPath, LOCK) }
                            .onFailure { Log.w("Fondos", "No se pudo fijar el fondo de bloqueo actual", it) }
                    }
                }
                LiveWallpaperStore.set(context, LiveWallpaperStore.SLOT_HOME, landPath, portPath)
            } else {
                applyStatic(context, pickForCurrentPosture(context, landPath, portPath), HOME)
            }
        }

        if (wantLock) {
            when {
                lockLive -> LiveWallpaperStore.set(context, LiveWallpaperStore.SLOT_LOCK, landPath, portPath)
                lockShared && wantHome -> Unit // Bloqueo ya muestra el de inicio que se acaba de cambiar.
                else -> applyStatic(context, pickForCurrentPosture(context, landPath, portPath), LOCK)
            }
        }
    }

    private suspend fun applyStatic(context: Context, path: String, flags: Int) = withContext(Dispatchers.IO) {
        val (screenW, screenH) = screenSize(context)
        // Las tablets se usan en vertical y en horizontal: la imagen debe cubrir las dos posturas.
        val tablet = context.resources.configuration.smallestScreenWidthDp >= 600
        val neededW = if (tablet) screenH else screenW

        // Si el usuario ha ajustado esta foto, manda lo que eligió.
        val framing = if (tablet) null else FramingStore.get(context, path)
        if (framing != null) {
            setAndRecycle(context, renderFramed(path, screenW, screenH, framing), flags)
            return@withContext
        }

        // Decodifica a un tamaño cercano al de la pantalla (ImageDecoder respeta la rotación EXIF).
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = max(neededW.toFloat() / w, screenH.toFloat() / h)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceAtLeast(1),
                    (h * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }

        val bitmap = if (tablet) {
            // Sin recortar a una postura: Android elige la parte visible cada vez que se gira.
            limitAspect(decoded, screenH.toFloat() / screenW)
        } else {
            val cropped = centerCrop(decoded, screenW, screenH)
            addZoomMargin(cropped, systemZoom()).also { if (it !== cropped && cropped !== decoded) cropped.recycle() }
        }
        if (bitmap !== decoded) decoded.recycle()
        setAndRecycle(context, bitmap, flags)
    }

    private fun setAndRecycle(context: Context, bitmap: Bitmap, flags: Int) {
        WallpaperManager.getInstance(context).setBitmap(bitmap, null, true, flags)
        bitmap.recycle()
    }

    private fun renderFramed(path: String, screenW: Int, screenH: Int, framing: Framing): Bitmap {
        val framed = FramingRenderer.render(path, screenW, screenH, framing)
        return addZoomMargin(framed, systemZoom()).also { if (it !== framed) framed.recycle() }
    }

    /**
     * Android muestra el fondo ampliado (normalmente un 10 %) para poder animarlo, y con eso corta
     * los cuatro bordes. Este es el valor que usa el móvil, o 1 si no lo amplía.
     */
    private fun systemZoom(): Float {
        val res = Resources.getSystem()
        val id = res.getIdentifier("config_wallpaperMaxScale", "dimen", "android")
        if (id == 0) return 1f
        return runCatching { res.getFloat(id) }.getOrDefault(1f).coerceIn(1f, 1.5f)
    }

    /**
     * Rodea la imagen con un margen que repite sus bordes en espejo, para que la ampliación del
     * sistema se coma el margen y la foto se vea entera. El margen solo se asoma en las animaciones.
     */
    private fun addZoomMargin(src: Bitmap, zoom: Float): Bitmap {
        val w = (src.width * zoom).roundToInt()
        val h = (src.height * zoom).roundToInt()
        if (w <= src.width && h <= src.height) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val shader = BitmapShader(src, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
        shader.setLocalMatrix(
            Matrix().apply { setTranslate(((w - src.width) / 2).toFloat(), ((h - src.height) / 2).toFloat()) },
        )
        Canvas(out).drawPaint(Paint().apply { this.shader = shader })
        return out
    }

    /** Quita de los extremos lo que no se vería en ninguna postura (imágenes muy alargadas). */
    private fun limitAspect(src: Bitmap, maxAspect: Float): Bitmap {
        val w = minOf(src.width, ceil(src.height * maxAspect).toInt())
        val h = minOf(src.height, ceil(src.width * maxAspect).toInt())
        if (w == src.width && h == src.height) return src
        return Bitmap.createBitmap(src, (src.width - w) / 2, (src.height - h) / 2, w, h)
    }

    /** Recorta la imagen por el centro para que encaje exactamente en la pantalla. */
    private fun centerCrop(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = max(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val scaled = if (scale > 1f) {
            Bitmap.createScaledBitmap(
                src,
                ceil(src.width * scale).toInt(),
                ceil(src.height * scale).toInt(),
                true,
            )
        } else {
            src
        }
        val w = minOf(targetW, scaled.width)
        val h = minOf(targetH, scaled.height)
        val x = (scaled.width - w) / 2
        val y = (scaled.height - h) / 2
        if (x == 0 && y == 0 && w == scaled.width && h == scaled.height) return scaled
        val cropped = Bitmap.createBitmap(scaled, x, y, w, h)
        if (scaled !== src) scaled.recycle()
        return cropped
    }

    private fun pickForCurrentPosture(context: Context, landPath: String, portPath: String): String =
        if (landPath == portPath) landPath
        else if (isCurrentlyLandscape(context)) landPath else portPath

    private fun pickForCurrentPosture(context: Context, slot: LiveSlotImages): String? =
        if (isCurrentlyLandscape(context)) {
            slot.landPath ?: slot.portPath
        } else {
            slot.portPath ?: slot.landPath
        }

    private fun isCurrentlyLandscape(context: Context): Boolean {
        val (w, h) = displayBounds(context)
        return w > h
    }

    private fun displayBounds(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    /** Tamaño físico de la pantalla en vertical (ancho, alto). */
    internal fun screenSize(context: Context): Pair<Int, Int> {
        val (w, h) = displayBounds(context)
        return minOf(w, h) to maxOf(w, h)
    }
}
