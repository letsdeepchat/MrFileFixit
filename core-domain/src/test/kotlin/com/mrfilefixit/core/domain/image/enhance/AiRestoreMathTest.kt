package com.mrfilefixit.core.domain.image.enhance

import kotlin.math.exp
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AiRestoreMathTest {
    @Test
    fun `a soft photo is fed to the model smaller than a sharp one`() {
        val side = 768
        val sharp = checker(side, side, cell = 3)
        // A smooth picture enlarged three times: its detail fits in a third of its size.
        val soft = LanczosResampler(side / 3, side / 3, side, side).resize(blobs(side / 3, side / 3))
        val sharpSide = AiRestoreMath.aiLongSide(sharp, side, side, 3000)
        val softSide = AiRestoreMath.aiLongSide(soft, side, side, 3000)
        assertEquals(AiRestoreMath.MAX_SIDE, sharpSide)
        assertTrue(softSide < sharpSide, "soft $softSide, sharp $sharpSide")
        assertTrue(softSide >= AiRestoreMath.MIN_SIDE)
    }

    @Test
    fun `the model never gets a picture larger than the original`() {
        val pixels = checker(200, 150, cell = 2)
        assertEquals(200, AiRestoreMath.aiLongSide(pixels, 200, 150, 200))
        assertEquals(300, AiRestoreMath.aiLongSide(checker(300, 300, 1), 300, 300, 300))
    }

    @Test
    fun `tiles cover every pixel exactly once and read inside the picture`() {
        listOf(500 to 333, 64 to 40, 128 to 128, 129 to 300).forEach { (w, h) ->
            val covered = IntArray(w * h)
            AiRestoreMath.tiles(w, h).forEach { t ->
                assertTrue(t.readX >= 0 && t.readY >= 0)
                assertTrue(t.keepX >= t.readX && t.keepY >= t.readY)
                assertTrue(t.keepX + t.keepW <= t.readX + AiRestoreMath.TILE)
                assertTrue(t.keepY + t.keepH <= t.readY + AiRestoreMath.TILE)
                for (y in t.keepY until t.keepY + t.keepH) {
                    for (x in t.keepX until t.keepX + t.keepW) covered[y * w + x]++
                }
            }
            assertTrue(covered.all { it == 1 }, "$w x $h")
        }
    }

    @Test
    fun `tiles away from the border keep context on every side`() {
        val pad = AiRestoreMath.TILE_PAD
        AiRestoreMath.tiles(600, 400).forEach { t ->
            if (t.keepX > 0) assertTrue(t.keepX - t.readX >= pad)
            if (t.keepY > 0) assertTrue(t.keepY - t.readY >= pad)
            if (t.keepX + t.keepW < 600) assertTrue(t.readX + AiRestoreMath.TILE - (t.keepX + t.keepW) >= pad)
            if (t.keepY + t.keepH < 400) assertTrue(t.readY + AiRestoreMath.TILE - (t.keepY + t.keepH) >= pad)
        }
    }

    @Test
    fun `zero strength keeps the original and full strength takes the model result`() {
        val original = intArrayOf(argb(100, 120, 140), argb(10, 20, 30))
        val ai = intArrayOf(argb(110, 130, 150), argb(40, 50, 60))
        val zero = original.copyOf()
        AiRestoreMath.combine(zero, ai, original, 0, 2, 0f, 3f)
        assertEquals(original.toList(), zero.toList())
        val full = original.copyOf()
        // low == original: there is no detail beyond what the model saw, so the result is the model's.
        AiRestoreMath.combine(full, ai, original, 0, 2, 1f, 3f)
        assertEquals(ai.toList(), full.toList())
    }

    @Test
    fun `fine detail the model did not see is put back but small noise is not`() {
        val low = intArrayOf(argb(100, 100, 100), argb(100, 100, 100))
        val original = intArrayOf(argb(150, 150, 150), argb(101, 101, 101))
        val ai = low.copyOf()
        val out = original.copyOf()
        AiRestoreMath.combine(out, ai, low, 0, 2, 1f, 3f)
        assertEquals(100 + (AiRestoreMath.DETAIL_SHARE * 50).toInt(), red(out[0]))
        assertEquals(100, red(out[1]), "noise came back")
    }

    @Test
    fun `a hard edge the model already sharpened gets no halo`() {
        // Bright side of an edge: the model drew it at 200, the original is 180 and the shrunken copy 140.
        // Without the limit, 200 + 0.8 * 40 = 232 would be a bright rim brighter than either picture.
        val low = intArrayOf(argb(140, 140, 140), argb(60, 60, 60))
        val original = intArrayOf(argb(180, 180, 180), argb(30, 30, 30))
        val ai = intArrayOf(argb(200, 200, 200), argb(20, 20, 20))
        val out = original.copyOf()
        AiRestoreMath.combine(out, ai, low, 0, 2, 1f, 3f)
        assertEquals(200 + AiRestoreMath.HALO_MARGIN, red(out[0]), "bright rim")
        assertEquals(20 - AiRestoreMath.HALO_MARGIN, red(out[1]), "dark rim")
    }

    @Test
    fun `the model's own rim along an edge is kept inside the original's local range`() {
        // One row: a bright plateau (200) next to a dark one (40). The model draws a rim of 235 and a dip of 10.
        val width = 12
        val original = IntArray(width) { if (it < 6) argb(200, 200, 200) else argb(40, 40, 40) }
        val ai = IntArray(width) { x ->
            when (x) {
                5 -> argb(235, 235, 235)
                6 -> argb(10, 10, 10)
                else -> original[x]
            }
        }
        val range = AiRestoreMath.LocalRange(original, width, 1, 2, 0, 1)
        val out = original.copyOf()
        AiRestoreMath.combine(out, ai, original.copyOf(), 0, width, 1f, 3f, range)
        assertEquals(200 + AiRestoreMath.RANGE_MARGIN, red(out[5]), "bright rim")
        assertEquals(40 - AiRestoreMath.RANGE_MARGIN, red(out[6]), "dark dip")
        assertEquals(200, red(out[0]))
        assertEquals(40, red(out[11]))
    }

    @Test
    fun `local range matches a brute force window minimum and maximum`() {
        val width = 17
        val rows = 9
        val pixels = IntArray(width * rows) { i -> argb((i * 37) % 256, (i * 91) % 256, (i * 13) % 256) }
        val radius = 2
        val first = 3
        val count = 4
        val range = AiRestoreMath.LocalRange(pixels, width, rows, radius, first, count, smooth = false)
        for (y in 0 until count) {
            for (x in 0 until width) {
                var lo = 255
                var hi = 0
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val yy = first + y + dy
                        val xx = x + dx
                        if (yy in 0 until rows && xx in 0 until width) {
                            val v = red(pixels[yy * width + xx])
                            lo = minOf(lo, v)
                            hi = maxOf(hi, v)
                        }
                    }
                }
                val i = y * width + x
                // Inside the picture the window is exact; at the ends it may only be wider.
                assertTrue(range.limit(-100f, i, 16, 255) <= lo - AiRestoreMath.RANGE_MARGIN, "low at $x,$y")
                assertTrue(range.limit(400f, i, 16, 0) >= hi + AiRestoreMath.RANGE_MARGIN, "high at $x,$y")
                if (x in radius until width - radius * 3) {
                    val low = range.limit(-100f, i, 16, 255)
                    val high = range.limit(400f, i, 16, 0)
                    assertEquals((lo - AiRestoreMath.RANGE_MARGIN).toFloat(), low, "low at $x,$y")
                    assertEquals((hi + AiRestoreMath.RANGE_MARGIN).toFloat(), high, "high at $x,$y")
                }
            }
        }
    }

    @Test
    fun `a single bright point of real detail is kept, but grain does not widen the range`() {
        val width = 5
        val original = IntArray(width * width) { argb(100, 100, 100) }.also { it[12] = argb(130, 130, 130) }
        val range = AiRestoreMath.LocalRange(original, width, width, 2, 0, width)
        // The point itself may keep its own value.
        assertEquals(130f, range.limit(130f, 12, 16, 130))
        // Its neighbours may not be pushed up to the grain: the 3 x 3 average around them is about 103.
        assertEquals(103f + AiRestoreMath.RANGE_MARGIN, range.limit(130f, 11, 16, 100))
    }

    @Test
    fun `halo radius follows how far the model input was enlarged`() {
        assertEquals(6, AiRestoreMath.haloRadius(2700, 512))
        assertEquals(1, AiRestoreMath.haloRadius(400, 512))
        assertEquals(AiRestoreMath.MAX_HALO_RADIUS, AiRestoreMath.haloRadius(12000, 256))
    }

    @Test
    fun `alpha is kept`() {
        val original = intArrayOf(0x40000000 or (90 shl 16) or (90 shl 8) or 90)
        AiRestoreMath.combine(original, intArrayOf(argb(200, 200, 200)), original.copyOf(), 0, 1, 1f, 3f)
        assertEquals(0x40, original[0] ushr 24)
    }

    @Test
    fun `fingerprint tells pictures apart`() {
        val a = checker(20, 10, 2)
        val b = a.copyOf().also { it[5] = it[5] xor 1 }
        assertEquals(AiRestoreMath.fingerprint(a, 20, 10), AiRestoreMath.fingerprint(a.copyOf(), 20, 10))
        assertTrue(AiRestoreMath.fingerprint(a, 20, 10) != AiRestoreMath.fingerprint(b, 20, 10))
        assertTrue(AiRestoreMath.fingerprint(a, 20, 10) != AiRestoreMath.fingerprint(a, 10, 20))
    }

    private fun checker(w: Int, h: Int, cell: Int): IntArray = IntArray(w * h) { i ->
        val v = if (((i % w) / cell + (i / w) / cell) % 2 == 0) 40 else 210
        argb(v, v, v)
    }

    /** A smooth picture: a few soft Gaussian blobs. */
    private fun blobs(w: Int, h: Int): IntArray {
        val random = Random(7)
        val centres = List(12) { Triple(random.nextInt(w), random.nextInt(h), 8 + random.nextInt(24)) }
        return IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var v = 60.0
            centres.forEach { (cx, cy, r) ->
                val d2 = ((x - cx) * (x - cx) + (y - cy) * (y - cy)).toDouble()
                v += 120 * exp(-d2 / (2.0 * r * r))
            }
            val c = v.toInt().coerceIn(0, 255)
            argb(c, c, c)
        }
    }

    private fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun red(p: Int): Int = (p shr 16) and 0xFF
}
