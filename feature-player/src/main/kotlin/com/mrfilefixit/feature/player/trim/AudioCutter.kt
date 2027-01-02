// The numbers are bit positions and field sizes straight from the file format's specification.
@file:Suppress("MagicNumber")

package com.mrfilefixit.feature.player.trim

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Cuts music files without decoding them, so the trimmed file sounds exactly like the original: the audio frames of
 * the chosen part are copied and only the file's own bookkeeping is rewritten. Frames are 10 to 100 ms long, and a
 * frame that is partly inside the selection is kept whole, so nothing chosen is lost.
 *
 * Handles WAV, FLAC, MP3, raw AAC (ADTS), AC3 and E-AC3. Anything else returns null and is left to [TrimExporter].
 */
internal object AudioCutter {
    /** Writes the part of [source] from [startUs] to [endUs] to [target]. False when this format is not handled. */
    fun cut(source: FileChannel, target: RandomAccessFile, startUs: Long, endUs: Long, check: () -> Unit): Boolean {
        val input = ByteSource(source)
        val audio = input.afterId3()
        val head = input.read(audio, SNIFF)
        return when {
            head.startsWith("RIFF") || head.startsWith("RF64") -> WavCutter.cut(input, target, startUs, endUs, check)
            head.startsWith("fLaC") -> FlacCutter(input, target, check).cut(audio, startUs, endUs)
            else -> {
                val parser = FrameParser.entries.firstOrNull { it.matches(input, audio) } ?: return false
                FrameCutter(parser, input, target, check).cut(audio, startUs, endUs)
            }
        }
    }

    private const val SNIFF = 12
}

internal fun ByteArray.startsWith(text: String): Boolean =
    size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }

internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

/** Random reads from a file, buffered so that reading small headers one after the other stays fast. */
internal class ByteSource(private val channel: FileChannel) {
    val size: Long = channel.size()
    private val window = ByteArray(WINDOW)
    private var windowStart = 0L
    private var windowSize = 0

    /** Up to [count] bytes from [position]; shorter at the end of the file. */
    fun read(position: Long, count: Int): ByteArray {
        if (position >= size) return ByteArray(0)
        val wanted = minOf(count.toLong(), size - position).toInt()
        if (wanted > WINDOW) return fill(ByteArray(wanted), position).let { (bytes, read) -> bytes.copyOf(read) }
        if (position < windowStart || position + wanted > windowStart + windowSize) {
            windowStart = position
            windowSize = fill(window, position).second
        }
        val from = (position - windowStart).toInt()
        return window.copyOfRange(from, minOf(from + wanted, windowSize))
    }

    private fun fill(into: ByteArray, position: Long): Pair<ByteArray, Int> {
        val buffer = ByteBuffer.wrap(into)
        var at = position
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, at)
            if (read <= 0) break
            at += read
        }
        return into to buffer.position()
    }

    fun copyTo(target: RandomAccessFile, from: Long, to: Long, check: () -> Unit) {
        var at = from
        while (at < to) {
            check()
            val chunk = read(at, minOf(COPY.toLong(), to - at).toInt())
            if (chunk.isEmpty()) return
            target.write(chunk)
            at += chunk.size
        }
    }

    /** Where the audio starts: after any ID3v2 tags (title, cover) at the front. */
    fun afterId3(): Long {
        var at = 0L
        while (true) {
            val tag = read(at, ID3_HEADER)
            if (tag.size < ID3_HEADER || !tag.startsWith("ID3")) return at
            val length = (ID3_SIZE until ID3_HEADER).fold(0) { sum, i -> (sum shl 7) or (tag.u8(i) and 0x7F) }
            at += ID3_HEADER + length
        }
    }

    private companion object {
        const val WINDOW = 1 shl 18
        const val COPY = 1 shl 17
        const val ID3_HEADER = 10
        const val ID3_SIZE = 6
    }
}

/** PCM: one sample block is as exact as it gets. */
internal object WavCutter {
    fun cut(input: ByteSource, target: RandomAccessFile, startUs: Long, endUs: Long, check: () -> Unit): Boolean {
        var at = RIFF_HEADER.toLong()
        var format: ByteArray? = null
        while (at + CHUNK_HEADER <= input.size) {
            val header = input.read(at, CHUNK_HEADER)
            val length = header.le32(4)
            val body = at + CHUNK_HEADER
            if (header.startsWith("fmt ")) format = input.read(body, length.toInt().coerceIn(0, MAX_FORMAT))
            if (header.startsWith("data")) {
                // Recorders that stop early, and files over 4 GB, leave 0 or -1 here: the data then runs to the end.
                val end = if (length == 0L || length == UNKNOWN) input.size else minOf(body + length, input.size)
                return write(input, target, format ?: return false, body, end, startUs, endUs, check)
            }
            at = body + length + (length and 1)
        }
        return false
    }

    @Suppress("LongParameterList")
    private fun write(
        input: ByteSource,
        target: RandomAccessFile,
        format: ByteArray,
        data: Long,
        end: Long,
        startUs: Long,
        endUs: Long,
        check: () -> Unit,
    ): Boolean {
        if (format.size < MIN_FORMAT) return false
        val rate = format.le32(RATE_AT)
        val block = format.u8(BLOCK_AT) or (format.u8(BLOCK_AT + 1) shl 8)
        // Compressed WAV (ADPCM and the like) packs many samples in a block, so times do not map to blocks.
        val kind = format.u8(0) or (format.u8(1) shl 8)
        if (rate <= 0 || block == 0 || kind !in PCM_KINDS) return false
        val from = (data + startUs * rate / MICROS * block).coerceAtMost(end)
        val to = (data + endUs * rate / MICROS * block).coerceIn(from, end - (end - data) % block)
        val length = to - from
        if (length <= 0 || length > MAX_DATA) return false
        target.write("RIFF".toByteArray())
        target.write(le32(length + RIFF_HEADER - CHUNK_HEADER + CHUNK_HEADER * 2 + format.size + (format.size and 1)))
        target.write("WAVEfmt ".toByteArray())
        target.write(le32(format.size.toLong()))
        target.write(format)
        if (format.size % 2 == 1) target.write(0)
        target.write("data".toByteArray())
        target.write(le32(length))
        input.copyTo(target, from, to, check)
        if (length % 2 == 1L) target.write(0)
        return true
    }

    private fun ByteArray.le32(at: Int): Long =
        u8(at).toLong() or (u8(at + 1).toLong() shl 8) or (u8(at + 2).toLong() shl 16) or (u8(at + 3).toLong() shl 24)

    private fun le32(value: Long) = ByteArray(4) { (value shr (8 * it)).toByte() }

    private const val RIFF_HEADER = 12
    private const val CHUNK_HEADER = 8
    private const val MIN_FORMAT = 16
    private const val MAX_FORMAT = 4096
    private const val RATE_AT = 4
    private const val BLOCK_AT = 12
    private const val UNKNOWN = 0xFFFFFFFFL
    private const val MAX_DATA = 0xFFFFFFFFL - 8192
    private const val MICROS = 1_000_000L

    /** Integer PCM, float PCM, A-law, mu-law and "extensible" (the same, described in more detail). */
    private val PCM_KINDS = setOf(1, 3, 6, 7, 0xFFFE)
}
