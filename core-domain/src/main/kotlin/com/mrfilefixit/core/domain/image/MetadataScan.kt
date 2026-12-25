@file:Suppress("MagicNumber") // Marker values and signatures from the JPEG, PNG and WebP specifications.

package com.mrfilefixit.core.domain.image

/** A kind of metadata block found in a file's bytes, independent of what a tag reader understands. */
enum class EmbeddedBlock {
    /** EXIF: JPEG APP1 "Exif", PNG eXIf, WebP EXIF. Holds GPS, device, dates, camera settings and MakerNotes. */
    EXIF,

    /** Adobe XMP: JPEG APP1 XMP, PNG iTXt "XML:com.adobe.xmp", WebP "XMP ". */
    XMP,

    /** IPTC (JPEG APP13 "Photoshop 3.0"): captions, creator, city, country. */
    IPTC,

    /** JPEG COM comment segments. */
    COMMENT,

    /** PNG tEXt / zTXt / iTXt text chunks other than XMP. */
    TEXT,

    /** PNG tIME (last modification time). */
    TIME,

    /** Vendor blocks: FlashPix and MPF (APP2), other APPn, private PNG chunks, and data after the JPEG's end. */
    VENDOR,
}

/** What the written file still carries, read fresh from its own bytes and tags. */
data class MetadataReport(
    /** Facts a tag reader finds (device, date, location, other). */
    val summary: MetadataSummary,
    /** How many of the private EXIF tags of all [MetadataGroup]s are present. */
    val tagCount: Int,
    /** Metadata blocks present in the bytes. */
    val blocks: Set<EmbeddedBlock>,
) {
    /** Number of details for "before -> after": tags plus blocks a tag reader does not count. */
    val detailCount: Int get() = tagCount + (blocks - EmbeddedBlock.EXIF).size

    val isClean: Boolean get() = tagCount == 0 && blocks.isEmpty() && summary.isEmpty

    /** Groups among [removed] that are still present. Empty means the removal worked. */
    fun remaining(removed: Set<MetadataGroup>): Set<MetadataGroup> {
        val left = summary.groups intersect removed
        // With everything removed, any block at all counts as left behind (XMP, IPTC, comments, vendor data).
        val anyLeft = blocks.isNotEmpty() || tagCount > 0
        return if (removed == MetadataGroup.ALL && anyLeft) left + MetadataGroup.OTHER else left
    }

    companion object {
        val EMPTY = MetadataReport(MetadataSummary.NONE, 0, emptySet())
    }
}

/** The verified result of "Remove metadata" for one file: what it had, and what its written copy has. */
data class MetadataCheck(val before: MetadataReport?, val after: MetadataReport, val removed: Set<MetadataGroup>) {
    val isVerifiedClean: Boolean get() = after.remaining(removed).isEmpty()
}

/**
 * Finds metadata blocks by walking a file's structure: JPEG segments up to the first scan (plus anything after
 * the end of the picture), PNG chunks, WebP RIFF chunks. No pixels are decoded. Used to check a cleaned file
 * after it is written, so "removed" is only reported for what is really gone.
 */
object MetadataScan {
    private val EXIF = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1)
    private val XMP = "http://ns.adobe.com/xap/1.0/".toByteArray(Charsets.ISO_8859_1)
    private val XMP_EXTENSION = "http://ns.adobe.com/xmp/extension/".toByteArray(Charsets.ISO_8859_1)
    private val ICC = "ICC_PROFILE".toByteArray(Charsets.ISO_8859_1)
    private val ADOBE = "Adobe".toByteArray(Charsets.ISO_8859_1)
    private val XMP_KEYWORD = "XML:com.adobe.xmp".toByteArray(Charsets.ISO_8859_1)
    private val PNG_PICTURE = setOf(
        "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "cICP", "mDCV", "cLLI",
        "mDCv", "cLLi", "bKGD", "pHYs", "acTL", "fcTL", "fdAT",
    )

    fun scan(bytes: ByteArray): Set<EmbeddedBlock> = when {
        JpegSegments.isJpeg(bytes) -> jpeg(bytes)
        PngChunks.isPng(bytes) -> png(bytes)
        WebpChunks.isWebp(bytes) -> webp(bytes)
        else -> emptySet()
    }

    private fun jpeg(bytes: ByteArray): Set<EmbeddedBlock> {
        val found = mutableSetOf<EmbeddedBlock>()
        var pos = 2
        while (pos + 3 < bytes.size && u(bytes, pos) == 0xFF) {
            val marker = u(bytes, pos + 1)
            // 0xFF fill bytes before a marker are skipped one at a time.
            val length = if (marker == 0xFF) 0 else (u(bytes, pos + 2) shl 8) or u(bytes, pos + 3)
            if (marker == 0xDA || marker == 0xD9 || (marker != 0xFF && length < 2)) break
            if (marker == 0xFF) {
                pos++
                continue
            }
            val body = pos + 4
            when (marker) {
                0xE1 -> when {
                    startsWith(bytes, body, EXIF) -> found += EmbeddedBlock.EXIF
                    startsWith(bytes, body, XMP) || startsWith(bytes, body, XMP_EXTENSION) -> found += EmbeddedBlock.XMP
                    else -> found += EmbeddedBlock.VENDOR
                }
                0xE2 -> if (!startsWith(bytes, body, ICC)) found += EmbeddedBlock.VENDOR
                0xED -> found += EmbeddedBlock.IPTC
                0xEE -> if (!startsWith(bytes, body, ADOBE)) found += EmbeddedBlock.VENDOR
                0xFE -> found += EmbeddedBlock.COMMENT
                in 0xE3..0xEF -> found += EmbeddedBlock.VENDOR
            }
            pos += 2 + length
        }
        // Data after the end of the picture (Samsung SEF, Motion Photo video, other trailers): stripping would cut
        // it, so a strip that changes the size shows it is there.
        val stripped = JpegSegments.stripMetadata(bytes)
        if (found.isEmpty() && stripped != null && stripped.size < bytes.size) found += EmbeddedBlock.VENDOR
        return found
    }

    private fun png(bytes: ByteArray): Set<EmbeddedBlock> {
        val found = mutableSetOf<EmbeddedBlock>()
        var pos = 8
        while (pos + 8 <= bytes.size) {
            val length = (
                (u(bytes, pos) shl 24) or (u(bytes, pos + 1) shl 16) or (u(bytes, pos + 2) shl 8) or u(bytes, pos + 3)
                ).toLong()
            if (length < 0) break
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            when {
                type == "eXIf" -> found += EmbeddedBlock.EXIF
                type == "iTXt" && startsWith(bytes, pos + 8, XMP_KEYWORD) -> found += EmbeddedBlock.XMP
                type == "tEXt" || type == "zTXt" || type == "iTXt" -> found += EmbeddedBlock.TEXT
                type == "tIME" -> found += EmbeddedBlock.TIME
                type !in PNG_PICTURE -> found += EmbeddedBlock.VENDOR
            }
            if (type == "IEND") break
            pos += (12 + length).toInt()
        }
        return found
    }

    private fun webp(bytes: ByteArray): Set<EmbeddedBlock> = WebpChunks.chunkTypes(bytes).orEmpty().mapNotNull {
        when (it) {
            "EXIF" -> EmbeddedBlock.EXIF
            "XMP " -> EmbeddedBlock.XMP
            else -> null
        }
    }.toSet()

    private fun u(bytes: ByteArray, at: Int) = bytes[at].toInt() and 0xFF

    private fun startsWith(bytes: ByteArray, at: Int, prefix: ByteArray): Boolean {
        if (at + prefix.size > bytes.size) return false
        for (i in prefix.indices) if (bytes[at + i] != prefix[i]) return false
        return true
    }
}
