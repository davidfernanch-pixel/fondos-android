package com.fondos.app.wallpaper

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Fondo animado estático: dibuja sin animación la imagen horizontal o vertical centrada y
 * cubriendo la pantalla según la postura actual, para ahorrar batería y evitar recortes raros.
 */
class FondosWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = FondosEngine()

    private inner class FondosEngine : Engine() {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val drawMatrix = Matrix()
        private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

        private var slot: String = LiveWallpaperStore.SLOT_HOME
        private var loadJob: Job? = null
        private var destroyed = false

        private var surfaceCreated = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var visible = false
        private var dirty = false
        private var hasDrawnImage = false

        // Se mantienen ambas posturas en memoria para girar al instante sin parpadeo negro.
        private var landBitmap: Bitmap? = null
        private var portBitmap: Bitmap? = null
        private var landColors: WallpaperColors? = null
        private var portColors: WallpaperColors? = null
        private var lastNotifiedColors: WallpaperColors? = null

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            slot = resolveSlot()
            scope.launch {
                LiveWallpaperStore.changes.collect { changedSlot ->
                    if (changedSlot == slot) reloadImages()
                }
            }
            reloadImages()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            surfaceCreated = true
            val frame = holder.surfaceFrame
            if (frame != null && frame.width() > 0 && frame.height() > 0) {
                surfaceWidth = frame.width()
                surfaceHeight = frame.height()
                drawNow()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val postureChanged = surfaceWidth == 0 || (surfaceWidth > surfaceHeight) != (width > height)
            surfaceWidth = width
            surfaceHeight = height
            drawNow()
            if (postureChanged) maybeNotifyColorsChanged()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            drawNow()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            this.visible = visible
            if (visible && dirty) drawNow()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceCreated = false
            super.onSurfaceDestroyed(holder)
        }

        override fun onWallpaperFlagsChanged(which: Int) {
            super.onWallpaperFlagsChanged(which)
            val newSlot = if (which == WallpaperManager.FLAG_LOCK) {
                LiveWallpaperStore.SLOT_LOCK
            } else {
                LiveWallpaperStore.SLOT_HOME
            }
            if (newSlot != slot) {
                slot = newSlot
                reloadImages()
            }
        }

        override fun onComputeColors(): WallpaperColors? = currentColors()

        override fun onDestroy() {
            destroyed = true
            scope.cancel()
            landBitmap = null
            portBitmap = null
            landColors = null
            portColors = null
            super.onDestroy()
        }

        private fun resolveSlot(): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                wallpaperFlags == WallpaperManager.FLAG_LOCK
            ) {
                LiveWallpaperStore.SLOT_LOCK
            } else {
                LiveWallpaperStore.SLOT_HOME
            }

        private fun isLandscape(): Boolean = surfaceWidth > surfaceHeight

        private fun currentBitmap(): Bitmap? =
            if (isLandscape()) (landBitmap ?: portBitmap) else (portBitmap ?: landBitmap)

        private fun currentColors(): WallpaperColors? =
            if (isLandscape()) (landColors ?: portColors) else (portColors ?: landColors)

        private fun reloadImages() {
            if (destroyed) return
            val targetSlot = slot
            val metricsContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                displayContext ?: applicationContext
            } else {
                applicationContext
            }

            loadJob?.cancel()
            loadJob = scope.launch {
                val (shortSide, longSide) = runCatching { WallpaperSetter.screenSize(metricsContext) }
                    .getOrElse { 1080 to 1920 }
                val slotImages = LiveWallpaperStore.get(applicationContext, targetSlot)
                val landPath = slotImages.landPath?.takeIf { File(it).isFile }
                val portPath = slotImages.portPath?.takeIf { File(it).isFile }

                if (landPath == portPath || landPath == null || portPath == null) {
                    // Una sola imagen para las dos posturas: se decodifica una vez, cubriendo ambas.
                    val path = landPath ?: portPath
                    show(path?.let { load(it, longSide, longSide) }, land = true, port = true)
                    return@launch
                }

                // Primero la postura actual: tras reiniciar, cargar las dos tarda varios segundos.
                val landFirst = if (surfaceWidth > 0) {
                    isLandscape()
                } else {
                    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                }
                for (land in listOf(landFirst, !landFirst)) {
                    val loaded =
                        if (land) load(landPath, longSide, shortSide) else load(portPath, shortSide, longSide)
                    show(loaded, land = land, port = !land)
                }
            }
        }

        private suspend fun load(path: String, neededW: Int, neededH: Int): LoadedImage? =
            withContext(Dispatchers.IO) {
                decodeForSize(path, neededW, neededH)?.let { LoadedImage(it, computeColors(it)) }
            }

        /** Guarda la imagen recién cargada y redibuja si es la de la postura actual. */
        private fun show(loaded: LoadedImage?, land: Boolean, port: Boolean) {
            // Si no se pudo leer, mejor seguir con la imagen anterior que quedarse en negro.
            if (destroyed || loaded == null) return
            val before = currentBitmap()
            // Soltamos las referencias anteriores sin reciclar por si el hilo de render aún las usa.
            if (land) {
                landBitmap = loaded.bitmap
                landColors = loaded.colors
            }
            if (port) {
                portBitmap = loaded.bitmap
                portColors = loaded.colors
            }
            if (currentBitmap() === before) return
            maybeNotifyColorsChanged()
            if (visible || isPreview || !hasDrawnImage) drawNow() else dirty = true
        }

        private fun decodeForSize(path: String, neededW: Int, neededH: Int): Bitmap? = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val scale = max(neededW.toFloat() / w, neededH.toFloat() / h)
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo decodificar el fondo", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Sin memoria para decodificar el fondo", e)
            null
        }

        private fun computeColors(bitmap: Bitmap): WallpaperColors? =
            runCatching { WallpaperColors.fromBitmap(bitmap) }.getOrNull()

        private fun maybeNotifyColorsChanged() {
            val colors = currentColors()
            if (colors != lastNotifiedColors) {
                lastNotifiedColors = colors
                runCatching { notifyColorsChanged() }
            }
        }

        private fun drawNow() {
            if (destroyed || !surfaceCreated || surfaceWidth <= 0 || surfaceHeight <= 0) return
            val holder = surfaceHolder ?: return
            val surface = holder.surface
            if (surface == null || !surface.isValid) return

            val canvas = try {
                holder.lockHardwareCanvas()
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo bloquear el lienzo", e)
                return
            } ?: return

            var drewImage = false
            try {
                drewImage = drawContent(canvas)
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo publicar el lienzo", e)
                }
            }
            dirty = false
            if (drewImage) hasDrawnImage = true
        }

        private fun drawContent(canvas: Canvas): Boolean {
            canvas.drawColor(FALLBACK_COLOR)
            val bitmap = currentBitmap() ?: return false
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false

            val cw = canvas.width.toFloat()
            val ch = canvas.height.toFloat()
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            val scale = max(cw / bw, ch / bh)
            val dx = (cw - bw * scale) * 0.5f
            val dy = (ch - bh * scale) * 0.5f

            drawMatrix.reset()
            drawMatrix.setScale(scale, scale)
            drawMatrix.postTranslate(dx, dy)
            canvas.drawBitmap(bitmap, drawMatrix, drawPaint)
            return true
        }
    }

    private class LoadedImage(val bitmap: Bitmap, val colors: WallpaperColors?)

    private companion object {
        const val TAG = "FondosLive"
        const val FALLBACK_COLOR = 0xFF121212.toInt()
    }
}
