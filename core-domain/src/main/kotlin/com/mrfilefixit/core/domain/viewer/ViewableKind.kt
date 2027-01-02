package com.mrfilefixit.core.domain.viewer

import com.mrfilefixit.core.domain.convert.ConversionKind

/**
 * What the offline viewer does with a file opened from another app ("Open with"): show it as a PDF (Office files are
 * first turned into a PDF on the phone by the existing converter), as text or as an image, list a ZIP, or play it.
 */
enum class ViewableKind(val conversion: ConversionKind? = null) {
    PDF,
    WORD(ConversionKind.WORD_TO_PDF),
    SLIDES(ConversionKind.PPT_TO_PDF),
    SHEET(ConversionKind.EXCEL_TO_PDF),
    TEXT,
    IMAGE,
    ZIP,
    VIDEO,
    AUDIO,
    ;

    val isMedia: Boolean get() = this == VIDEO || this == AUDIO

    companion object {
        private val WORD_MIMES = setOf(
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        )
        private val SLIDES_MIMES = setOf(
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )
        private val SHEET_MIMES = setOf(
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv",
            "text/comma-separated-values",
        )
        private val ZIP_MIMES = setOf("application/zip", "application/x-zip-compressed", "application/x-zip")
        private val BY_EXTENSION = mapOf(
            "pdf" to PDF,
            "doc" to WORD, "docx" to WORD,
            "ppt" to SLIDES, "pptx" to SLIDES,
            "xls" to SHEET, "xlsx" to SHEET, "csv" to SHEET,
            "txt" to TEXT, "log" to TEXT, "md" to TEXT,
            "jpg" to IMAGE, "jpeg" to IMAGE, "png" to IMAGE, "webp" to IMAGE, "gif" to IMAGE, "bmp" to IMAGE,
            "heic" to IMAGE, "heif" to IMAGE, "avif" to IMAGE,
            "zip" to ZIP,
            "mp4" to VIDEO, "mkv" to VIDEO, "webm" to VIDEO, "3gp" to VIDEO, "mov" to VIDEO, "ts" to VIDEO,
            "avi" to VIDEO, "m4v" to VIDEO, "flv" to VIDEO, "m2ts" to VIDEO, "mts" to VIDEO, "mpg" to VIDEO,
            "mpeg" to VIDEO,
            "mp3" to AUDIO, "m4a" to AUDIO, "aac" to AUDIO, "flac" to AUDIO, "wav" to AUDIO, "ogg" to AUDIO,
            "oga" to AUDIO, "opus" to AUDIO, "ac3" to AUDIO, "eac3" to AUDIO, "ec3" to AUDIO, "dts" to AUDIO, "mka" to AUDIO,
            "amr" to AUDIO,
        )

        /**
         * From the MIME type the other app sent, falling back to the file name's extension: many apps (WhatsApp,
         * some file managers) send "application/octet-stream" or nothing. Null when the viewer cannot show it.
         */
        fun detect(mimeType: String?, fileName: String?): ViewableKind? {
            val mime = mimeType?.lowercase()?.substringBefore(';')?.trim()
            val byMime = when {
                mime == null -> null
                mime == "application/pdf" -> PDF
                mime in WORD_MIMES -> WORD
                mime in SLIDES_MIMES -> SLIDES
                mime in SHEET_MIMES -> SHEET
                mime in ZIP_MIMES -> ZIP
                mime == "text/plain" -> TEXT
                mime.startsWith("image/") -> IMAGE
                mime.startsWith("video/") -> VIDEO
                mime.startsWith("audio/") || mime == "application/ogg" -> AUDIO
                else -> null
            }
            if (byMime != null) return byMime
            val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
            return BY_EXTENSION[ext]
        }
    }
}
