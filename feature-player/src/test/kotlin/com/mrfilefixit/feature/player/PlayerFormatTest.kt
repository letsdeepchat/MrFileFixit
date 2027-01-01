package com.mrfilefixit.feature.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerFormatTest {
    @Test
    fun `times read like a player clock`() {
        assertEquals("0:00", formatTime(-5))
        assertEquals("1:15", formatTime(75_000))
        assertEquals("1:02:05", formatTime(3_725_000))
    }

    @Test
    fun `speeds drop trailing zeros`() {
        assertEquals("1x", formatSpeed(1f))
        assertEquals("0.5x", formatSpeed(0.5f))
        assertEquals("1.25x", formatSpeed(1.25f))
        assertEquals("2x", formatSpeed(2f))
    }

    @Test
    fun `a full-width drag moves 90 seconds, clamped to the file`() {
        assertEquals(100_000, scrubTarget(10_000, 1f, 600_000))
        assertEquals(0, scrubTarget(10_000, -1f, 600_000))
        assertEquals(600_000, scrubTarget(590_000, 1f, 600_000))
        // A 30 s clip: the full width is the whole clip.
        assertEquals(15_000, scrubTarget(0, 0.5f, 30_000))
    }
}
