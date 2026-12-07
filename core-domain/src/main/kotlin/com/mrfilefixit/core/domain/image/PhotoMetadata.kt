package com.mrfilefixit.core.domain.image

/**
 * The kinds of photo details "Remove metadata" lets the user pick. Thumbnails, maker notes, XMP blocks and
 * vendor data (such as Samsung's trailer after the picture) are always removed; these groups are what can be
 * kept on purpose.
 */
enum class MetadataGroup {
    LOCATION,
    DEVICE,
    DATE_TIME,
    OTHER,
    ;

    /** EXIF tag names in this group, as ExifInterface spells them. */
    val tags: List<String>
        get() = when (this) {
            LOCATION -> MetadataTags.LOCATION
            DEVICE -> MetadataTags.DEVICE
            DATE_TIME -> MetadataTags.DATE_TIME
            OTHER -> MetadataTags.OTHER
        }

    companion object {
        val ALL: Set<MetadataGroup> = entries.toSet()

        /** EXIF tags to write back into a cleaned photo when [removed] groups go and the rest stay. */
        fun keptTags(removed: Set<MetadataGroup>): List<String> {
            val kept = entries.filterNot { it in removed }.flatMap { it.tags }.distinct()
            // GPS carries its own date and time stamps: they go when the date is removed, even if location stays.
            return if (DATE_TIME in removed) kept - GPS_TIME_TAGS else kept
        }

        private val GPS_TIME_TAGS = setOf("GPSDateStamp", "GPSTimeStamp")
    }
}

/** What a photo carries, read before cleaning it, so the user sees what is there. */
data class MetadataSummary(
    /** "Samsung SM-S918B", or null when the photo does not name a device. */
    val device: String? = null,
    /** When it was taken, as the photo stores it ("2026:11:20 18:04:11"), or null. */
    val takenAt: String? = null,
    val hasLocation: Boolean = false,
    /** Camera settings, comments, author or copyright. */
    val hasOther: Boolean = false,
) {
    val isEmpty: Boolean get() = device == null && takenAt == null && !hasLocation && !hasOther

    /** Which groups this photo actually has. */
    val groups: Set<MetadataGroup>
        get() = buildSet {
            if (hasLocation) add(MetadataGroup.LOCATION)
            if (device != null) add(MetadataGroup.DEVICE)
            if (takenAt != null) add(MetadataGroup.DATE_TIME)
            if (hasOther) add(MetadataGroup.OTHER)
        }

    companion object {
        val NONE = MetadataSummary()

        /** "Samsung SM-S918B" from EXIF Make and Model, without repeating the maker when the model names it. */
        fun deviceName(make: String?, model: String?): String? {
            val m = make?.trim().orEmpty()
            val d = model?.trim().orEmpty()
            return when {
                m.isEmpty() && d.isEmpty() -> null
                m.isEmpty() -> d
                d.isEmpty() -> m
                d.startsWith(m, ignoreCase = true) -> d
                else -> "$m $d"
            }
        }
    }
}

/** EXIF tag names per group (ExifInterface's spelling, from the EXIF 2.32 and TIFF specifications). */
internal object MetadataTags {
    val LOCATION = listOf(
        "GPSVersionID", "GPSLatitudeRef", "GPSLatitude", "GPSLongitudeRef", "GPSLongitude", "GPSAltitudeRef",
        "GPSAltitude", "GPSTimeStamp", "GPSSatellites", "GPSStatus", "GPSMeasureMode", "GPSDOP", "GPSSpeedRef",
        "GPSSpeed", "GPSTrackRef", "GPSTrack", "GPSImgDirectionRef", "GPSImgDirection", "GPSMapDatum",
        "GPSDestLatitudeRef", "GPSDestLatitude", "GPSDestLongitudeRef", "GPSDestLongitude", "GPSDestBearingRef",
        "GPSDestBearing", "GPSDestDistanceRef", "GPSDestDistance", "GPSProcessingMethod", "GPSAreaInformation",
        "GPSDateStamp", "GPSDifferential", "GPSHPositioningError",
    )
    val DEVICE = listOf(
        "Make", "Model", "Software", "LensMake", "LensModel", "LensSerialNumber", "BodySerialNumber",
        "CameraOwnerName", "ImageUniqueID", "LensSpecification",
    )
    val DATE_TIME = listOf(
        "DateTime", "DateTimeOriginal", "DateTimeDigitized", "SubSecTime", "SubSecTimeOriginal",
        "SubSecTimeDigitized", "OffsetTime", "OffsetTimeOriginal", "OffsetTimeDigitized",
    )
    val OTHER = listOf(
        "Artist", "Copyright", "ImageDescription", "UserComment", "ExposureTime", "FNumber", "ExposureProgram",
        "PhotographicSensitivity", "ExposureBiasValue", "MaxApertureValue", "MeteringMode", "LightSource",
        "Flash", "FocalLength", "FocalLengthIn35mmFilm", "WhiteBalance", "ExposureMode", "DigitalZoomRatio",
        "SceneCaptureType", "Contrast", "Saturation", "Sharpness", "ShutterSpeedValue", "ApertureValue",
        "BrightnessValue", "SubjectDistance", "SubjectDistanceRange", "SensingMethod", "SceneType",
    )
}

/** Combines what two metadata sources report (EXIF and XMP, say): anything either one has counts. */
fun MetadataSummary.merge(other: MetadataSummary): MetadataSummary = MetadataSummary(
    device = device ?: other.device,
    takenAt = takenAt ?: other.takenAt,
    hasLocation = hasLocation || other.hasLocation,
    hasOther = hasOther || other.hasOther,
)

/**
 * Reads the facts "Remove metadata" reports from an XMP packet (Adobe's XML metadata, which editors and many phones
 * write next to EXIF and which can repeat the GPS position, camera and capture time). Plain string search: no XML
 * parser runs on untrusted input, and only the names below are looked at.
 */
object XmpFacts {
    private val LOCATION = listOf(
        "exif:GPSLatitude",
        "exif:GPSLongitude",
        "drone-dji:GpsLatitude",
        "Iptc4xmpExt:LocationShown",
    )
    private val MAKE = listOf("tiff:Make")
    private val MODEL = listOf("tiff:Model", "aux:Lens", "exifEX:LensModel")
    private val DATE = listOf(
        "exif:DateTimeOriginal",
        "xmp:CreateDate",
        "photoshop:DateCreated",
        "exif:DateTimeDigitized",
    )

    /** What [xmp] reveals. [MetadataSummary.hasOther] is true for any non-empty packet, since it always goes. */
    fun parse(xmp: String?): MetadataSummary {
        if (xmp.isNullOrBlank()) return MetadataSummary.NONE
        return MetadataSummary(
            device = MetadataSummary.deviceName(firstValue(xmp, MAKE), firstValue(xmp, MODEL)),
            takenAt = firstValue(xmp, DATE),
            hasLocation = LOCATION.any { has(xmp, it) },
            hasOther = true,
        )
    }

    private fun has(xmp: String, name: String): Boolean = "$name=\"" in xmp || "<$name>" in xmp || "<$name " in xmp

    /** The value of the first of [names] present, as an attribute (`name="v"`) or a simple element (`<name>v<`). */
    internal fun firstValue(xmp: String, names: List<String>): String? = names.firstNotNullOfOrNull { name ->
        attribute(xmp, name) ?: element(xmp, name)
    }?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALUE }

    private fun attribute(xmp: String, name: String): String? {
        val start = xmp.indexOf("$name=\"").takeIf { it >= 0 } ?: return null
        val from = start + name.length + 2
        val end = xmp.indexOf('"', from).takeIf { it > from } ?: return null
        return xmp.substring(from, end)
    }

    private fun element(xmp: String, name: String): String? {
        val start = xmp.indexOf("<$name>").takeIf { it >= 0 } ?: return null
        val from = start + name.length + 2
        val end = xmp.indexOf('<', from).takeIf { it > from } ?: return null
        return xmp.substring(from, end)
    }

    private const val MAX_VALUE = 120
}
