@file:Suppress("MagicNumber") // Byte offsets and flag bits from the WebP container specification.

package com.mrfilefixit.core.domain.image

import java.io.ByteArrayOutputStream

/**
 * Removes metadata from a WebP file without re-encoding it: the RIFF container is rewritten without its "EXIF"
 * and "XMP " chunks, the matching flags of the extended header (VP8X) are cleared and the RIFF size is fixed.
 * Image data (VP8, VP8L, ALPH, animation frames) and the colour profile (ICCP) are copied byte for byte.
 */
object WebpChunks {
    private const val HEADER = 12
    private const val CHUNK_HEADER = 8
    private const val EXIF_FLAG = 0x08
    private const val XMP_FLAG = 0x04
    private val METADATA = setOf("EXIF", "XMP ")

    fun isWebp(bytes: ByteArray): Boolean =
        bytes.size >= HEADER && ascii(bytes, 0) == "RIFF" && ascii(bytes, 8) == "WEBP"

    /** Returns the WebP without EXIF and XMP, or null when the container is malformed. */
    fun stripMetadata(bytes: ByteArray): ByteArray? {
        val chunks = chunks(bytes) ?: return null
        val body = ByteArrayOutputStream(bytes.size)
        for ((type, start, end) in chunks) {
            if (type in METADATA) continue
            if (type == "VP8X" && end - start >= CHUNK_HEADER + 1) {
                val chunk = bytes.copyOfRange(start, end)
                chunk[CHUNK_HEADER] = (chunk[CHUNK_HEADER].toInt() and (EXIF_FLAG or XMP_FLAG).inv()).toByte()
                body.write(chunk)
            } else {
                body.write(bytes, start, end - start)
            }
        }
        val payload = body.toByteArray()
        val out = ByteArrayOutputStream(payload.size + HEADER)
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeLe32(out, payload.size + 4)
        out.write("WEBP".toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }

    /** The chunk types in [bytes], in order; null when the container is malformed. */
    fun chunkTypes(bytes: ByteArray): List<String>? = chunks(bytes)?.map { it.first }

    /** (type, start, end) of every chunk, padding included; null when a chunk runs past the end of the file. */
    private fun chunks(bytes: ByteArray): List<Triple<String, Int, Int>>? {
        if (!isWebp(bytes)) return null
        val riffEnd = minOf(bytes.size.toLong(), readLe32(bytes, 4) + 8L).toInt()
        val list = mutableListOf<Triple<String, Int, Int>>()
        var pos = HEADER
        while (pos + CHUNK_HEADER <= riffEnd) {
            val size = readLe32(bytes, pos + 4)
            val end = pos + CHUNK_HEADER + size + (size and 1L)
            if (pos + CHUNK_HEADER + size > riffEnd) return null
            list += Triple(ascii(bytes, pos), pos, minOf(end, riffEnd.toLong()).toInt())
            pos = end.toInt()
        }
        return list.takeIf { it.isNotEmpty() }
    }

    private fun ascii(bytes: ByteArray, at: Int) = String(bytes, at, 4, Charsets.US_ASCII)

    private fun readLe32(bytes: ByteArray, at: Int): Long =
        (bytes[at].toLong() and 0xFF) or ((bytes[at + 1].toLong() and 0xFF) shl 8) or
            ((bytes[at + 2].toLong() and 0xFF) shl 16) or ((bytes[at + 3].toLong() and 0xFF) shl 24)

    private fun writeLe32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}
