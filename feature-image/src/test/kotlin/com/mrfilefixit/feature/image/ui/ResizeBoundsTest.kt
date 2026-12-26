package com.mrfilefixit.feature.image.ui

import com.mrfilefixit.core.domain.file.FileRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ResizeBoundsTest {
    @Test
    fun `usable sides have no error`() {
        assertEquals(null to null, ResizeBounds.errors("413", "531"))
        assertEquals(null to null, ResizeBounds.errors("1", "8000"))
    }

    @Test
    fun `empty, zero and oversized sides are flagged on their own field`() {
        assertEquals(ResizeSizeError.EMPTY to null, ResizeBounds.errors("", "531"))
        assertEquals(null to ResizeSizeError.TOO_SMALL, ResizeBounds.errors("413", "0"))
        assertEquals(ResizeSizeError.TOO_LARGE to null, ResizeBounds.errors("8001", "100"))
    }

    @Test
    fun `a box over the pixel cap flags the height`() {
        assertEquals(null to ResizeSizeError.TOO_MANY_PIXELS, ResizeBounds.errors("8000", "8000"))
    }

    @Test
    fun `fit shrinks a big photo into every bound and keeps its shape`() {
        val (w, h) = ResizeBounds.fit(12_000, 9_000)
        assertEquals(null to null, ResizeBounds.errors(w.toString(), h.toString()))
        assertEquals(12_000f / 9_000, w.toFloat() / h, 0.01f)
        assertEquals(1080 to 720, ResizeBounds.fit(1080, 720))
    }

    @Test
    fun `resize cannot run with an invalid size and reads out a valid one`() {
        val files = listOf(FileRef("content://a", "a.jpg", "image/jpeg", 10L))
        val bad = ImageToolUiState(files = files, options = ImageOptions(width = "0", height = "100"))
        assertFalse(bad.canRun)
        assertNull(bad.resizeTarget)
        val good = ImageToolUiState(files = files, options = ImageOptions(width = "413", height = "531"))
        assertTrue(good.canRun)
        assertEquals(413 to 531, good.resizeTarget)
    }

    @Test
    fun `rotate waits for an angle`() {
        val files = listOf(FileRef("content://a", "a.jpg", "image/jpeg", 10L))
        val state = ImageToolUiState(tool = ImageTool.ROTATE, files = files)
        assertFalse(state.canRun)
        assertTrue(state.copy(options = state.options.copy(degrees = 90)).canRun)
    }
}
