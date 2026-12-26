package com.mrfilefixit.feature.image.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.mrfilefixit.core.domain.image.ColourFill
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

class EraseZoomAndHistoryTest {
    private val box = IntSize(400, 300)

    @Test
    fun `a touch on a zoomed and panned view maps back to the same picture point`() {
        val rect = fittedRect(box, 4f / 3f)
        // Zoom 2x around the centre: the screen centre still shows the picture centre.
        val zoom = ViewZoom.NONE.transformed(Offset(200f, 150f), Offset.Zero, 2f, box)
        val centre = normalised(zoom.unzoom(Offset(200f, 150f)), rect)
        assertEquals(0.5f, centre.x, 0.001f)
        assertEquals(0.5f, centre.y, 0.001f)
        // The top-left screen corner now shows the picture's point a quarter in.
        val corner = normalised(zoom.unzoom(Offset.Zero), rect)
        assertEquals(0.25f, corner.x, 0.001f)
        assertEquals(0.25f, corner.y, 0.001f)
    }

    @Test
    fun `zoom stays between 1x and 6x and panning never shows empty margins`() {
        val far = ViewZoom.NONE.transformed(Offset.Zero, Offset(500f, 500f), 20f, box)
        assertEquals(ViewZoom.MAX_ZOOM, far.scale)
        assertEquals(0f, far.offsetX)
        assertEquals(0f, far.offsetY)
        val back = far.transformed(Offset.Zero, Offset(-1e5f, -1e5f), 0.01f, box)
        assertEquals(ViewZoom(1f, 0f, 0f), back)
    }

    @Test
    fun `picture points map to pixels without leaving the bitmap`() {
        assertEquals(0 to 0, bitmapPixel(Offset(-0.1f, 0f), 100, 50))
        assertEquals(99 to 49, bitmapPixel(Offset(1f, 1f), 100, 50))
        assertEquals(50 to 25, bitmapPixel(Offset(0.5f, 0.5f), 100, 50))
    }

    @Test
    fun `colour strokes need a picked colour and undo, redo and reset keep history straight`() {
        val noColour = EraseOptions(mode = EraseMode.COLOUR)
        assertEquals(null, noColour.strokeFor(listOf(0.5f, 0.5f)))

        val picked = noColour.copy(colour = ColourFill.Sample(0xFFC89678.toInt(), 0.02f))
        val stroke = requireNotNull(picked.strokeFor(listOf(0.5f, 0.5f)))
        assertEquals(EraseOptions.DEFAULT_COLOUR_RADIUS, stroke.radius)
        assertEquals(0xFFC89678.toInt(), stroke.fill?.argb)

        val one = picked.withStroke(stroke)
        val two = one.withStroke(stroke.copy(points = listOf(0.1f, 0.1f)))
        val undone = two.undo()
        assertEquals(one.strokes, undone.strokes)
        assertEquals(true, undone.canRedo)
        assertEquals(two.strokes, undone.redoLast().strokes)
        // A new stroke after undo clears redo.
        assertEquals(false, undone.withStroke(stroke).canRedo)
        assertEquals(false, two.reset().canUndo)
        // Auto mode still works alongside: an auto stroke has no fill.
        assertEquals(null, two.copy(mode = EraseMode.AUTO).strokeFor(listOf(0.3f, 0.3f))?.fill)
    }
}
