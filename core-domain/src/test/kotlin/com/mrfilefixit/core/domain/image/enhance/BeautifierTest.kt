package com.mrfilefixit.core.domain.image.enhance

import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BeautifierTest {
    private val w = 64
    private val h = 64

    private fun rgb(r: Int, g: Int, b: Int) =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun red(p: Int) = (p shr 16) and 0xFF

    /** Skin tone with blotchy noise of +-6 levels. */
    private fun noisySkin(seed: Int = 1): IntArray {
        val random = Random(seed)
        return IntArray(w * h) {
            val n = random.nextInt(-6, 7)
            rgb(200 + n, 150 + n, 125 + n)
        }
    }

    private fun variance(pixels: IntArray): Double {
        val reds = pixels.map { red(it).toDouble() }
        val mean = reds.average()
        return reds.sumOf { (it - mean) * (it - mean) } / reds.size
    }

    @Test
    fun `smooths blotchy skin`() {
        val skin = noisySkin()
        val out = Beautifier.smooth(skin, w, h, strength = 1f, radius = 3)
        assertTrue(variance(out) < variance(skin) * 0.5, "variance ${variance(out)} vs ${variance(skin)}")
    }

    @Test
    fun `leaves non-skin colours alone`() {
        val random = Random(2)
        val sky = IntArray(w * h) { rgb(60 + random.nextInt(-6, 7), 120, 220) }
        assertArrayEquals(sky, Beautifier.smooth(sky, w, h, strength = 1f, radius = 3))
    }

    @Test
    fun `keeps a hard edge on skin sharp`() {
        // Left half light skin, right half much darker skin: the boundary must not be smeared.
        val pixels = IntArray(w * h) { i -> if (i % w < w / 2) rgb(225, 175, 150) else rgb(150, 100, 80) }
        val out = Beautifier.smooth(pixels, w, h, strength = 1f, radius = 4)
        val row = 10 * w
        assertTrue(kotlin.math.abs(red(out[row + w / 2 - 1]) - 225) <= 12)
        assertTrue(kotlin.math.abs(red(out[row + w / 2]) - 150) <= 12)
    }

    @Test
    fun `zero strength changes nothing`() {
        val skin = noisySkin()
        assertArrayEquals(skin, Beautifier.smooth(skin, w, h, strength = 0f))
        val grade = Beautifier.Grade.from(skin, 0f)
        assertEquals(0, Beautifier.Grade.maxShift(grade))
    }

    @Test
    fun `brightens an underexposed photo and warms it`() {
        val dark = IntArray(w * h) { rgb(50, 50, 50) }
        val grade = Beautifier.Grade.from(dark, 1f)
        val out = grade.applyPixel(dark[0])
        assertTrue(red(out) > 60, "red ${red(out)}")
        assertTrue(red(out) > (out and 0xFF), "warmer: red above blue")
    }

    @Test
    fun `banded smoothing matches whole-picture smoothing`() = runTest {
        val skin = noisySkin(3)
        val whole = Beautifier.smooth(skin, w, h, strength = 0.8f)
        val banded = skin.copyOf()
        Beautifier.smoothInBands(
            width = w,
            height = h,
            strength = 0.8f,
            bandRows = 10,
            read = { top, count, into, offset -> skin.copyInto(into, offset, top * w, (top + count) * w) },
            write = { top, count, from, offset -> from.copyInto(banded, top * w, offset, offset + count * w) },
        )
        assertArrayEquals(whole, banded)
    }
}
