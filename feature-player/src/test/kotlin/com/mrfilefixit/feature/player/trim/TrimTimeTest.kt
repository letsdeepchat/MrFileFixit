package com.mrfilefixit.feature.player.trim

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TrimTimeTest {
    @Test
    fun `times show and read back to the millisecond`() {
        assertEquals("01:23.456", formatExact(83_456))
        assertEquals("1:02:03.004", formatExact(3_723_004))
        for (ms in listOf(0L, 7, 59_999, 83_456, 3_723_004)) assertEquals(ms, parseExact(formatExact(ms)))
    }

    @Test
    fun `short forms are read and nonsense is not`() {
        assertEquals(83_400L, parseExact("83.4"))
        assertEquals(83_000L, parseExact("1:23"))
        assertEquals(1_500L, parseExact("1,5"))
        for (bad in listOf("", "a", "1:75", "-1", "1:2:3:4")) assertNull(parseExact(bad), bad)
    }

    @Test
    fun `the ends never cross and stay inside the file`() {
        val range = TrimRange(0, 10_000, 10_000)
        assertEquals(9_800L, range.withStart(20_000).startMs)
        assertEquals(200L, range.withEnd(-5).endMs)
        assertEquals(10_000L, range.withEnd(99_999).endMs)
        assertEquals(TrimRange(0, 100, 100), TrimRange(0, 100, 100).withStart(50).withEnd(20))
    }
}
