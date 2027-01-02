package com.mrfilefixit.feature.player

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeekableFlvExtractorTest {
    private val file = checkNotNull(javaClass.getResourceAsStream("/trim/t.flv")).readBytes()
    private var map: SeekMap? = null
    private val output = object : ExtractorOutput {
        override fun track(id: Int, type: Int) = DiscardingTrackOutput()
        override fun endTracks() = Unit
        override fun seekMap(seekMap: SeekMap) {
            check(map == null) { "One seek map only" }
            map = seekMap
        }
    }

    /** What Media3's own extractor does with such a file: reads the first tag, and says it cannot seek. */
    private class Media3Like : Extractor {
        private lateinit var output: ExtractorOutput
        private var started = false

        override fun sniff(input: ExtractorInput) = true
        override fun init(output: ExtractorOutput) {
            this.output = output
        }
        override fun seek(position: Long, timeUs: Long) = Unit
        override fun release() = Unit
        override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
            if (started) {
                return if (input.skip(1000) < 0) Extractor.RESULT_END_OF_INPUT else Extractor.RESULT_CONTINUE
            }
            started = true
            val first = ByteArray(24)
            input.readFully(first, 0, first.size)
            input.skipFully((first[15].toUByte().toInt() shl 8) + first[16].toUByte().toInt())
            output.seekMap(SeekMap.Unseekable(6_000_000))
            return Extractor.RESULT_CONTINUE
        }
    }

    private fun inputAt(start: Long, bytes: ByteArray): DefaultExtractorInput {
        var at = start.toInt()
        val reader = DataReader { buffer, offset, length ->
            val count = minOf(length, bytes.size - at)
            if (count > 0) bytes.copyInto(buffer, offset, at, at + count)
            at += count.coerceAtLeast(0)
            if (count > 0) count else C.RESULT_END_OF_INPUT
        }
        return DefaultExtractorInput(reader, start, bytes.size.toLong())
    }

    /** Reads to the end the way the player does, and returns the places it was sent to. */
    private fun readAll(extractor: Extractor, bytes: ByteArray): List<Long> {
        val seeks = ArrayList<Long>()
        val holder = PositionHolder()
        var input = inputAt(0, bytes)
        while (true) {
            when (extractor.read(input, holder)) {
                Extractor.RESULT_END_OF_INPUT -> return seeks
                Extractor.RESULT_SEEK -> {
                    seeks += holder.position
                    input = inputAt(holder.position, bytes)
                }
            }
        }
    }

    @Test
    fun `a file without a key frame list gets one`() {
        val extractor = SeekableFlvExtractor(Media3Like()).apply { init(output) }
        val seeks = readAll(extractor, file)
        val found = checkNotNull(map)
        assertTrue(found.isSeekable)
        assertEquals(1, seeks.size)
        // A key frame every two seconds, each place being the start of a video tag.
        listOf(0L, 2_000_000L, 4_000_000L).forEachIndexed { i, time ->
            val point = found.getSeekPoints(time + 1_000_000).first
            assertTrue(point.timeUs in time..time + 200_000, "$i: ${point.timeUs}")
            if (point.position > 0) assertEquals(9, file[point.position.toInt()].toInt())
        }
    }

    @Test
    fun `a file that was cut off still seeks`() {
        val extractor = SeekableFlvExtractor(Media3Like()).apply { init(output) }
        runCatching { readAll(extractor, file.copyOf(file.size * 2 / 3)) }
        assertTrue(checkNotNull(map).isSeekable)
    }
}
