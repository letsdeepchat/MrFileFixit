package com.mrfilefixit.feature.player.trim

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.mrfilefixit.feature.player.smallFrame
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** What the trim timeline shows behind its handles: loudness bars of a song, or small frames of a video. */
internal object TrimPreview {
    const val BARS = 100
    const val FRAMES = 8
    private const val FRAME_PX = 160
    private const val TIMEOUT_US = 5_000L
    private const val BUFFERS_PER_BAR = 3
    private const val MAX_TURNS = 24
    private const val US_PER_MS = 1000L
    private const val BYTE_RANGE = 128f
    private const val SHORT_RANGE = 32_768f
    private const val INT24_BYTES = 3
    private const val INT32_RANGE = 2_147_483_648f

    /** Reports each frame as soon as it is read, left to right. Call it off the main thread. */
    fun frames(context: Context, uri: Uri, durationMs: Long, check: () -> Unit, onFrame: (Int, Bitmap) -> Unit) {
        val retriever = MediaMetadataRetriever()
        try {
            // Android reports a container it cannot read (FLV and some AVI files) as a plain RuntimeException.
            if (runCatching { retriever.setDataSource(context, uri) }.isFailure) return
            for (i in 0 until FRAMES) {
                check()
                val time = durationMs * US_PER_MS * (2 * i + 1) / (2 * FRAMES)
                retriever.smallFrame(time, FRAME_PX)?.let { onFrame(i, it) }
            }
        } catch (_: IllegalArgumentException) {
            // Android cannot read this container here: the strip stays plain.
        } catch (_: IllegalStateException) {
            // The same.
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * How loud the song is at [BARS] places, 0..1, each reported as soon as it is known. Only a few frames are decoded
     * at each place, so an hour-long file takes as long as a short one. Call it off the main thread.
     */
    fun waveform(context: Context, uri: Uri, durationMs: Long, check: () -> Unit, onBar: (Int, Float) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return
            val decoder = MediaCodec.createDecoderByType(mime).also { codec = it }
            decoder.configure(format, null, null, 0)
            decoder.start()
            for (bar in 0 until BARS) {
                check()
                extractor.seekTo(durationMs * US_PER_MS * bar / BARS, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                if (bar > 0) decoder.flush()
                onBar(bar, sqrt(loudness(extractor, decoder)))
            }
        } catch (_: IOException) {
            // No preview for this file; the bars stay flat.
        } catch (_: IllegalArgumentException) {
            // No decoder on this phone (AC3, for one).
        } catch (_: IllegalStateException) {
            // The decoder gave up on this file.
        } finally {
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun loudness(extractor: MediaExtractor, decoder: MediaCodec): Float {
        val info = MediaCodec.BufferInfo()
        var peak = 0f
        var heard = 0
        var turns = 0
        while (heard < BUFFERS_PER_BAR && turns++ < MAX_TURNS) {
            val input = decoder.dequeueInputBuffer(TIMEOUT_US)
            if (input >= 0) {
                val size = decoder.getInputBuffer(input)?.let { extractor.readSampleData(it, 0) } ?: -1
                if (size < 0) return peak
                decoder.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                extractor.advance()
            }
            val output = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (output < 0) continue
            val format = decoder.getOutputFormat(output)
            val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            decoder.getOutputBuffer(output)?.let {
                it.position(info.offset).limit(info.offset + info.size)
                peak = maxOf(peak, peakOf(it, encoding))
            }
            decoder.releaseOutputBuffer(output, false)
            if (info.size > 0) heard++
        }
        return peak
    }

    /** The loudest sample in [pcm], 0..1. */
    internal fun peakOf(pcm: ByteBuffer, encoding: Int): Float {
        val data = pcm.slice().order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0f
        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> while (data.remaining() >= Float.SIZE_BYTES) {
                peak = maxOf(peak, abs(data.float))
            }
            AudioFormat.ENCODING_PCM_8BIT -> while (data.hasRemaining()) {
                peak = maxOf(peak, abs(data.get().toUByte().toInt() - BYTE_RANGE) / BYTE_RANGE)
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> while (data.remaining() >= INT24_BYTES) {
                // The top byte carries the sign; the two below it are enough for a picture.
                data.get()
                peak = maxOf(peak, abs(data.short / SHORT_RANGE))
            }
            AudioFormat.ENCODING_PCM_32BIT -> while (data.remaining() >= Int.SIZE_BYTES) {
                peak = maxOf(peak, abs(data.int / INT32_RANGE))
            }
            else -> while (data.remaining() >= Short.SIZE_BYTES) {
                peak = maxOf(peak, abs(data.short / SHORT_RANGE))
            }
        }
        return peak.coerceAtMost(1f)
    }
}
