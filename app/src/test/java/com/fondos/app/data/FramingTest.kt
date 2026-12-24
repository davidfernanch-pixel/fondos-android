package com.fondos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FramingTest {
    // Pantalla del Pixel y una foto 9:16, que sobra por los lados.
    private val bw = 1280f
    private val bh = 2856f
    private val iw = 900f
    private val ih = 1600f
    private val whole = Framing.wholeZoom(iw, ih, bw, bh)

    private fun Framing.placed() = place(iw, ih, bw, bh)

    @Test
    fun `sin ajustar llena la pantalla y recorta igual por los dos lados`() {
        val p = Framing().placed()
        assertEquals(bh, p.height, .01f)
        assertEquals(-p.left, p.right - bw, .01f)
        assertTrue(Framing().isDefault)
    }

    @Test
    fun `entera ocupa todo el ancho y no se sale`() {
        val p = Framing(zoom = whole).placed()
        assertEquals(0f, p.left, .01f)
        assertEquals(bw, p.width, .01f)
        assertEquals(p.top, bh - p.bottom, .01f)
        assertTrue(p.top > 0)
    }

    @Test
    fun `arriba y abajo pegan la foto a ese borde, sobre o falte foto`() {
        for (zoom in listOf(whole, 1.5f)) {
            assertEquals(0f, Framing(zoom, alignY = 1f).placed().top, .01f)
            assertEquals(bh, Framing(zoom, alignY = -1f).placed().bottom, .01f)
        }
        assertEquals(0f, Framing(alignX = 1f).placed().left, .01f)
        assertEquals(bw, Framing(alignX = -1f).placed().right, .01f)
    }

    @Test
    fun `la alineacion se recupera del sitio en que esta`() {
        for (zoom in listOf(whole, .9f, 1f, 2.3f)) for (a in listOf(-1f, -.4f, 0f, .7f, 1f)) {
            val p = Framing(zoom, a, a).placed()
            if (kotlin.math.abs(p.width - bw) > 1) assertEquals(a, alignmentFor(p.left, p.width, bw), .001f)
            if (kotlin.math.abs(p.height - bh) > 1) assertEquals(a, alignmentFor(p.top, p.height, bh), .001f)
        }
        assertEquals(0f, alignmentFor(0f, bw, bw), 0f)
    }

    @Test
    fun `el zoom no baja de verla entera ni la saca de la pantalla`() {
        assertEquals(Framing(zoom = whole).placed(), Framing(zoom = .01f).placed())
        assertEquals(Framing(alignX = 1f).placed(), Framing(alignX = 9f).placed())
    }

    @Test
    fun `se guarda y se lee igual, y lo estropeado se ignora`() {
        val f = Framing(.75f, -.25f, 1f, Backdrop.COLOR)
        assertEquals(f, Framing.decode(f.encode()))
        listOf(null, "", "1;2;3", "a;0;0;BLUR", "NaN;0;0;BLUR", "1;0;0;ROSA").forEach { assertNull(Framing.decode(it)) }
    }
}
