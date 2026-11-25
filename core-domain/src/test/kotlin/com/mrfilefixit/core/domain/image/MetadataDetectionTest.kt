package com.mrfilefixit.core.domain.image

import java.io.ByteArrayOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MetadataDetectionTest {
    private val xmp = """
        <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><rdf:Description
          tiff:Make="Google" tiff:Model="Pixel 8" xmp:CreateDate="2026-11-20T18:04:11"
          exif:GPSLatitude="18,31.5N" exif:GPSLongitude="73,51.2E"/></rdf:RDF></x:xmpmeta>
    """.trimIndent()

    @Test
    fun `xmp reveals device, date and location`() {
        val facts = XmpFacts.parse(xmp)
        assertEquals("Google Pixel 8", facts.device)
        assertEquals("2026-11-20T18:04:11", facts.takenAt)
        assertTrue(facts.hasLocation)
        assertTrue(facts.hasOther)
    }

    @Test
    fun `xmp elements are read as well as attributes`() {
        val facts = XmpFacts.parse("<rdf:Description><tiff:Model>SM-S918B</tiff:Model></rdf:Description>")
        assertEquals("SM-S918B", facts.device)
        assertFalse(facts.hasLocation)
    }

    @Test
    fun `no xmp means nothing found`() {
        assertTrue(XmpFacts.parse(null).isEmpty)
        assertTrue(XmpFacts.parse("  ").isEmpty)
    }

    @Test
    fun `exif and xmp merge without losing either`() {
        val exif = MetadataSummary(device = "samsung SM-S918B", hasOther = false)
        val merged = exif.merge(XmpFacts.parse(xmp))
        assertEquals("samsung SM-S918B", merged.device)
        assertEquals("2026-11-20T18:04:11", merged.takenAt)
        assertTrue(merged.hasLocation)
    }

    @Test
    fun `iptc block is found in the header and gone after stripping`() {
        val jpeg = jpegWith(app13 = "Photoshop 3.0\u00008BIM".toByteArray(Charsets.ISO_8859_1))
        assertTrue(JpegSegments.hasIptc(jpeg))
        val stripped = JpegSegments.stripMetadata(jpeg)
        assertFalse(JpegSegments.hasIptc(requireNotNull(stripped)))
    }

    @Test
    fun `exif and xmp app1 blocks are removed by stripping`() {
        val exif = "Exif\u0000\u0000MM\u0000*Pixel 8".toByteArray(Charsets.ISO_8859_1)
        val xmpBlock = ("http://ns.adobe.com/xap/1.0/\u0000" + xmp).toByteArray(Charsets.ISO_8859_1)
        val jpeg = jpegWith(app1 = listOf(exif, xmpBlock))
        val stripped = requireNotNull(JpegSegments.stripMetadata(jpeg)).toString(Charsets.ISO_8859_1)
        assertFalse("Pixel 8" in stripped)
        assertFalse("GPSLatitude" in stripped)
        assertFalse("Exif" in stripped)
    }

    @Test
    fun `a jpeg without iptc reports none`() {
        assertFalse(JpegSegments.hasIptc(jpegWith()))
        assertNull(JpegSegments.stripMetadata(byteArrayOf(1, 2, 3)))
    }

    /** SOI, optional APP1/APP13 segments, a tiny scan and EOI: enough structure for the segment walker. */
    private fun jpegWith(app1: List<ByteArray> = emptyList(), app13: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        app1.forEach { segment(out, 0xE1, it) }
        app13?.let { segment(out, 0xED, it) }
        segment(out, 0xDB, ByteArray(65)) // quantisation table
        segment(out, 0xDA, ByteArray(8)) // scan header
        out.write(byteArrayOf(0x12, 0x34, 0x56))
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    private fun segment(out: ByteArrayOutputStream, marker: Int, payload: ByteArray) {
        val length = payload.size + 2
        out.write(0xFF)
        out.write(marker)
        out.write(length shr 8)
        out.write(length and 0xFF)
        out.write(payload)
    }
}
