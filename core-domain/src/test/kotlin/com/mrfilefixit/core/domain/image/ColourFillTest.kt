package com.mrfilefixit.core.domain.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ColourFillTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun r(p: Int) = (p shr 16) and 0xFF

    @Test
    fun `the eyedropper takes a trimmed mean, so one dust or highlight pixel does not decide the colour`() {
        val skin = argb(200, 150, 120)
        val pixels = IntArray(25) { skin }
        pixels[12] = argb(255, 255, 255) // a highlight right on the spot
        pixels[3] = argb(0, 0, 0) // a dark speck
        val sample = ColourFill.sample(pixels, 5, 5, 2, 2)
        assertEquals(skin, sample.argb)
        assertEquals(0f, sample.grain, 0.001f)
    }

    @Test
    fun `the patch is clamped at the picture's edge`() {
        val pixels = IntArray(9) { argb(10, 20, 30) }
        assertEquals(argb(10, 20, 30), ColourFill.sample(pixels, 3, 3, 0, 0).argb)
    }

    @Test
    fun `a stroke covers its core fully, fades at the edge and leaves the rest untouched`() {
        val size = 100
        val ink = argb(20, 20, 20)
        val pixels = IntArray(size * size) { ink }
        val fill = StrokeFill(argb(200, 150, 120), opacity = 1f, softness = 0.5f)
        // A horizontal stroke through the middle, radius 0.1 of 100 px = 10 px (core 5 px).
        val erase = ObjectErase(listOf(EraseStroke(listOf(0.2f, 0.5f, 0.8f, 0.5f), 0.1f, fill)))
        ColourFill.paint(pixels, 0, 0, size, size, size, size, erase)
        assertEquals(200, r(pixels[50 * size + 50]), "core")
        val edge = r(pixels[58 * size + 50])
        assertTrue(edge in 21..199, "soft edge $edge")
        assertEquals(ink, pixels[70 * size + 50], "outside")
        assertEquals(ink, pixels[50 * size + 5], "beyond the stroke's end")
    }

    @Test
    fun `a region of interest paints the same pixels as the whole picture`() {
        val size = 80
        val base = IntArray(size * size) { argb(it % 256, 40, 90) }
        val erase = ObjectErase(
            listOf(
                EraseStroke(listOf(0.5f, 0.5f, 0.6f, 0.55f), 0.05f, StrokeFill(argb(9, 99, 199), 0.7f, 0.6f, 0.05f)),
            ),
        )
        val whole = base.copyOf()
        ColourFill.paint(whole, 0, 0, size, size, size, size, erase)
        val left = 30
        val top = 30
        val roi = IntArray(30 * 30) { i -> base[(top + i / 30) * size + left + i % 30] }
        ColourFill.paint(roi, left, top, 30, 30, size, size, erase)
        for (i in roi.indices) assertEquals(whole[(top + i / 30) * size + left + i % 30], roi[i])
    }

    @Test
    fun `Auto erase ignores colour strokes and colour fill ignores auto strokes`() {
        val auto = EraseStroke(listOf(0.5f, 0.5f), 0.05f)
        val colour = EraseStroke(listOf(0.2f, 0.2f), 0.05f, StrokeFill(argb(1, 2, 3), 1f, 0f))
        val erase = ObjectErase(listOf(auto, colour))
        assertEquals(listOf(auto), erase.autoStrokes)
        assertEquals(listOf(colour), erase.colourStrokes)
        val mask = erase.rasterize(100, 100)
        assertTrue(mask[50 * 100 + 50])
        assertTrue(!mask[20 * 100 + 20])
    }
}
