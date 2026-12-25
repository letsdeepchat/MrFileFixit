package com.mrfilefixit.core.domain.image

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MetadataScanTest {
    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (length shr 8).toByte(), length.toByte()) + payload
    }

    private val soi = byteArrayOf(0xFF.toByte(), 0xD8.toByte())
    private val app0 = segment(0xE0, "JFIF\u0000".toByteArray())
    private val exif = segment(0xE1, "Exif\u0000\u0000Make=OPPO Model=A78 MakerNote".toByteArray())
    private val xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta tiff:Model='A78'/>".toByteArray())
    private val flashPix = segment(0xE2, "FPXR\u0000data".toByteArray())
    private val icc = segment(0xE2, "ICC_PROFILE\u0000rgb".toByteArray())
    private val iptc = segment(0xED, "Photoshop 3.0\u0000city=Bengaluru".toByteArray())
    private val adobe = segment(0xEE, "Adobe\u0000\u0064\u0000\u0000\u0000\u0000\u0001".toByteArray())
    private val comment = segment(0xFE, "deep | Bengaluru".toByteArray())
    private val dqt = segment(0xDB, ByteArray(65) { 1 })
    private val scan = byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02, 0x12, 0x34, 0xFF.toByte(), 0xD9.toByte())

    @Test
    fun `finds every JPEG metadata block and none after stripping`() {
        val jpeg = soi + app0 + exif + xmp + flashPix + icc + iptc + adobe + comment + dqt + scan
        assertEquals(
            setOf(
                EmbeddedBlock.EXIF,
                EmbeddedBlock.XMP,
                EmbeddedBlock.VENDOR,
                EmbeddedBlock.IPTC,
                EmbeddedBlock.COMMENT,
            ),
            MetadataScan.scan(jpeg),
        )
        val clean = requireNotNull(JpegSegments.stripMetadata(jpeg))
        assertTrue(MetadataScan.scan(clean).isEmpty())
        // Colour information stays: JFIF, ICC profile and Adobe's colour transform.
        assertArrayEquals(soi + app0 + icc + adobe + dqt + scan, clean)
    }

    @Test
    fun `a trailer after the end of the picture is reported`() {
        val jpeg = soi + app0 + dqt + scan + "SEFH phone model".toByteArray()
        assertEquals(setOf(EmbeddedBlock.VENDOR), MetadataScan.scan(jpeg))
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val n = data.size
        out.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()))
        val body = type.toByteArray(Charsets.US_ASCII) + data
        out.write(body)
        val crc = CRC32().apply { update(body) }.value
        out.write(byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte()))
        return out.toByteArray()
    }

    @Test
    fun `finds PNG text, XMP, EXIF and time chunks`() {
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val png = signature + chunk("IHDR", ByteArray(13)) + chunk("eXIf", "MM".toByteArray()) +
            chunk("iTXt", "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000<x/>".toByteArray()) +
            chunk("tEXt", "Author\u0000me".toByteArray()) + chunk("tIME", ByteArray(7)) +
            chunk("IDAT", ByteArray(4)) + chunk("IEND", ByteArray(0))
        assertEquals(
            setOf(EmbeddedBlock.EXIF, EmbeddedBlock.XMP, EmbeddedBlock.TEXT, EmbeddedBlock.TIME),
            MetadataScan.scan(png),
        )
        assertTrue(MetadataScan.scan(requireNotNull(PngChunks.stripMetadata(png))).isEmpty())
    }

    private fun riff(type: String, data: ByteArray): ByteArray {
        val n = data.size
        val pad = if (n % 2 == 1) byteArrayOf(0) else ByteArray(0)
        return type.toByteArray(Charsets.US_ASCII) +
            byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte()) + data + pad
    }

    private fun webp(vararg chunks: ByteArray): ByteArray {
        val body = "WEBP".toByteArray(Charsets.US_ASCII) + chunks.fold(ByteArray(0)) { a, b -> a + b }
        val n = body.size
        return "RIFF".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte()) + body
    }

    @Test
    fun `WebP loses its EXIF and XMP chunks and flags, image data stays byte for byte`() {
        val vp8x = riff("VP8X", byteArrayOf(0x1C, 0, 0, 0, 9, 0, 0, 9, 0, 0))
        val alpha = riff("ALPH", byteArrayOf(1, 2, 3))
        val image = riff("VP8L", byteArrayOf(0x2F, 1, 2, 3, 4))
        val exifChunk = riff("EXIF", "MM\u0000*GPS".toByteArray())
        val xmpChunk = riff("XMP ", "<x:xmpmeta/>".toByteArray())
        val file = webp(vp8x, alpha, image, exifChunk, xmpChunk)
        assertEquals(setOf(EmbeddedBlock.EXIF, EmbeddedBlock.XMP), MetadataScan.scan(file))

        val clean = requireNotNull(WebpChunks.stripMetadata(file))
        assertTrue(MetadataScan.scan(clean).isEmpty())
        assertEquals(listOf("VP8X", "ALPH", "VP8L"), WebpChunks.chunkTypes(clean))
        // EXIF (0x08) and XMP (0x04) flags cleared, alpha flag (0x10) kept.
        assertEquals(0x10, clean[20].toInt() and 0xFF)
        assertArrayEquals(webp(riff("VP8X", byteArrayOf(0x10, 0, 0, 0, 9, 0, 0, 9, 0, 0)), alpha, image), clean)
    }

    @Test
    fun `malformed WebP is rejected rather than half cleaned`() {
        val file = webp(riff("VP8L", byteArrayOf(1, 2, 3, 4)))
        assertNull(WebpChunks.stripMetadata(file.copyOf(file.size - 3)))
    }
}
