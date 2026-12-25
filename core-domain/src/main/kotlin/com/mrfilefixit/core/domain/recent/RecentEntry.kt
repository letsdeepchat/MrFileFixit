package com.mrfilefixit.core.domain.recent

import kotlinx.serialization.Serializable

/** The tool a recent file came from: picks its badge and the screen it reopens in. */
enum class RecentFeature { SCAN, IMAGE, PDF, RESUME, EXAM, OCR }

/** What the user did with the file. */
enum class RecentAction { SAVED, SHARED }

/**
 * One entry of Recent Changes: a file the user saved or shared. Only metadata is stored here; the file itself is a
 * private copy inside the app ([cachedName]), so it can be reopened, saved again and shared after the tool's
 * temporary files are gone. Nothing of this ever leaves the phone (backup is disabled app-wide).
 *
 * [savedUri] and [folderLabel] say where the user's own copy went: a MediaStore URI in "Download/Mr File Fixit" for
 * Save, a "Save as" document URI on older Android, or nothing for Share. [sourceKey] identifies the job output, so
 * saving and then sharing the same result updates one entry instead of adding two.
 * [toString] is redacted so a file name can never reach a log line.
 */
@Serializable
data class RecentEntry(
    val id: String,
    val title: String,
    val feature: RecentFeature,
    val fileFormat: String,
    val mimeType: String,
    val action: RecentAction,
    val timestampMillis: Long,
    val sizeBytes: Long,
    val folderLabel: String? = null,
    val savedUri: String? = null,
    val cachedName: String? = null,
    val sourceKey: String = "",
) {
    override fun toString(): String = "RecentEntry(feature=$feature, format=$fileFormat, action=$action)"
}

/** Limits for Recent Changes, in one place so they are easy to tune. */
object RecentPolicy {
    /** Entries shown on Home before "More". */
    const val INITIAL_RECENT_VISIBLE_COUNT = 2

    /** Oldest entries (and their private copies) are removed beyond this. */
    const val MAX_ENTRIES = 30

    /** Private copies are dropped, oldest first, once together they would take more than this. */
    const val MAX_CACHED_BYTES = 200L * 1024 * 1024
}

/** Short format label for the badge: "PDF", "JPG", "PNG", "DOCX"... from the name's extension, else the MIME type. */
fun fileFormatOf(displayName: String, mimeType: String): String {
    val extension = displayName.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= MAX_EXT }
    val fromMime = mimeType.substringAfterLast('/').substringAfterLast('.').substringAfterLast('+')
    val label = (extension ?: fromMime).uppercase()
    return if (label == "JPEG") "JPG" else label.take(MAX_EXT)
}

private const val MAX_EXT = 5
