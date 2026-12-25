package com.mrfilefixit.core.processing.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.os.Build
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.mrfilefixit.core.domain.image.EmbeddedBlock
import com.mrfilefixit.core.domain.image.ImageFormat
import com.mrfilefixit.core.domain.image.JpegSegments
import com.mrfilefixit.core.domain.image.MetadataGroup
import com.mrfilefixit.core.domain.image.MetadataReport
import com.mrfilefixit.core.domain.image.MetadataScan
import com.mrfilefixit.core.domain.image.MetadataSummary
import com.mrfilefixit.core.domain.image.NormalizedRect
import com.mrfilefixit.core.domain.image.XmpFacts
import com.mrfilefixit.core.domain.image.merge
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.security.InputLimits
import com.mrfilefixit.core.processing.io.CorruptImageException
import com.mrfilefixit.core.processing.io.InputRejectedException
import com.mrfilefixit.core.processing.io.UnsupportedImageException
import com.mrfilefixit.core.processing.io.openLimited
import com.mrfilefixit.core.processing.io.readAllLimited
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Header facts in raw (stored) orientation. */
internal data class RawImageInfo(
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val exifRotation: Int,
    val flipped: Boolean,
    val hasExif: Boolean,
    val metadata: MetadataSummary = MetadataSummary.NONE,
) {
    val format: ImageFormat? get() = ImageFormat.fromMimeType(mimeType)
    val uprightWidth: Int get() = if (exifRotation % 180 == 0) width else height
    val uprightHeight: Int get() = if (exifRotation % 180 == 0) height else width
}

/**
 * Decodes only what is needed: headers first, then the cropped region at a power-of-two sample size.
 * Every read is bounded by [InputLimits.maxFileBytes].
 */
@Singleton
internal class ImageDecoding @Inject constructor(
    private val resolver: ContentResolver,
    private val limits: InputLimits,
) {
    /** Sources already decoded in full once, so previews and the real run do not check them again. */
    private val verified = LinkedHashSet<String>()

    /** Reads headers and enforces [InputLimits] before any pixel is decoded. */
    fun readRawInfo(uri: String): RawImageInfo {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openLimited(uri, limits.maxFileBytes).use { BitmapFactory.decodeStream(it, null, options) }
        val mime = options.outMimeType ?: resolver.getType(uri.toUri())
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            val format = ImageFormat.fromMimeType(mime)
            if (format == null || (format == ImageFormat.HEIC && Build.VERSION.SDK_INT < Build.VERSION_CODES.P)) {
                throw UnsupportedImageException(mime)
            }
            throw CorruptImageException()
        }
        val dimensionCheck = limits.checkDimensions(options.outWidth, options.outHeight)
        if (dimensionCheck is Result.Failure) throw InputRejectedException(dimensionCheck.error)
        verifyComplete(uri, options.outWidth, options.outHeight)
        val exif = readExif(uri)
        val format = ImageFormat.fromMimeType(mime)
        val metadata = (exif?.let(::summaryOf) ?: MetadataSummary.NONE)
            .merge(XmpFacts.parse(exif?.xmpPacket()))
            .let { if (format == ImageFormat.JPEG && hasIptc(uri)) it.copy(hasOther = true) else it }
        return RawImageInfo(
            width = options.outWidth,
            height = options.outHeight,
            mimeType = mime,
            exifRotation = exif?.rotationDegrees ?: 0,
            flipped = exif?.isFlipped ?: false,
            hasExif = (exif?.let { e -> METADATA_TAGS.any(e::hasAttribute) } ?: false) || !metadata.isEmpty,
            metadata = metadata,
        )
    }

    /**
     * Headers alone pass for a cut-off download or a half-copied photo, which then decodes to a mostly grey picture.
     * A small sampled decode of the whole file catches that, so the user hears "damaged or incomplete" instead of
     * getting a broken result. Android 8 has no decoder that reports this, so those phones skip the check.
     */
    private fun verifyComplete(uri: String, width: Int, height: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        synchronized(verified) { if (uri in verified) return }
        val sample = maxOf(1, maxOf(width, height) / VERIFY_SIDE)
        try {
            val source = ImageDecoder.createSource(resolver, uri.toUri())
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.setTargetSampleSize(sample)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
            }.recycle()
        } catch (e: ImageDecoder.DecodeException) {
            if (e.error == ImageDecoder.DecodeException.SOURCE_INCOMPLETE ||
                e.error == ImageDecoder.DecodeException.SOURCE_MALFORMED_DATA
            ) {
                throw CorruptImageException()
            }
        }
        synchronized(verified) {
            if (verified.size >= VERIFIED_CACHE) verified.remove(verified.first())
            verified += uri
        }
    }

    /**
     * EXIF through a file descriptor when the provider gives one: ExifInterface can then seek, which HEIC, WebP and
     * some PNG files need (from a plain stream their metadata reads as empty). Falls back to a bounded stream.
     */
    private fun readExif(uri: String): ExifInterface? {
        val fromDescriptor = try {
            resolver.openFileDescriptor(uri.toUri(), "r")?.use { pfd ->
                if (pfd.statSize > limits.maxFileBytes) {
                    null
                } else {
                    ExifInterface(pfd.fileDescriptor).takeIf { it.hasAny() }
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        return fromDescriptor ?: try {
            resolver.openLimited(uri, limits.maxFileBytes).use { ExifInterface(it) }
        } catch (_: IOException) {
            null
        }
    }

    private fun ExifInterface.hasAny(): Boolean =
        METADATA_TAGS.any(::hasAttribute) || ALL_SUMMARY_TAGS.any(::hasAttribute) || hasAttribute(ExifInterface.TAG_XMP)

    private fun ExifInterface.xmpPacket(): String? =
        getAttributeBytes(ExifInterface.TAG_XMP)?.takeIf { it.size <= MAX_XMP_BYTES }?.toString(Charsets.UTF_8)

    /** Reads at most [max] bytes (InputStream.readNBytes needs Android 13). */
    private fun java.io.InputStream.readUpTo(max: Int): ByteArray {
        val buffer = ByteArray(max)
        var filled = 0
        while (filled < max) {
            val n = read(buffer, filled, max - filled)
            if (n < 0) break
            filled += n
        }
        return buffer.copyOf(filled)
    }

    /** IPTC lives in a JPEG APP13 block before the first scan; only the first [IPTC_SCAN_BYTES] are read. */
    private fun hasIptc(uri: String): Boolean = try {
        resolver.openLimited(uri, limits.maxFileBytes).use { stream ->
            JpegSegments.hasIptc(stream.readUpTo(IPTC_SCAN_BYTES))
        }
    } catch (_: IOException) {
        false
    }

    /**
     * Decodes [rawRect] (normalised, raw orientation) at [sampleSize]. Uses [BitmapRegionDecoder] so only
     * the crop is decoded; falls back to a sampled full decode for formats the region decoder rejects.
     */
    fun decodeRegion(uri: String, info: RawImageInfo, rawRect: NormalizedRect, sampleSize: Int): Bitmap {
        val rect = Rect(
            (rawRect.left * info.width).roundToInt(),
            (rawRect.top * info.height).roundToInt(),
            (rawRect.right * info.width).roundToInt().coerceAtLeast((rawRect.left * info.width).roundToInt() + 1),
            (rawRect.bottom * info.height).roundToInt().coerceAtLeast((rawRect.top * info.height).roundToInt() + 1),
        )
        val sample = safeSampleSize(rect.width(), rect.height(), sampleSize)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        regionDecode(uri, rect, options)?.let { return it }
        return fullDecodeThenCrop(uri, info, rect, sampleSize)
    }

    private fun regionDecode(uri: String, rect: Rect, options: BitmapFactory.Options): Bitmap? = try {
        resolver.openLimited(uri, limits.maxFileBytes).use { stream ->
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(stream)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(stream, false)
            }
            try {
                decoder?.decodeRegion(rect, options)
            } finally {
                decoder?.recycle()
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun fullDecodeThenCrop(uri: String, info: RawImageInfo, rect: Rect, requestedSample: Int): Bitmap {
        val sample = safeSampleSize(info.width, info.height, requestedSample)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val full = resolver.openLimited(uri, limits.maxFileBytes).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw CorruptImageException()
        val scaled = Rect(
            rect.left / sample,
            rect.top / sample,
            (rect.right / sample).coerceIn(rect.left / sample + 1, full.width),
            (rect.bottom / sample).coerceIn(rect.top / sample + 1, full.height),
        )
        if (scaled.left == 0 && scaled.top == 0 && scaled.width() == full.width && scaled.height() == full.height) {
            return full
        }
        return full.use { Bitmap.createBitmap(it, scaled.left, scaled.top, scaled.width(), scaled.height()) }
    }

    /**
     * What [uri] carries right now. Its bytes are read again and a new ExifInterface is made for it, so a file just
     * written by "Remove metadata" is judged by what is really in it, never by the source or a cached summary.
     */
    fun inspectMetadata(uri: String): MetadataReport {
        val blocks = MetadataScan.scan(resolver.readAllLimited(uri, limits.maxFileBytes))
        val exif = readExif(uri)
        val summary = (exif?.let(::summaryOf) ?: MetadataSummary.NONE)
            .merge(XmpFacts.parse(exif?.xmpPacket()))
            .let { if (EmbeddedBlock.IPTC in blocks || EmbeddedBlock.TEXT in blocks) it.copy(hasOther = true) else it }
        val tags = exif?.let { e -> ALL_SUMMARY_TAGS.count(e::hasAttribute) } ?: 0
        return MetadataReport(summary, tags, blocks)
    }

    /** Raises the sample size until the decoded bitmap fits in a quarter of the heap. */
    private fun summaryOf(exif: ExifInterface): MetadataSummary = MetadataSummary(
        device = MetadataSummary.deviceName(
            exif.getAttribute(ExifInterface.TAG_MAKE),
            exif.getAttribute(ExifInterface.TAG_MODEL),
        ),
        takenAt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
        hasLocation = MetadataGroup.LOCATION.tags.any(exif::hasAttribute),
        hasOther = MetadataGroup.OTHER.tags.any(exif::hasAttribute),
    )

    private fun safeSampleSize(width: Int, height: Int, requested: Int): Int {
        val budget = Runtime.getRuntime().maxMemory() / HEAP_FRACTION
        var sample = requested.coerceAtLeast(1)
        while ((width.toLong() / sample) * (height.toLong() / sample) * BYTES_PER_PIXEL > budget) sample *= 2
        return sample
    }

    private companion object {
        const val HEAP_FRACTION = 4

        /** Longest side of the throwaway decode that proves the whole file is there. */
        const val VERIFY_SIDE = 256
        const val VERIFIED_CACHE = 32
        const val MAX_XMP_BYTES = 1 shl 20
        const val IPTC_SCAN_BYTES = 256 * 1024

        val ALL_SUMMARY_TAGS = MetadataGroup.entries.flatMap { it.tags }
        const val BYTES_PER_PIXEL = 4L

        /** Tags whose presence means the export would carry metadata worth stripping. */
        val METADATA_TAGS = listOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_IMAGE_UNIQUE_ID,
        )
    }
}
