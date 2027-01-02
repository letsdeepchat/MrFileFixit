// The numbers are bit positions and field sizes straight from the file format's specification.
@file:Suppress("MagicNumber")

package com.mrfilefixit.feature.player.trim

import java.io.RandomAccessFile

/**
 * Cuts a FLAC file by copying its frames. Each frame carries its own number and two checksums, and the file's first
 * block holds the total length, so those are rewritten; the compressed sound itself is not touched.
 */
internal class FlacCutter(
    private val input: ByteSource,
    private val target: RandomAccessFile,
    private val check: () -> Unit,
) {
    private var infoAt = 0L
    private var info = ByteArray(0)

    fun cut(start: Long, startUs: Long, endUs: Long): Boolean {
        val audio = metadata(start) ?: return false
        val rate = (info.u8(10) shl 12) or (info.u8(11) shl 4) or (info.u8(12) shr 4)
        if (rate == 0) return false
        val fixedBlock = (info.u8(0) shl 8) or info.u8(1)
        var at = audio
        var sample = 0L
        var first: Header? = null
        var written = 0L
        while (at < input.size && sample * MICROS / rate < endUs) {
            check()
            val header = Header.parse(input.read(at, Header.MAX)) ?: return false
            // The last frame of a fixed-size stream may be shorter, so its place comes from the size of the others.
            sample = if (header.variable) header.number else header.number * fixedBlock
            val next = nextFrame(at, header)
            if ((sample + header.blockSize) * MICROS / rate > startUs && sample * MICROS / rate < endUs) {
                val origin = first ?: header.also { first = it }
                write(input.read(at, (next - at).toInt()), header, header.number - origin.number)
                written += header.blockSize
            }
            sample += header.blockSize
            at = next
        }
        if (written == 0L) return false
        finish(written)
        return true
    }

    /** Copies the tags and cover, leaves out the seek table and cue sheet, and returns where the frames start. */
    private fun metadata(start: Long): Long? {
        input.copyTo(target, 0, start + MARKER, check)
        var at = start + MARKER
        val blocks = ArrayList<Pair<Int, LongRange>>()
        while (true) {
            val head = input.read(at, BLOCK_HEADER)
            if (head.size < BLOCK_HEADER) return null
            val length = (head.u8(1) shl 16) or (head.u8(2) shl 8) or head.u8(3)
            val type = head.u8(0) and 0x7F
            val body = at + BLOCK_HEADER
            if (type == STREAM_INFO) info = input.read(body, length)
            if (type != SEEK_TABLE && type != CUE_SHEET) blocks += type to (body until body + length)
            at = body + length
            if (head.u8(0) and 0x80 != 0) break
        }
        if (info.size < STREAM_INFO_SIZE) return null
        blocks.forEachIndexed { i, (type, body) ->
            val length = body.last - body.first + 1
            val last = if (i == blocks.lastIndex) 0x80 else 0
            target.write(type or last)
            for (shift in listOf(16, 8, 0)) target.write((length shr shift).toInt())
            if (type == STREAM_INFO) infoAt = target.filePointer
            input.copyTo(target, body.first, body.last + 1, check)
        }
        return at
    }

    /** FLAC frames do not store their length: the next one starts at the next valid header with the next number. */
    private fun nextFrame(at: Long, header: Header): Long {
        val wanted = if (header.variable) header.number + header.blockSize else header.number + 1
        var size = SEARCH
        var from = header.size
        while (true) {
            val bytes = input.read(at, size)
            for (i in from until bytes.size - Header.MAX) {
                if (bytes[i] != SYNC || bytes.u8(i + 1) and 0xFE != 0xF8) continue
                val next = Header.parse(bytes.copyOfRange(i, i + Header.MAX))
                if (next != null && next.number == wanted && next.variable == header.variable) return at + i
            }
            if (at + bytes.size >= input.size) return lastFrame(at, bytes, maxOf(from, bytes.size - Header.MAX), wanted)
            from = maxOf(from, bytes.size - Header.MAX)
            size *= 2
        }
    }

    private fun lastFrame(at: Long, bytes: ByteArray, from: Int, wanted: Long): Long {
        for (i in from until bytes.size - 1) {
            if (bytes[i] == SYNC && Header.parse(bytes.copyOfRange(i, bytes.size))?.number == wanted) return at + i
        }
        return input.size
    }

    private fun write(frame: ByteArray, header: Header, number: Long) {
        val coded = encodeNumber(number)
        val rest = frame.copyOfRange(Header.NUMBER_AT + header.numberSize, header.size - 1)
        val head = frame.copyOf(Header.NUMBER_AT) + coded + rest
        val body = frame.copyOfRange(header.size, frame.size - 2)
        val whole = head + byteArrayOf(crc8(head, head.size).toByte()) + body
        val crc = crc16(whole)
        target.write(whole)
        target.write(crc shr 8)
        target.write(crc)
    }

    /** Total length known, frame sizes and checksum of the sound "unknown", which the format allows. */
    private fun finish(samples: Long) {
        val patched = info.copyOf()
        for (i in 4..9) patched[i] = 0
        patched[13] = ((info.u8(13) and 0xF0) or (samples shr 32 and 0xF).toInt()).toByte()
        for (i in 0..3) patched[14 + i] = (samples shr (24 - 8 * i)).toByte()
        for (i in 18 until STREAM_INFO_SIZE) patched[i] = 0
        target.seek(infoAt)
        target.write(patched)
        target.seek(target.length())
    }

    internal class Header(
        val variable: Boolean,
        /** Frame number, or the number of the first sample in a stream with varying block sizes. */
        val number: Long,
        val numberSize: Int,
        val blockSize: Int,
        /** Length of the header with its checksum byte. */
        val size: Int,
    ) {
        companion object {
            const val MAX = 16
            const val NUMBER_AT = 4

            @Suppress("ReturnCount")
            fun parse(h: ByteArray): Header? {
                if (h.size < 6 || h[0] != SYNC || h.u8(1) and 0xFE != 0xF8) return null
                val blockCode = h.u8(2) shr 4
                val rateCode = h.u8(2) and 0xF
                if (blockCode == 0 || rateCode == 0xF || h.u8(3) shr 4 > 10 || h.u8(3) and 1 != 0) return null
                val lead = h.u8(NUMBER_AT)
                val numberSize = when {
                    lead < 0x80 -> 1
                    lead < 0xC0 || lead == 0xFF -> return null
                    else -> Integer.numberOfLeadingZeros(lead.inv() and 0xFF) - 24
                }
                if (h.size < NUMBER_AT + numberSize + MAX_EXTRA) return null
                var number = if (numberSize == 1) lead.toLong() else (lead and (0x7F shr numberSize)).toLong()
                for (i in 1 until numberSize) {
                    val next = h.u8(NUMBER_AT + i)
                    if (next and 0xC0 != 0x80) return null
                    number = (number shl 6) or (next and 0x3F).toLong()
                }
                var at = NUMBER_AT + numberSize
                val blockSize = when (blockCode) {
                    1 -> 192
                    in 2..5 -> 576 shl (blockCode - 2)
                    6 -> h.u8(at++) + 1
                    7 -> ((h.u8(at++) shl 8) or h.u8(at++)) + 1
                    else -> 256 shl (blockCode - 8)
                }
                at += when (rateCode) {
                    12 -> 1
                    13, 14 -> 2
                    else -> 0
                }
                if (at >= h.size || crc8(h, at) != h.u8(at)) return null
                return Header(h.u8(1) and 1 == 1, number, numberSize, blockSize, at + 1)
            }

            /** Block size (2), sample rate (2) and checksum (1) bytes that may follow the number; less at the end. */
            private const val MAX_EXTRA = 1
        }
    }

    internal companion object {
        private const val MICROS = 1_000_000L
        private const val MARKER = 4
        private const val BLOCK_HEADER = 4
        private const val STREAM_INFO = 0
        private const val STREAM_INFO_SIZE = 34
        private const val SEEK_TABLE = 3
        private const val CUE_SHEET = 5
        private const val SEARCH = 1 shl 16
        private const val SYNC = 0xFF.toByte()

        private val CRC8 = IntArray(256) { table(it, 0x07, 0x80, 0xFF) }
        private val CRC16 = IntArray(256) { table(it shl 8, 0x8005, 0x8000, 0xFFFF) }

        private fun table(start: Int, polynomial: Int, top: Int, mask: Int): Int =
            (1..8).fold(start) { c, _ -> (if (c and top != 0) (c shl 1) xor polynomial else c shl 1) and mask }

        fun crc8(bytes: ByteArray, length: Int): Int {
            var crc = 0
            for (i in 0 until length) crc = CRC8[crc xor bytes.u8(i)]
            return crc
        }

        fun crc16(bytes: ByteArray): Int {
            var crc = 0
            for (i in bytes.indices) crc = (crc shl 8 and 0xFFFF) xor CRC16[(crc shr 8) xor bytes.u8(i)]
            return crc
        }

        /** FLAC writes numbers the way UTF-8 writes characters, extended to 36 bits. */
        fun encodeNumber(value: Long): ByteArray {
            if (value < 0x80) return byteArrayOf(value.toByte())
            var size = 2
            while (size < 7 && value shr (5 * size + 1) != 0L) size++
            return ByteArray(size) { i ->
                val bits = (value shr (6 * (size - 1 - i))).toInt()
                if (i == 0) ((0xFF00 shr size) or bits).toByte() else ((bits and 0x3F) or 0x80).toByte()
            }
        }
    }
}
