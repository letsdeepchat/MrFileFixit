package com.mrfilefixit.feature.files.manager

import java.util.Locale

/** One file or folder as the File Manager lists it. [path] is an absolute path on the phone's storage. */
data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    /** Items inside a folder (-1 when not counted). */
    val childCount: Int = -1,
) {
    val extension: String get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val kind: FileKind get() = if (isDirectory) FileKind.FOLDER else FileRules.kindOf(name)

    /** Never logs the name or path: release builds must not log file names. */
    override fun toString(): String = "FileItem(dir=$isDirectory, size=$sizeBytes)"
}

/** What a file is, for its icon and for where it opens. */
enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, PDF, TEXT, ARCHIVE, APK, OTHER }

/** The category tiles of the File Manager home. */
enum class FileCategory { IMAGES, VIDEOS, AUDIO, DOCUMENTS, DOWNLOADS, APKS, ARCHIVES }

enum class SortField { NAME, DATE, SIZE, TYPE }

data class SortOrder(val field: SortField = SortField.NAME, val ascending: Boolean = true)

/** Pure rules of the File Manager, kept free of Android so they are unit tested on the JVM. */
object FileRules {
    private val IMAGES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg")
    private val VIDEOS = setOf(
        "mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts", "flv", "wmv", "mpg", "mpeg", "m2ts",
        "mts",
    )
    private val AUDIO = setOf(
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "amr", "wma", "mka", "ac3", "eac3", "ec3", "dts",
        "mid", "midi",
    )
    private val DOCUMENTS =
        setOf("doc", "docx", "ppt", "pptx", "xls", "xlsx", "odt", "ods", "odp", "rtf", "csv", "epub")
    private val TEXT = setOf("txt", "md", "log", "json", "xml", "html", "htm", "srt", "vtt")
    private val ARCHIVES = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")

    /** Extensions of the Documents category (PDF, Office, text). */
    val documentExtensions: Set<String> = DOCUMENTS + TEXT + "pdf"
    val archiveExtensions: Set<String> = ARCHIVES

    fun kindOf(name: String): FileKind = when (val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        in IMAGES -> FileKind.IMAGE
        in VIDEOS -> FileKind.VIDEO
        in AUDIO -> FileKind.AUDIO
        "pdf" -> FileKind.PDF
        in DOCUMENTS -> FileKind.DOCUMENT
        in TEXT -> FileKind.TEXT
        in ARCHIVES -> FileKind.ARCHIVE
        "apk", "apks", "xapk" -> FileKind.APK
        else -> if (ext.isEmpty()) FileKind.OTHER else FileKind.OTHER
    }

    /** The MIME type for opening and sharing, by extension; "application/octet-stream" when unknown. */
    fun mimeOf(name: String): String = when (val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "avif" -> "image/avif"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "wmv" -> "video/x-ms-wmv"
        "mpg", "mpeg" -> "video/mpeg"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "amr" -> "audio/amr"
        "ac3" -> "audio/ac3"
        "eac3", "ec3" -> "audio/eac3"
        "dts" -> "audio/vnd.dts"
        "mka" -> "audio/x-matroska"
        "wma" -> "audio/x-ms-wma"
        "mid", "midi" -> "audio/midi"
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "csv" -> "text/csv"
        "txt", "log", "md", "srt" -> "text/plain"
        "html", "htm" -> "text/html"
        "json" -> "application/json"
        "xml" -> "text/xml"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        else -> if (ext.isEmpty()) "application/octet-stream" else "application/octet-stream"
    }

    fun inCategory(name: String, category: FileCategory): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (category) {
            FileCategory.IMAGES -> ext in IMAGES
            FileCategory.VIDEOS -> ext in VIDEOS
            FileCategory.AUDIO -> ext in AUDIO
            FileCategory.DOCUMENTS -> ext in documentExtensions
            FileCategory.APKS -> ext == "apk"
            FileCategory.ARCHIVES -> ext in ARCHIVES
            FileCategory.DOWNLOADS -> true
        }
    }

    /**
     * A name that is safe to create: no path separators, no control characters, no leading or trailing spaces or
     * dots, and not "." or "..". Returns null when nothing usable is left.
     */
    fun sanitizeName(input: String): String? {
        val cleaned = input
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trimEnd('.')
            .take(MAX_NAME)
        return cleaned.takeUnless { it.isEmpty() || it == "." || it == ".." || it.all { c -> c == '_' } }
    }

    /**
     * A free name in a folder: "Report.pdf", then "Report (1).pdf", "Report (2).pdf"... [taken] answers whether a
     * name already exists (case-insensitively, as on Android storage).
     */
    fun uniqueName(name: String, isDirectory: Boolean, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = if (isDirectory) -1 else name.lastIndexOf('.').takeIf { it > 0 } ?: -1
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (!taken(candidate)) return candidate
            i++
        }
    }

    /** Folders first, then by the chosen field; names compare naturally ("file 2" before "file 10"). */
    fun comparator(order: SortOrder): Comparator<FileItem> {
        val byField: Comparator<FileItem> = when (order.field) {
            SortField.NAME -> Comparator { a, b -> naturalCompare(a.name, b.name) }
            SortField.DATE -> compareBy { it.modifiedMillis }
            SortField.SIZE -> compareBy { if (it.isDirectory) it.childCount.toLong() else it.sizeBytes }
            SortField.TYPE -> compareBy<FileItem> { it.extension }
                .thenComparator { a, b -> naturalCompare(a.name, b.name) }
        }
        val directed = if (order.ascending) byField else byField.reversed()
        return compareByDescending<FileItem> { it.isDirectory }.then(directed)
    }

    /** Case-insensitive compare where runs of digits compare by value. */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i
                val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }

    /** True when [child] is [parent] itself or inside it: copying or moving a folder into itself is refused. */
    fun isSameOrInside(child: String, parent: String): Boolean {
        val c = child.trimEnd('/')
        val p = parent.trimEnd('/')
        return c == p || c.startsWith("$p/")
    }

    /** The breadcrumb parts of [path] below [root]: "/storage/emulated/0/Download/A" -> [Download, A]. */
    fun crumbs(path: String, root: String): List<String> {
        val relative = path.removePrefix(root.trimEnd('/')).trim('/')
        return if (relative.isEmpty()) emptyList() else relative.split('/')
    }

    /** Used-space fraction for the storage bar, 0..1. */
    fun usedFraction(totalBytes: Long, freeBytes: Long): Float =
        if (totalBytes <= 0) 0f else ((totalBytes - freeBytes).toFloat() / totalBytes).coerceIn(0f, 1f)

    private const val MAX_NAME = 120
}
