package com.mrfilefixit.feature.player

import androidx.media3.common.MimeTypes
import java.util.Date
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The +10 s / -10 s and speed rules behind the AAC and WAV fix. On device the same steps were the manual check:
 * open an .mp3, an ADTS .aac and a .wav, tap +10 s three times, -10 s once, drag the seek bar, and set 0.5x, 2x
 * and 3x, then seek again and check the speed stays.
 */
class PlaybackControlsTest {
    @Test
    fun `forward 10 s moves forward, never back to the start`() {
        // The AAC bug: +10 s on a file the player could not seek restarted it from 0.
        assertEquals(40_000L, seekTarget(30_000, 10_000, 180_000, seekable = true))
        assertEquals(40_000L, seekTarget(30_000, 10_000, durationMs = 0, seekable = true))
    }

    @Test
    fun `a file that cannot seek is left alone instead of restarting`() {
        assertNull(seekTarget(30_000, 10_000, 180_000, seekable = false))
        assertNull(seekTarget(30_000, -10_000, 180_000, seekable = false))
    }

    @Test
    fun `seeks are clamped to the file`() {
        assertEquals(0L, seekTarget(4_000, -10_000, 180_000, seekable = true))
        assertEquals(180_000L, seekTarget(175_000, 10_000, 180_000, seekable = true))
        // An unknown position (negative) counts as 0, never below.
        assertEquals(10_000L, seekTarget(-1, 10_000, 180_000, seekable = true))
    }

    @Test
    fun `speeds stay between 0_25x and 4x in 0_05x steps`() {
        assertEquals(0.25f, clampSpeed(0.1f))
        assertEquals(4f, clampSpeed(9f))
        assertEquals(1.5f, clampSpeed(1.52f))
        assertEquals(3f, clampSpeed(3f))
        assertTrue(AUDIO_SPEEDS.all { it in MIN_AUDIO_SPEED..MAX_AUDIO_SPEED })
        assertTrue(VIDEO_SPEEDS.first() == MIN_SPEED && VIDEO_SPEEDS.last() == MAX_SPEED)
    }

    @Test
    fun `subtitle files are recognised by extension`() {
        assertEquals(MimeTypes.APPLICATION_SUBRIP, subtitleMime("Movie.en.SRT"))
        assertEquals(MimeTypes.TEXT_VTT, subtitleMime("clip.vtt"))
        assertEquals(MimeTypes.TEXT_SSA, subtitleMime("anime.ass"))
        assertEquals(MimeTypes.TEXT_SSA, subtitleMime("old.ssa"))
        assertNull(subtitleMime("notes.txt"))
        assertNull(subtitleMime("noextension"))
    }

    @Test
    fun `screenshot names are safe and stamped`() {
        val name = FrameCapture.fileName("My/Movie: part*1", Date(0))
        assertTrue(name.startsWith("My_Movie_ part_1_"), name)
        assertTrue(name.endsWith(".jpg"))
        assertTrue(FrameCapture.fileName("   ", Date(0)).startsWith("video_"))
    }

    @Test
    fun `subtitle tracks are named by their file type, never by the player internal format`() {
        assertEquals("SRT", subtitleTypeName(MimeTypes.APPLICATION_SUBRIP))
        assertEquals("ASS", subtitleTypeName(MimeTypes.TEXT_SSA))
        assertNull(subtitleTypeName(MimeTypes.APPLICATION_MEDIA3_CUES))
        assertNull(subtitleTypeName(null))
    }
}
