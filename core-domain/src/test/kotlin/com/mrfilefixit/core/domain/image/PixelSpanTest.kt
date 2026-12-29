package com.mrfilefixit.core.domain.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PixelSpanTest {
    @Test
    fun `a 1 to 1 crop of a 4000 x 3000 photo is exactly square`() {
        val imageAspect = 4000f / 3000f
        val rect = CropMath.initial(1f / imageAspect)
        val w = pixelSpan(rect.width, 4000)
        val h = pixelSpan(rect.height, 3000)
        assertEquals(3000, w)
        assertEquals(3000, h)
    }

    @Test
    fun `float error just under a whole pixel rounds up`() {
        assertEquals(3000, pixelSpan(0.74999994f, 4000))
        assertEquals(2999, pixelSpan(2999.2f / 4000f, 4000))
    }

    @Test
    fun `span stays inside the image and at least one pixel`() {
        assertEquals(1, pixelSpan(0f, 100))
        assertEquals(100, pixelSpan(1.0001f, 100))
    }
}
