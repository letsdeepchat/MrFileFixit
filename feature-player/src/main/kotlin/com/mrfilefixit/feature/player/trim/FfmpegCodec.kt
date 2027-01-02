package com.mrfilefixit.feature.player.trim

import android.content.Context
import android.media.MediaCodec
import android.media.metrics.LogSessionId
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.decoder.ffmpeg.FfmpegAudioDecoder
import androidx.media3.decoder.ffmpeg.FfmpegDecoderException
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.ExportException
import java.nio.ByteBuffer

/**
 * The bundled FFmpeg audio decoder as Media3's Transformer wants it, so a video with AC3, E-AC3, DTS or TrueHD sound
 * can be trimmed on phones that have no decoder of their own: that sound is saved as AAC.
 */
@OptIn(UnstableApi::class)
internal class FfmpegCodec(private val input: Format) : Codec {
    private val decoder = try {
        FfmpegAudioDecoder(input, BUFFERS, BUFFERS, INPUT_SIZE, false)
    } catch (e: FfmpegDecoderException) {
        throw failure(e)
    }
    private val data = ByteBuffer.allocateDirect(maxOf(input.maxInputSize, INPUT_SIZE))
    private val info = MediaCodec.BufferInfo()
    private var free: DecoderInputBuffer? = null
    private var output: SimpleDecoderOutputBuffer? = null
    private var format: Format? = null
    private var inputEnded = false
    private var ended = false

    override fun getConfigurationFormat(): Format = input

    override fun getName(): String = decoder.name

    override fun getInputSurface(): Surface = throw UnsupportedOperationException()

    override fun maybeDequeueInputBuffer(inputBuffer: DecoderInputBuffer): Boolean {
        if (inputEnded) return false
        if (free == null) free = guarded { decoder.dequeueInputBuffer() } ?: return false
        data.clear()
        inputBuffer.data = data
        return true
    }

    override fun queueInputBuffer(inputBuffer: DecoderInputBuffer) {
        val target = checkNotNull(free)
        free = null
        inputEnded = inputBuffer.isEndOfStream
        if (inputEnded) {
            target.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
        } else {
            val bytes = checkNotNull(inputBuffer.data)
            target.ensureSpaceForWrite(bytes.remaining())
            checkNotNull(target.data).put(bytes)
            target.timeUs = inputBuffer.timeUs
            target.format = input
            target.flip()
        }
        inputBuffer.data = null
        guarded { decoder.queueInputBuffer(target) }
    }

    override fun signalEndOfInputStream() = throw UnsupportedOperationException()

    override fun getInputFormat(): Format = input

    override fun getOutputFormat(): Format? {
        fetch()
        return format
    }

    override fun getOutputBuffer(): ByteBuffer? = if (fetch()) output?.data else null

    override fun getOutputBufferInfo(): MediaCodec.BufferInfo? = if (fetch()) info else null

    override fun releaseOutputBuffer(render: Boolean) {
        output?.release()
        output = null
    }

    override fun releaseOutputBuffer(renderPresentationTimeUs: Long) = throw UnsupportedOperationException()

    override fun isEnded(): Boolean {
        fetch()
        return ended && output == null
    }

    override fun release() = decoder.release()

    private fun fetch(): Boolean {
        if (output != null) return true
        if (ended) return false
        val next = guarded { decoder.dequeueOutputBuffer() } ?: return false
        if (next.isEndOfStream) {
            ended = true
            next.release()
            return false
        }
        output = next
        val size = next.data?.remaining() ?: 0
        info.set(0, size, next.timeUs, 0)
        if (format == null) {
            format = Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(decoder.encoding)
                .setChannelCount(decoder.channelCount)
                .setSampleRate(decoder.sampleRate)
                .build()
        }
        return true
    }

    private fun <T> guarded(work: () -> T): T = try {
        work()
    } catch (e: FfmpegDecoderException) {
        throw failure(e)
    }

    private fun failure(cause: Exception) = ExportException.createForCodec(
        cause,
        ExportException.ERROR_CODE_DECODING_FAILED,
        ExportException.CodecInfo(input.toString(), false, true, FFMPEG),
    )

    /** FFmpeg for the sound (the same on every phone), the phone's own decoders for the picture. */
    class Factory(context: Context) : Codec.DecoderFactory {
        private val platform = DefaultDecoderFactory.Builder(context).setEnableDecoderFallback(true).build()

        override fun createForAudioDecoding(format: Format, logSessionId: LogSessionId?): Codec =
            if (FfmpegLibrary.supportsFormat(format.sampleMimeType.orEmpty())) {
                FfmpegCodec(format)
            } else {
                platform.createForAudioDecoding(format, logSessionId)
            }

        override fun createForVideoDecoding(
            format: Format,
            outputSurface: Surface,
            requestSdrToneMapping: Boolean,
            logSessionId: LogSessionId?,
        ): Codec = platform.createForVideoDecoding(format, outputSurface, requestSdrToneMapping, logSessionId)
    }

    private companion object {
        const val BUFFERS = 8
        const val INPUT_SIZE = 1 shl 18
        const val FFMPEG = "ffmpeg"
    }
}
