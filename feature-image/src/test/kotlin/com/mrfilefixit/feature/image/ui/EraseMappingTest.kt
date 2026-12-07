package com.mrfilefixit.feature.image.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EraseMappingTest {
    @Test
    fun `a panorama wider than the box is letterboxed and touches map onto it`() {
        // 4:1 panorama in a box clamped to 3:1: the picture is 300 x 75, centred, with 12.5 px bands.
        val rect = fittedRect(IntSize(300, 100), 4f)
        assertEquals(12.5f, rect.top, 0.01f)
        assertEquals(87.5f, rect.bottom, 0.01f)
        val centre = normalised(Offset(150f, 50f), rect)
        assertEquals(0.5f, centre.x, 0.001f)
        assertEquals(0.5f, centre.y, 0.001f)
        // A touch on the picture's top edge is 0, not 0.125 as box-relative mapping gave.
        assertEquals(0f, normalised(Offset(10f, 12.5f), rect).y, 0.001f)
    }

    @Test
    fun `a tall picture in a wide box is pillarboxed`() {
        val rect = fittedRect(IntSize(200, 100), 0.5f)
        assertEquals(75f, rect.left, 0.01f)
        assertEquals(125f, rect.right, 0.01f)
        assertEquals(1f, normalised(Offset(130f, 100f), rect).x, 0.001f)
    }

    @Test
    fun `matching shapes map one to one`() {
        val rect = fittedRect(IntSize(400, 300), 4f / 3f)
        val p = normalised(Offset(100f, 75f), rect)
        assertEquals(0.25f, p.x, 0.001f)
        assertEquals(0.25f, p.y, 0.001f)
    }
}
