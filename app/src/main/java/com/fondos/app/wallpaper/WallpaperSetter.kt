package com.fondos.app.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

object WallpaperSetter {

    const val HOME = WallpaperManager.FLAG_SYSTEM
    const val LOCK = WallpaperManager.FLAG_LOCK
    const val BOTH = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK

    /** Pone la imagen [path] como fondo en las pantallas indicadas por [flags]. */
    suspend fun apply(context: Context, path: String, flags: Int) = withContext(Dispatchers.IO) {
        val (screenW, screenH) = screenSize(context)

        // Decodifica a un tamaño cercano al de la pantalla (ImageDecoder respeta la rotación EXIF).
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = max(screenW.toFloat() / w, screenH.toFloat() / h)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceAtLeast(1),
                    (h * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }

        val bitmap = centerCrop(decoded, screenW, screenH)
        WallpaperManager.getInstance(context).setBitmap(bitmap, null, true, flags)
        if (bitmap !== decoded) decoded.recycle()
        bitmap.recycle()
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

    /** Tamaño físico de la pantalla en vertical (ancho, alto). */
    private fun screenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
        return minOf(w, h) to maxOf(w, h)
    }
}
