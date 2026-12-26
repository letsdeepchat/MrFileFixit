package com.mrfilefixit.core.domain.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MaskRefinementTest {
    private val w = 60
    private val h = 60

    private fun mask(value: (Int, Int) -> Float) = FloatArray(w * h) { value(it % w, it / w) }

    @Test
    fun `specks away from the subject are dropped, the subject and its holes are kept`() {
        // A body (x 20..39) with a hole (gap between arm and body) at x 28..31, plus a speck at the corner.
        val m = mask { x, y ->
            when {
                x in 28..31 && y in 20..39 -> 0.05f
                x in 20..39 && y in 10..55 -> 0.9f
                x in 2..4 && y in 2..4 -> 0.8f
                else -> 0f
            }
        }
        val kept = MaskRefinement.keepConnected(m, w, h)
        assertEquals(0.9f, kept[30 * w + 22])
        assertEquals(0f, kept[3 * w + 3], "speck removed")
        assertEquals(0f, kept[30 * w + 29], "the gap between arm and body stays transparent")
    }

    @Test
    fun `a weak part connected to the body, such as a raised hand, survives`() {
        val m = mask { x, y ->
            when {
                x in 20..39 && y in 20..55 -> 0.9f
                x in 40..50 && y in 20..23 -> 0.3f // the arm, weakly detected but attached
                else -> 0f
            }
        }
        val kept = MaskRefinement.keepConnected(m, w, h)
        assertEquals(0.3f, kept[21 * w + 48])
    }

    @Test
    fun `colour evidence opens a background-coloured gap and firms up a person-coloured rim`() {
        val skin = floatArrayOf(0.85f, 0.6f, 0.45f)
        val wall = floatArrayOf(0.2f, 0.4f, 0.8f)
        // Left half person (skin), right half wall; an unsure strip in the middle of each.
        val isPerson = { x: Int -> x < w / 2 }
        val image = Array(3) { c -> FloatArray(w * h) { i -> if (isPerson(i % w)) skin[c] else wall[c] } }
        val m = mask { x, _ ->
            when {
                x in 25..29 -> 0.5f // unsure, but skin coloured
                x in 30..34 -> 0.5f // unsure, but wall coloured
                isPerson(x) -> 0.95f
                else -> 0.02f
            }
        }
        val refined = MaskRefinement.colourRefine(image, m, w, h)
        assertTrue(refined[30 * w + 27] > 0.8f, "skin rim ${refined[30 * w + 27]}")
        assertTrue(refined[30 * w + 32] < 0.2f, "wall gap ${refined[30 * w + 32]}")
        // Confident pixels are the model's call.
        assertEquals(0.02f, refined[30 * w + 50])
    }
}
