package com.mrfilefixit.core.domain.archive

import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.job.ProgressReporter
import com.mrfilefixit.core.domain.result.AppResult

/** One file or folder inside a ZIP, as listed before anything is extracted. [path] uses `/` between folders. */
data class ArchiveEntry(
    val index: Int,
    val path: String,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val isDirectory: Boolean,
    val encrypted: Boolean,
) {
    /** The last part of [path], for display. */
    val name: String get() = path.trimEnd('/').substringAfterLast('/')

    override fun toString(): String = "ArchiveEntry(#$index, size=$sizeBytes, dir=$isDirectory, enc=$encrypted)"
}

/** What a ZIP holds. [encrypted] is true when any entry needs a password. */
data class ArchiveListing(val entries: List<ArchiveEntry>) {
    val files: List<ArchiveEntry> get() = entries.filterNot { it.isDirectory }
    val encrypted: Boolean get() = entries.any { it.encrypted }
    val totalBytes: Long get() = files.sumOf { it.sizeBytes.coerceAtLeast(0) }
}

/** ZIP compression levels offered when creating an archive. */
enum class ArchiveCompression { STORE, FAST, NORMAL, MAXIMUM }

/**
 * A new ZIP from [sources]. [baseName] is the name the user typed (sanitized by the engine). A non-empty [password]
 * encrypts every entry with AES-256. Passwords live only in memory for the job and are never stored.
 */
class CreateArchiveRequest(
    val sources: List<FileRef>,
    val outputDir: String,
    val baseName: String,
    val compression: ArchiveCompression,
    val password: CharArray?,
) {
    override fun toString(): String = "CreateArchiveRequest(files=${sources.size}, level=$compression)"
}

/**
 * Extract [entries] (indexes from [ArchiveListing]; empty means all) from [source] into the folder tree the user picked
 * ([destinationTree], a SAF tree URI), inside a new sub-folder named [folderName].
 */
class ExtractArchiveRequest(
    val source: FileRef,
    val destinationTree: String,
    val folderName: String,
    val entries: Set<Int>,
    val password: CharArray?,
) {
    override fun toString(): String = "ExtractArchiveRequest(entries=${entries.size})"
}

/** How an extraction ended: files written, files renamed because the name was taken, entries skipped as unsafe. */
data class ExtractSummary(val written: Int, val renamed: Int, val skipped: Int, val bytes: Long)

/**
 * The ZIP engine. Archives are read as a stream or by random access without loading them whole, and every entry is
 * copied in small buffers, so a large archive never sits in memory.
 *
 * Errors: [com.mrfilefixit.core.domain.result.AppError.PasswordRequired] when an entry is encrypted and no password was
 * given, WrongPassword, CorruptFile for damaged archives, FileTooLarge / TooManyFiles for archives over
 * [ArchiveLimits], StorageFull when the destination runs out of space.
 */
interface ArchiveEngine {
    suspend fun list(source: FileRef, password: CharArray?): AppResult<ArchiveListing>

    suspend fun create(request: CreateArchiveRequest, progress: ProgressReporter): AppResult<OutputFile>

    suspend fun extract(request: ExtractArchiveRequest, progress: ProgressReporter): AppResult<ExtractSummary>
}
