package com.fondos.app.data

import android.content.Context
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Qué se pone en los huecos cuando la foto no llena la pantalla. */
enum class Backdrop { BLUR, COLOR, BLACK }

/**
 * Cómo se coloca una foto en la pantalla.
 *
 * [zoom] es relativo a llenar la pantalla: 1 la llena justo, menos deja huecos y más la acerca.
 * [alignX] y [alignY] van de -1 a 1: con 1 se ve el borde izquierdo (o el de arriba) de la foto
 * pegado al de la pantalla, con -1 el contrario y con 0 queda centrada.
 */
data class Framing(
    val zoom: Float = 1f,
    val alignX: Float = 0f,
    val alignY: Float = 0f,
    val backdrop: Backdrop = Backdrop.BLUR,
) {
    /** True si es lo mismo que recortar por el centro, que es lo que se hace sin ajustar nada. */
    val isDefault: Boolean get() = zoom == 1f && alignX == 0f && alignY == 0f

    fun encode(): String = String.format(Locale.ROOT, "%.5f;%.5f;%.5f;%s", zoom, alignX, alignY, backdrop.name)

    companion object {
        const val MAX_ZOOM = 4f

        fun decode(text: String?): Framing? {
            val p = text?.split(';') ?: return null
            if (p.size != 4) return null
            val n = p.take(3).map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }
            val backdrop = Backdrop.entries.firstOrNull { it.name == p[3] } ?: return null
            return Framing(n[0], n[1], n[2], backdrop)
        }

        /** Zoom con el que la foto se ve entera. Es 1 si tiene la misma forma que la pantalla. */
        fun wholeZoom(imageW: Float, imageH: Float, boxW: Float, boxH: Float): Float {
            val sx = boxW / imageW
            val sy = boxH / imageH
            return min(sx, sy) / max(sx, sy)
        }
    }
}

/** Rectángulo que ocupa la foto en la pantalla; puede sobresalir. */
data class Placement(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/** Coloca una foto de [imageW]×[imageH] en una pantalla de [boxW]×[boxH]. */
fun Framing.place(imageW: Float, imageH: Float, boxW: Float, boxH: Float): Placement {
    val z = zoom.coerceIn(Framing.wholeZoom(imageW, imageH, boxW, boxH), Framing.MAX_ZOOM)
    val scale = max(boxW / imageW, boxH / imageH) * z
    val w = imageW * scale
    val h = imageH * scale
    // Si sobresale, alinear a la izquierda la mueve a la derecha; si no llega, al revés.
    fun start(size: Float, box: Float, align: Float) = (box - size) / 2 + align.coerceIn(-1f, 1f) * (size - box) / 2
    return Placement(start(w, boxW, alignX), start(h, boxH, alignY), w, h)
}

/** Lo contrario de [place]: la alineación que corresponde a tener el borde en [start]. */
fun alignmentFor(start: Float, size: Float, box: Float): Float {
    val slack = (size - box) / 2
    return if (abs(slack) < .5f) 0f else ((start + slack) / slack).coerceIn(-1f, 1f)
}

/** Guarda el ajuste de cada foto por el nombre de su archivo. Sin ajuste, se recorta por el centro. */
object FramingStore {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("framing", Context.MODE_PRIVATE)

    fun get(context: Context, path: String): Framing? = Framing.decode(prefs(context).getString(File(path).name, null))

    /** Todos los ajustes guardados, por nombre de archivo. */
    fun all(context: Context): Map<String, Framing> =
        prefs(context).all.mapNotNull { (k, v) -> Framing.decode(v as? String)?.let { k to it } }.toMap()

    fun set(context: Context, path: String, framing: Framing) {
        val key = File(path).name
        prefs(context).edit().apply { if (framing.isDefault) remove(key) else putString(key, framing.encode()) }.apply()
    }

    fun remove(context: Context, paths: List<String>) {
        prefs(context).edit().apply { paths.forEach { remove(File(it).name) } }.apply()
    }
}
