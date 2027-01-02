package com.mrfilefixit.feature.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.ConstantBitrateSeekMap
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.flv.FlvExtractor
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.Ac3Reader
import androidx.media3.extractor.ts.TsPayloadReader

/**
 * Plays plain .ac3 and .eac3 files with a length and a working seek bar. Media3's own [Ac3Extractor] reads them but
 * reports neither, so such a file could only play from start to end. Both formats use a constant bit rate in practice,
 * so the first [PROBE_FRAMES] frames give it, and a time maps to a byte position; the reader then finds the next frame.
 */
@OptIn(UnstableApi::class)
internal class SeekableAc3Extractor : Extractor {
    private val sniffer = Ac3Extractor()
    private val reader = Ac3Reader(MimeTypes.AUDIO_AC3)
    private val buffer = ParsableByteArray(BUFFER_SIZE)
    private lateinit var output: ExtractorOutput
    private var seekMap: ConstantBitrateSeekMap? = null
    private var probed = false
    private var startTimeUs = 0L
    private var startedPacket = false

    override fun sniff(input: ExtractorInput): Boolean = sniffer.sniff(input)

    override fun init(output: ExtractorOutput) {
        this.output = output
        reader.createTracks(output, TsPayloadReader.TrackIdGenerator(0, 1))
        output.endTracks()
    }

    override fun seek(position: Long, timeUs: Long) {
        startedPacket = false
        reader.seek()
        startTimeUs = if (position == 0L) 0L else seekMap?.getTimeUsAtPosition(position) ?: timeUs
    }

    override fun release() = Unit

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!probed) {
            probed = true
            val map = probe(input)
            seekMap = map
            output.seekMap(map ?: SeekMap.Unseekable(C.TIME_UNSET))
            input.resetPeekPosition()
        }
        val read = input.read(buffer.data, 0, BUFFER_SIZE)
        if (read == C.RESULT_END_OF_INPUT) return Extractor.RESULT_END_OF_INPUT
        buffer.position = 0
        buffer.setLimit(read)
        if (!startedPacket) {
            reader.packetStarted(startTimeUs, TsPayloadReader.FLAG_DATA_ALIGNMENT_INDICATOR)
            startedPacket = true
        }
        reader.consume(buffer)
        return Extractor.RESULT_CONTINUE
    }

    /** Measures the bit rate from the first frames; null when the file is a stream of unknown length or damaged. */
    private fun probe(input: ExtractorInput): ConstantBitrateSeekMap? {
        if (input.position != 0L || input.length == C.LENGTH_UNSET.toLong()) return null
        val first = skipId3(input)
        var bytes = 0L
        var samples = 0L
        var sampleRate = 0
        val header = ByteArray(HEADER_SIZE)
        var frames = 0
        while (frames++ < PROBE_FRAMES && input.peekFully(header, 0, HEADER_SIZE, true)) {
            val info = frameIn(header) ?: break
            bytes += info.frameSize
            // A dependent frame holds extra channels (7.1) for the frame before it, not more time.
            if (info.streamType != Ac3Util.SyncFrameInfo.STREAM_TYPE_TYPE1) samples += info.sampleCount
            sampleRate = info.sampleRate
            input.advancePeekPosition(info.frameSize - HEADER_SIZE, true)
        }
        if (samples == 0L || sampleRate == 0) return null
        val bitrate = (bytes * C.BITS_PER_BYTE * sampleRate / samples).toInt()
        return ConstantBitrateSeekMap(input.length, first, bitrate, C.LENGTH_UNSET)
    }

    private fun frameIn(header: ByteArray): Ac3Util.SyncFrameInfo? =
        header.takeIf { it[0] == SYNC_0 && it[1] == SYNC_1 }
            ?.let { Ac3Util.parseAc3SyncframeInfo(ParsableBitArray(it)) }
            ?.takeIf { it.frameSize > HEADER_SIZE }

    /** The position of the first byte after any ID3 tags, with the input's peek position on it. */
    private fun skipId3(input: ExtractorInput): Long {
        val tag = ParsableByteArray(ID3_HEADER)
        var position = 0L
        while (input.peekFully(tag.data, 0, ID3_HEADER, true)) {
            tag.position = 0
            if (tag.readUnsignedInt24() != ID3_TAG) break
            tag.skipBytes(ID3_FLAGS)
            val length = tag.readSynchSafeInt()
            if (!input.advancePeekPosition(length, true)) break
            position += ID3_HEADER + length
        }
        input.resetPeekPosition()
        input.advancePeekPosition(position.toInt(), true)
        return position
    }

    private companion object {
        const val PROBE_FRAMES = 64
        const val HEADER_SIZE = 128
        const val BUFFER_SIZE = 2786
        const val ID3_HEADER = 10
        const val ID3_FLAGS = 3
        const val ID3_TAG = 0x494433
        const val SYNC_0 = 0x0B.toByte()
        const val SYNC_1 = 0x77.toByte()
    }
}

/** [inner] with Media3's AC3 and FLV extractors swapped for the seekable ones; every setting is passed through. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal class SeekingExtractors(private var inner: ExtractorsFactory) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> = swap(inner.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        swap(inner.createExtractors(uri, responseHeaders))

    private fun swap(all: Array<Extractor>) =
        Array(all.size) {
            when (all[it]) {
                is Ac3Extractor -> SeekableAc3Extractor()
                is FlvExtractor -> SeekableFlvExtractor()
                else -> all[it]
            }
        }

    @Deprecated("Passed through for Media3, which still calls it.")
    @Suppress("DEPRECATION")
    override fun experimentalSetTextTrackTranscodingEnabled(enabled: Boolean) = apply {
        inner = inner.experimentalSetTextTrackTranscodingEnabled(enabled)
    }

    override fun setSubtitleParserFactory(factory: SubtitleParser.Factory) = apply {
        inner = inner.setSubtitleParserFactory(factory)
    }

    override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecs: Int) = apply {
        inner = inner.experimentalSetCodecsToParseWithinGopSampleDependencies(codecs)
    }

    override fun setParseHagcMetadata(parseHagcMetadata: Boolean) = apply {
        inner = inner.setParseHagcMetadata(parseHagcMetadata)
    }
}
