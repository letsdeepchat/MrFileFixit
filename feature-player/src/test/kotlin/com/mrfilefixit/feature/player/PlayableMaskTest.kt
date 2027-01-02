package com.mrfilefixit.feature.player

import android.media.AudioFormat
import androidx.media3.common.Format
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayableMaskTest {
    @Test
    fun `a layout without the front pair is left to Media3`() {
        assertEquals(Format.NO_VALUE, playableMask(AudioFormat.CHANNEL_OUT_FRONT_CENTER))
        assertEquals(Format.NO_VALUE, playableMask(AudioFormat.CHANNEL_OUT_FRONT_RIGHT))
        assertEquals(Format.NO_VALUE, playableMask(Format.NO_VALUE))
    }

    @Test
    fun `usual layouts are kept`() {
        listOf(AudioFormat.CHANNEL_OUT_MONO, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.CHANNEL_OUT_5POINT1)
            .forEach { assertEquals(it, playableMask(it)) }
    }
}
