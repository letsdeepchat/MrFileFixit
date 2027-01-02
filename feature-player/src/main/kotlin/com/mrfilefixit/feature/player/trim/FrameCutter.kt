// The numbers are bit positions and field sizes straight from the file format's specification.
@file:Suppress("MagicNumber")

package com.mrfilefixit.feature.player.trim

import androidx.annotation.OptIn
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import java.io.RandomAccessFile

/** One frame of a music stream: its length in bytes and the sound in it. 0 [samples]: extra data for the one before. */
internal class AudioFrame(val size: Int, val samples: Int, val sampleRate: Int)

/** Stream formats that are nothing but frames in a row, each with its own header. */
@OptIn(UnstableApi::class)
internal enum class FrameParser {
    MP3 {
        override fun parse(h: ByteArray): AudioFrame? {
            if (h.size < 4 || h.u8(0) != 0xFF || h.u8(1) and 0xE0 != 0xE0) return null
            val version = h.u8(1) shr 3 and 3
            val layer3 = h.u8(1) shr 1 and 3 == 1
            val rateIndex = h.u8(2) shr 2 and 3
            val bitrate = Mp3.bitrate(version, h.u8(2) shr 4)
            if (version == 1 || !layer3 || rateIndex == 3 || bitrate == 0) return null
            val rate = Mp3.RATES[rateIndex] shr Mp3.rateShift(version)
            val samples = if (version == Mp3.V1) 1152 else 576
            return AudioFrame(samples / 8 * bitrate / rate + (h.u8(2) shr 1 and 1), samples, rate)
        }
    },
    ADTS {
        override fun parse(h: ByteArray): AudioFrame? {
            if (h.size < 7 || h.u8(0) != 0xFF || h.u8(1) and 0xF6 != 0xF0) return null
            val rate = ADTS_RATES.getOrNull(h.u8(2) shr 2 and 0xF) ?: return null
            val size = (h.u8(3) and 3 shl 11) or (h.u8(4) shl 3) or (h.u8(5) shr 5)
            return if (size < 7) null else AudioFrame(size, 1024 * ((h.u8(6) and 3) + 1), rate)
        }
    },
    AC3 {
        override fun parse(h: ByteArray): AudioFrame? {
            if (h.size < 8 || h.u8(0) != 0x0B || h.u8(1) != 0x77) return null
            val header = ParsableBitArray(h.copyOf(HEADER))
            val info = runCatching { Ac3Util.parseAc3SyncframeInfo(header) }.getOrNull() ?: return null
            // A dependent E-AC3 frame holds more channels for the frame before it, not more time.
            val extra = info.streamType == Ac3Util.SyncFrameInfo.STREAM_TYPE_TYPE1
            val samples = if (extra) 0 else info.sampleCount
            return if (info.frameSize < 8) null else AudioFrame(info.frameSize, samples, info.sampleRate)
        }
    },
    ;

    /** The frame whose header is [h], or null when these bytes are not one. */
    abstract fun parse(h: ByteArray): AudioFrame?

    /** True when three frames follow each other from [at] (within a little padding): chance does not do that. */
    fun matches(input: ByteSource, at: Long): Boolean = (at until minOf(at + SNIFF_RANGE, input.size)).any { start ->
        var next = start
        (1..SNIFF_FRAMES).all {
            val frame = parse(input.read(next, HEADER))
            if (frame != null) next += frame.size
            frame != null
        }
    }

    companion object {
        const val HEADER = 128
        private const val SNIFF_RANGE = 4096L
        private const val SNIFF_FRAMES = 3
        private val ADTS_RATES =
            intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
    }
}

/** Finds the frames between two times and copies them, with the tags at the front and, for MP3, a fresh seek index. */
internal class FrameCutter(
    private val parser: FrameParser,
    private val input: ByteSource,
    private val target: RandomAccessFile,
    private val check: () -> Unit,
) {
    fun cut(audio: Long, startUs: Long, endUs: Long): Boolean {
        val starts = ArrayList<Long>()
        var end = 0L
        var samples = 0L
        var at = audio
        var skipped = 0L
        while (at < input.size && skipped < MAX_JUNK) {
            val frame = parser.parse(input.read(at, FrameParser.HEADER))
            if (frame == null) {
                // Junk between frames, or a tag at the end of the file.
                at++
                skipped++
                continue
            }
            skipped = 0
            val index = parser == FrameParser.MP3 && samples == 0L && Mp3.isIndex(input.read(at, FrameParser.HEADER))
            if (!index) {
                val from = samples * MICROS / frame.sampleRate
                if (from >= endUs && frame.samples > 0) break
                samples += frame.samples
                val to = samples * MICROS / frame.sampleRate
                if (frame.samples > 0 && to > startUs) starts += at
                if (starts.isNotEmpty()) end = minOf(at + frame.size, input.size)
                if (starts.size % CHECK_EVERY == 0) check()
            }
            at += frame.size
        }
        if (starts.isEmpty()) return false
        input.copyTo(target, 0, audio, check)
        if (parser == FrameParser.MP3) target.write(Mp3.index(input.read(starts[0], 4), starts, end))
        input.copyTo(target, starts[0], end, check)
        return true
    }

    private companion object {
        const val MICROS = 1_000_000L
        const val MAX_JUNK = 1L shl 16
        const val CHECK_EVERY = 512
    }
}

/** MPEG audio header tables and the "Xing" index frame, which gives players the length and seek points of a file. */
internal object Mp3 {
    const val V1 = 3
    val RATES = intArrayOf(44100, 48000, 32000)
    private val BITRATES_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val BITRATES_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private const val TOC = 100
    private const val INDEX_BYTES = 16 + TOC

    /** MPEG 2 halves the sample rates of MPEG 1, and MPEG 2.5 quarters them. */
    fun rateShift(version: Int): Int = when (version) {
        V1 -> 0
        2 -> 1
        else -> 2
    }

    fun bitrate(version: Int, index: Int): Int = (if (version == V1) BITRATES_V1 else BITRATES_V2)[index] * 1000

    /** Where the index sits in its frame: after the header and the (empty) side information. */
    private fun indexAt(h: ByteArray): Int {
        val mono = h.u8(3) shr 6 == 3
        val v1 = h.u8(1) shr 3 and 3 == V1
        return 4 + if (v1) (if (mono) 17 else 32) else (if (mono) 9 else 17)
    }

    fun isIndex(h: ByteArray): Boolean {
        val at = indexAt(h)
        if (h.size < at + 4) return false
        val tag = h.copyOfRange(at, at + 4)
        return tag.startsWith("Xing") || tag.startsWith("Info")
    }

    /** A silent frame like [first] that describes the audio frames at [starts], the last one ending at [end]. */
    fun index(first: ByteArray, starts: List<Long>, end: Long): ByteArray {
        val at = indexAt(first)
        val h = first.copyOf()
        // No checksum, no padding, and the lowest bit rate whose frame has room for the index.
        h[1] = (h.u8(1) or 1).toByte()
        val size = (1..14).firstNotNullOf { rate ->
            h[2] = ((rate shl 4) or (h.u8(2) and 0x0C)).toByte()
            FrameParser.MP3.parse(h)?.size?.takeIf { it >= at + INDEX_BYTES }
        }
        val frame = h.copyOf(size)
        val bytes = end - starts[0]
        "Xing".forEachIndexed { i, c -> frame[at + i] = c.code.toByte() }
        frame[at + 7] = 7
        putInt(frame, at + 8, starts.size.toLong())
        putInt(frame, at + 12, bytes + size)
        for (i in 0 until TOC) {
            val offset = starts[(starts.size.toLong() * i / TOC).toInt()] - starts[0] + size
            frame[at + 16 + i] = (offset * 256 / (bytes + size)).coerceIn(0, 255).toByte()
        }
        return frame
    }

    private fun putInt(into: ByteArray, at: Int, value: Long) {
        for (i in 0..3) into[at + i] = (value shr (24 - 8 * i)).toByte()
    }
}
