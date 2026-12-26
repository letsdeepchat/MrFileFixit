package com.mrfilefixit.feature.image.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RotatePreviewTest {
    @Test
    fun `quarter turns swap the frame, half turns do not`() {
        assertTrue(isQuarterTurn(90))
        assertTrue(isQuarterTurn(270))
        assertFalse(isQuarterTurn(0))
        assertFalse(isQuarterTurn(180))
        assertEquals(4f / 3f, turnedAspect(3f / 4f, 90), 1e-4f)
        assertEquals(3f / 4f, turnedAspect(3f / 4f, 180), 1e-4f)
    }

    @Test
    fun `the turned child fills its frame at rest and shrinks mid-turn`() {
        // A 300 x 400 portrait frame turned 90 degrees: frame 400 x 300, child laid out 300 x 400.
        assertEquals(1f, turnFitScale(90f, 300, 400, 400, 300), 1e-4f)
        assertEquals(1f, turnFitScale(180f, 400, 300, 400, 300), 1e-4f)
        assertTrue(turnFitScale(45f, 300, 400, 400, 300) < 1f)
        assertEquals(0.75f, turnFitScale(0f, 300, 400, 400, 300), 1e-4f)
    }
}
