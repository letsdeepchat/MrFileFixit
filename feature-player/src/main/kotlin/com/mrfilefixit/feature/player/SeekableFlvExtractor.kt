package com.mrfilefixit.feature.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.IndexSeekMap
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.flv.FlvExtractor

/**
 * Makes every .flv file seekable, which trimming needs as well. Media3's [FlvExtractor] can only seek when the file
 * carries a list of its key frames, and many do not. This one then walks the file once, hopping from tag to tag,
 * notes where the key frames are, and goes back to where it was.
 */
@OptIn(UnstableApi::class)
internal class SeekableFlvExtractor(private val inner: Extractor = FlvExtractor()) : Extractor {
    private val header = ByteArray(PEEK_SIZE)
    private var output: ExtractorOutput? = null

    /** The map Media3 offered while it cannot seek: it is replaced when the walk is done. */
    private var unseekable: SeekMap? = null
    private var walk: Walk? = null

    override fun sniff(input: ExtractorInput): Boolean = inner.sniff(input)

    override fun init(output: ExtractorOutput) {
        this.output = output
        inner.init(object : ExtractorOutput by output {
            override fun seekMap(seekMap: SeekMap) {
                if (seekMap.isSeekable) output.seekMap(seekMap) else unseekable = seekMap
            }
        })
    }

    override fun seek(position: Long, timeUs: Long) {
        walk = null
        inner.seek(position, timeUs)
    }

    override fun release() = inner.release()

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val offered = unseekable ?: return inner.read(input, seekPosition)
        if (input.length == C.LENGTH_UNSET.toLong()) {
            finish(offered)
            return Extractor.RESULT_CONTINUE
        }
        val current = walk ?: Walk(input.position).also {
            walk = it
            // Media3 stops right after a tag; only its closing size field is in between.
            val gap = if (input.position == 0L) FILE_HEADER else TAG_END
            if (input.length - input.position < gap) it.ended = true else input.skipFully(gap)
        }
        var hops = 0
        while (!current.ended && hops++ < HOPS_PER_READ) hop(input, current)
        if (!current.ended) return Extractor.RESULT_CONTINUE
        finish(current.map(offered.durationUs))
        seekPosition.position = current.from
        return Extractor.RESULT_SEEK
    }

    private fun finish(map: SeekMap) {
        unseekable = null
        walk = null
        output?.seekMap(map)
    }

    private fun hop(input: ExtractorInput, walk: Walk) {
        val at = input.position
        if (input.length - at < PEEK_SIZE) {
            walk.ended = true
            return
        }
        input.peekFully(header, 0, PEEK_SIZE)
        val size = number(SIZE_AT)
        // The time's highest byte comes after its other three.
        val timeMs = header[TIME_TOP_AT].toUByte().toLong().shl(Int.SIZE_BITS - Byte.SIZE_BITS) or
            number(TIME_AT).toLong()
        when (header[0].toInt()) {
            AUDIO -> walk.sound(at, timeMs)
            VIDEO -> walk.picture(at, timeMs, size > 1 && isKeyFrame(header[TAG_HEADER], header[TAG_HEADER + 1]))
        }
        // A cut-off last tag ends the walk.
        val length = TAG_HEADER + size + TAG_END
        if (input.length - at < length) walk.ended = true else input.skipFully(length)
    }

    /** The three-byte number at [at]. */
    private fun number(at: Int): Int =
        (at until at + NUMBER_BYTES).fold(0) { sum, i -> sum.shl(Byte.SIZE_BITS) or header[i].toUByte().toInt() }

    /** A key frame that is a picture: the decoder settings in front of the first one are marked as key as well. */
    private fun isKeyFrame(kind: Byte, packet: Byte): Boolean {
        val key = kind.toInt().shr(FRAME_TYPE_SHIFT) and FRAME_TYPE_MASK == KEY_FRAME
        val settings = kind.toInt() and CODEC_MASK == AVC && packet.toInt() == 0
        return key && !settings
    }

    /** What one walk through the file, started at [from], has found. */
    private class Walk(val from: Long) {
        var ended = false
        private val pictures = ArrayList<Pair<Long, Long>>()
        private val sounds = ArrayList<Pair<Long, Long>>()
        private var firstMs = C.TIME_UNSET
        private var lastMs = 0L

        fun picture(at: Long, timeMs: Long, key: Boolean) {
            note(timeMs)
            if (key) pictures += at to timeMs
        }

        /** Sound can start anywhere; one place a second is enough for a file without a picture. */
        fun sound(at: Long, timeMs: Long) {
            note(timeMs)
            if (sounds.isEmpty() || timeMs - sounds.last().second >= C.MILLIS_PER_SECOND) sounds += at to timeMs
        }

        private fun note(timeMs: Long) {
            if (firstMs == C.TIME_UNSET) firstMs = timeMs
            lastMs = maxOf(lastMs, timeMs)
        }

        fun map(knownUs: Long): SeekMap {
            val places = pictures.ifEmpty { sounds }
            // Without a stated length, Media3 counts time from the first tag.
            val offset = if (knownUs == C.TIME_UNSET && firstMs != C.TIME_UNSET) firstMs else 0
            val durationUs = if (knownUs == C.TIME_UNSET) (lastMs - offset) * MICROS else knownUs
            if (places.isEmpty() || durationUs <= 0) return SeekMap.Unseekable(knownUs)
            return IndexSeekMap(
                places.map { it.first }.toLongArray(),
                places.map { (it.second - offset).coerceAtLeast(0) * MICROS }.toLongArray(),
                durationUs,
            )
        }
    }

    private companion object {
        const val FILE_HEADER = 13
        const val TAG_HEADER = 11
        const val TAG_END = 4
        const val SIZE_AT = 1
        const val TIME_AT = 4
        const val TIME_TOP_AT = 7
        const val NUMBER_BYTES = 3
        const val PEEK_SIZE = TAG_HEADER + 2
        const val HOPS_PER_READ = 256
        const val AUDIO = 8
        const val VIDEO = 9
        const val FRAME_TYPE_SHIFT = 4
        const val FRAME_TYPE_MASK = 7
        const val KEY_FRAME = 1
        const val CODEC_MASK = 15
        const val AVC = 7
        const val MICROS = 1000L
    }
}
