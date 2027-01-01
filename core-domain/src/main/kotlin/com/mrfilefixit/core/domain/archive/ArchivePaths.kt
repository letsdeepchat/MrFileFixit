package com.mrfilefixit.core.domain.archive

import com.mrfilefixit.core.domain.security.FilenameSanitizer

/**
 * Safe names for ZIP entries. An entry path comes from the archive, so it can try to escape the destination
 * ("../../x", "/etc/x", "C:\x") or carry control characters. Every folder part and the file name are sanitized on their
 * own; a path that is nothing but ".." or empty parts is refused.
 */
object ArchivePaths {
    private const val MAX_DEPTH = 32

    /** The folder parts and file name to create under the destination, or null when the entry must be skipped. */
    fun safeSegments(entryPath: String): List<String>? {
        val parts = entryPath.replace('\\', '/').split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." } || parts.size > MAX_DEPTH) return null
        return parts.map { FilenameSanitizer.sanitize(it) }
    }

    /**
     * [name], or "name (1).ext", "name (2).ext", ... when [taken] already holds it (compared case-insensitively, as
     * most phone storage is). Used for duplicate names inside one archive and for files already in the folder.
     */
    fun unique(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val base = name.substring(0, dot)
        val ext = name.substring(dot)
        var n = 1
        while (taken("$base ($n)$ext")) n++
        return "$base ($n)$ext"
    }

    /**
     * Entry names for new archive members: each picked file's display name, sanitized, with duplicates numbered so two
     * files called "photo.jpg" both survive.
     */
    fun entryNames(displayNames: List<String>): List<String> {
        val used = HashSet<String>()
        return displayNames.map { raw ->
            val name = unique(FilenameSanitizer.sanitize(raw)) { it.lowercase() in used }
            used += name.lowercase()
            name
        }
    }

    /** A folder name for extracting [archiveName]: its name without ".zip", sanitized. */
    fun folderFor(archiveName: String): String =
        FilenameSanitizer.sanitize(archiveName.removeSuffix(".zip").removeSuffix(".ZIP"), fallback = "archive")
}
