package com.mrfilefixit.core.domain.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CropMathTest {
    private val half = NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f)

    @Test
    fun `free-form corner drag changes width and height independently`() {
        val r = CropMath.drag(
            half,
            CropHandle.BOTTOM_RIGHT,
            dx = 0.1f,
            dy = -0.2f,
            lockNormalized = null,
            minSide = 0.05f,
        )
        assertEquals(0.85f, r.right, TOL)
        assertEquals(0.55f, r.bottom, TOL)
        assertEquals(0.25f, r.left, TOL)
        assertEquals(0.25f, r.top, TOL)
    }

    @Test
    fun `edge handle moves only its own side`() {
        val r = CropMath.drag(half, CropHandle.LEFT, dx = -0.1f, dy = 0.3f, lockNormalized = null, minSide = 0.05f)
        assertEquals(NormalizedRect(0.15f, 0.25f, 0.75f, 0.75f).left, r.left, TOL)
        assertEquals(0.25f, r.top, TOL)
        assertEquals(0.75f, r.bottom, TOL)
    }

    @Test
    fun `frame never leaves the photo or collapses`() {
        val out = CropMath.drag(half, CropHandle.TOP_LEFT, dx = -5f, dy = -5f, lockNormalized = null, minSide = 0.05f)
        assertEquals(0f, out.left, TOL)
        assertEquals(0f, out.top, TOL)
        val tiny = CropMath.drag(half, CropHandle.RIGHT, dx = -5f, dy = 0f, lockNormalized = null, minSide = 0.05f)
        assertEquals(0.05f, tiny.width, TOL)
        val moved = CropMath.drag(half, CropHandle.MOVE, dx = 3f, dy = 3f, lockNormalized = null, minSide = 0.05f)
        assertEquals(1f, moved.right, TOL)
        assertEquals(1f, moved.bottom, TOL)
        assertEquals(half.width, moved.width, TOL)
    }

    @Test
    fun `locked corner drag keeps the shape and stays inside`() {
        val lock = 0.5f
        val start = CropMath.initial(lock)
        assertEquals(lock, start.width / start.height, TOL)
        repeat(20) { i ->
            val handle = CropHandle.entries.filter { it != CropHandle.MOVE }[i % 8]
            val r = CropMath.drag(
                start,
                handle,
                dx = 0.07f * (i - 10),
                dy = -0.05f * (i - 10),
                lockNormalized = lock,
                minSide = 0.05f,
            )
            assertEquals(lock, r.width / r.height, 1e-3f, "handle $handle")
            assertTrue(r.left >= 0f && r.top >= 0f && r.right <= 1f && r.bottom <= 1f)
        }
    }

    private companion object {
        const val TOL = 1e-4f
    }
}
