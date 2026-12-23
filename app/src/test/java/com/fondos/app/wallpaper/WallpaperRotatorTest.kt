package com.fondos.app.wallpaper

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class WallpaperRotatorTest {

    private data class Item(val id: Long, val size: Pair<Int, Int>?)

    @Test
    fun exifOrientationSwapsOnlyNinetyAndTwoSeventy() {
        assertEquals(4000 to 3000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_NORMAL))
        assertEquals(4000 to 3000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(4000 to 3000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertEquals(4000 to 3000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_FLIP_VERTICAL))

        assertEquals(3000 to 4000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(3000 to 4000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(3000 to 4000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(3000 to 4000, applyExifOrientation(4000, 3000, ExifInterface.ORIENTATION_TRANSVERSE))
    }

    @Test
    fun classifySeparatesLandPortIncludesSquaresAndSkipsInvalid() {
        val land = Item(1, 1920 to 1080)
        val port = Item(2, 1080 to 1920)
        val square = Item(3, 1200 to 1200)
        val broken = Item(4, null)
        val zero = Item(5, 0 to 1000)

        val result = classifyByOrientation(listOf(land, port, square, broken, zero)) { it.size }
        assertEquals(listOf(land, square), result.landscape)
        assertEquals(listOf(port, square), result.portrait)
    }

    @Test
    fun selectNextInOrderAdvancesAndWraps() {
        val items = listOf(Item(10, 100 to 50), Item(20, 100 to 50), Item(30, 100 to 50))

        val r0 = selectNext(items, shuffle = false, PickState(position = -1, lastId = -1), { it.id })
        assertEquals(0, r0.newPosition)
        assertEquals(10L, r0.item.id)

        val r1 = selectNext(items, shuffle = false, PickState(position = 0, lastId = 10), { it.id })
        assertEquals(1, r1.newPosition)
        assertEquals(20L, r1.item.id)

        val r2 = selectNext(items, shuffle = false, PickState(position = 2, lastId = 30), { it.id })
        assertEquals(0, r2.newPosition)
        assertEquals(10L, r2.item.id)

        // Si la lista encogió y la posición guardada queda fuera de rango, sigue rotando sin fallar.
        val rShrink = selectNext(items, shuffle = false, PickState(position = 7, lastId = 30), { it.id })
        assertEquals(2, rShrink.newPosition)
        assertEquals(30L, rShrink.item.id)
    }

    @Test
    fun selectNextShuffleNeverRepeatsLastWhenMultipleItems() {
        val items = listOf(Item(1, 100 to 50), Item(2, 100 to 50))
        val rng = Random(42)
        repeat(50) {
            val pick = selectNext(items, shuffle = true, PickState(position = 0, lastId = 1), { it.id }, rng)
            assertNotEquals(1L, pick.item.id)
            assertEquals(2L, pick.item.id)
        }
    }

    @Test
    fun selectNextShuffleAllowsSingleItem() {
        val items = listOf(Item(7, 100 to 50))
        val pick = selectNext(items, shuffle = true, PickState(position = 0, lastId = 7), { it.id }, Random(1))
        assertEquals(7L, pick.item.id)
        assertEquals(0, pick.newPosition)
    }

    @Test
    fun selectPairPicksEachOrientationIndependently() {
        val l1 = Item(1, 2000 to 1000)
        val l2 = Item(2, 1600 to 900)
        val p1 = Item(3, 1000 to 2000)
        val p2 = Item(4, 900 to 1600)

        val first = selectPair(
            items = listOf(l1, l2, p1, p2),
            sizeOf = { it.size },
            shuffle = false,
            landState = PickState(position = -1, lastId = -1),
            portState = PickState(position = 0, lastId = 3),
            idOf = { it.id },
        )!!
        assertEquals(l1, first.land)
        assertEquals(0, first.landPosition)
        assertEquals(p2, first.port)
        assertEquals(1, first.portPosition)
    }

    @Test
    fun selectPairFallsBackWhenOneOrientationIsEmpty() {
        val l1 = Item(1, 2000 to 1000)
        val l2 = Item(2, 1600 to 900)
        val onlyLand = selectPair(
            items = listOf(l1, l2),
            sizeOf = { it.size },
            shuffle = false,
            landState = PickState(position = 0, lastId = 1),
            portState = PickState(position = -1, lastId = -1),
            idOf = { it.id },
        )!!
        assertEquals(l2, onlyLand.land)
        assertEquals(l2, onlyLand.port)
        assertEquals(1, onlyLand.landPosition)
        assertNull(onlyLand.portPosition)

        val p1 = Item(3, 1000 to 2000)
        val onlyPort = selectPair(
            items = listOf(p1),
            sizeOf = { it.size },
            shuffle = true,
            landState = PickState(position = -1, lastId = -1),
            portState = PickState(position = -1, lastId = -1),
            idOf = { it.id },
            random = Random(0),
        )!!
        assertEquals(p1, onlyPort.land)
        assertEquals(p1, onlyPort.port)
        assertNull(onlyPort.landPosition)
        assertEquals(0, onlyPort.portPosition)
    }

    @Test
    fun selectPairHandlesSquaresAndEmptyInput() {
        val s1 = Item(1, 1000 to 1000)
        val s2 = Item(2, 1500 to 1500)

        val pair = selectPair(
            items = listOf(s1, s2),
            sizeOf = { it.size },
            shuffle = true,
            landState = PickState(position = 0, lastId = 1),
            portState = PickState(position = 1, lastId = 2),
            idOf = { it.id },
            random = Random(99),
        )!!
        assertEquals(s2, pair.land)
        assertEquals(s1, pair.port)

        assertNull(
            selectPair(
                items = emptyList<Item>(),
                sizeOf = { it.size },
                shuffle = false,
                landState = PickState(-1, -1),
                portState = PickState(-1, -1),
                idOf = { it.id },
            )
        )
        assertNull(
            selectPair(
                items = listOf(Item(1, null)),
                sizeOf = { it.size },
                shuffle = false,
                landState = PickState(-1, -1),
                portState = PickState(-1, -1),
                idOf = { it.id },
            )
        )
    }
}
