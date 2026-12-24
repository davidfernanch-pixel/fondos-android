package com.fondos.app.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.fondos.app.data.Backdrop
import com.fondos.app.data.Framing
import com.fondos.app.data.place
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dibuja una foto colocada según su [Framing]. Lo usan tanto la pantalla de ajustar como el fondo
 * de verdad, para que lo que se ve al ajustar sea exactamente lo que se pone.
 */
class FramingRenderer(private val photo: Bitmap, screenW: Int, screenH: Int) {

    private val wide = photo.width.toFloat() / photo.height > screenW.toFloat() / screenH
    private val blurred: Bitmap by lazy { blur(photo) }
    private val edges: Pair<Int, Int> by lazy { edgeColors() }

    fun draw(canvas: Canvas, width: Float, height: Float, framing: Framing) {
        val p = framing.place(photo.width.toFloat(), photo.height.toFloat(), width, height)
        val gapX = p.width < width - 1
        val gapY = p.height < height - 1
        val target = RectF(p.left, p.top, p.right, p.bottom)
        if (!gapX && !gapY) {
            canvas.drawBitmap(photo, null, target, SMOOTH)
            return
        }

        drawBackdrop(canvas, width, height, target, framing.backdrop)
        // Los bordes que dan a un hueco se funden un poco con el fondo, para que no se note el corte.
        val layer = canvas.saveLayer(target, null)
        canvas.drawBitmap(photo, null, target, SMOOTH)
        if (gapY) fade(canvas, target, vertical = true, start = p.top > 1, end = p.bottom < height - 1)
        if (gapX) fade(canvas, target, vertical = false, start = p.left > 1, end = p.right < width - 1)
        canvas.restoreToCount(layer)
    }

    private fun drawBackdrop(canvas: Canvas, w: Float, h: Float, target: RectF, backdrop: Backdrop) {
        when (backdrop) {
            Backdrop.BLACK -> canvas.drawRect(0f, 0f, w, h, Paint().apply { color = Color.BLACK })
            // La foto desenfocada sigue en espejo desde sus bordes: así el tono no da un salto.
            Backdrop.BLUR -> canvas.drawRect(0f, 0f, w, h, Paint(SMOOTH).apply {
                shader = BitmapShader(blurred, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
                    setLocalMatrix(Matrix().apply {
                        setScale(target.width() / blurred.width, target.height() / blurred.height)
                        postTranslate(target.left, target.top)
                    })
                }
            })
            Backdrop.COLOR -> {
                val first = Paint().apply { color = edges.first }
                val second = Paint().apply { color = edges.second }
                canvas.drawRect(0f, 0f, w, h, second)
                if (wide) canvas.drawRect(0f, 0f, w, target.centerY(), first) else canvas.drawRect(0f, 0f, target.centerX(), h, first)
            }
        }
    }

    private fun fade(canvas: Canvas, r: RectF, vertical: Boolean, start: Boolean, end: Boolean) {
        val a = if (start) Color.TRANSPARENT else Color.BLACK
        val b = if (end) Color.TRANSPARENT else Color.BLACK
        val paint = Paint().apply {
            shader = LinearGradient(
                r.left, r.top, if (vertical) r.left else r.right, if (vertical) r.bottom else r.top,
                intArrayOf(a, Color.BLACK, Color.BLACK, b), floatArrayOf(0f, FADE, 1 - FADE, 1f), Shader.TileMode.CLAMP,
            )
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(r, paint)
    }

    /** Color medio de los dos bordes que pueden dar a un hueco: arriba y abajo, o los lados. */
    private fun edgeColors(): Pair<Int, Int> {
        val n = max(2, min(photo.width, photo.height) / 100)
        fun mean(x: Int, y: Int, w: Int, h: Int): Int {
            val px = IntArray(w * h).also { photo.getPixels(it, 0, w, x, y, w, h) }
            return Color.rgb(
                px.sumOf { Color.red(it).toLong() }.div(px.size).toInt(),
                px.sumOf { Color.green(it).toLong() }.div(px.size).toInt(),
                px.sumOf { Color.blue(it).toLong() }.div(px.size).toInt(),
            )
        }
        return if (wide) {
            mean(0, 0, photo.width, n) to mean(0, photo.height - n, photo.width, n)
        } else {
            mean(0, 0, n, photo.height) to mean(photo.width - n, 0, n, photo.height)
        }
    }

    companion object {
        /** La foto de [path] ya colocada, en una imagen de [w]×[h]. */
        fun render(path: String, w: Int, h: Int, framing: Framing): Bitmap {
            val photo = decode(path, w, h, framing.zoom)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            FramingRenderer(photo, w, h).draw(Canvas(out), w.toFloat(), h.toFloat(), framing)
            photo.recycle()
            return out
        }

        private val SMOOTH = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private const val FADE = .04f
        private const val MAX_PIXELS = 24_000_000f

        /** Abre la foto (respetando su giro) con detalle de sobra para verla con [zoom], sin pasarse de memoria. */
        fun decode(path: String, screenW: Int, screenH: Int, zoom: Float): Bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width.toFloat()
                val h = info.size.height.toFloat()
                val scale = min(max(screenW / w, screenH / h) * zoom, sqrt(MAX_PIXELS / (w * h)))
                if (scale < 1f) {
                    decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
                }
            }

        /** La foto entera, muy pequeña y desenfocada. */
        private fun blur(photo: Bitmap): Bitmap {
            val scale = 160f / max(photo.width, photo.height)
            val w = (photo.width * scale).roundToInt().coerceAtLeast(2)
            val h = (photo.height * scale).roundToInt().coerceAtLeast(2)
            // Se reduce por mitades: de golpe se perderían píxeles y saldrían motas.
            var small = photo
            while (small.width >= w * 2 && small.height >= h * 2) {
                val half = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
                if (small !== photo) small.recycle()
                small = half
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(small, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), SMOOTH)
            if (small !== photo) small.recycle()

            var px = IntArray(w * h).also { out.getPixels(it, 0, w, 0, 0, w, h) }
            repeat(3) { px = boxBlur(boxBlur(px, w, h, 1, w), h, w, w, 1) }
            out.setPixels(px, 0, w, 0, 0, w, h)
            return out
        }

        /** Media de los vecinos a lo largo de [lines] líneas de [length] píxeles separados por [step]. */
        private fun boxBlur(src: IntArray, length: Int, lines: Int, step: Int, lineStep: Int): IntArray {
            val radius = 11
            val out = IntArray(src.size)
            for (line in 0 until lines) {
                fun at(i: Int) = src[line * lineStep + i.coerceIn(0, length - 1) * step]
                var r = 0
                var g = 0
                var b = 0
                for (i in -radius..radius) at(i).let { r += Color.red(it); g += Color.green(it); b += Color.blue(it) }
                val n = radius * 2 + 1
                for (i in 0 until length) {
                    out[line * lineStep + i * step] = Color.rgb(r / n, g / n, b / n)
                    val add = at(i + radius + 1)
                    val sub = at(i - radius)
                    r += Color.red(add) - Color.red(sub)
                    g += Color.green(add) - Color.green(sub)
                    b += Color.blue(add) - Color.blue(sub)
                }
            }
            return out
        }
    }
}
