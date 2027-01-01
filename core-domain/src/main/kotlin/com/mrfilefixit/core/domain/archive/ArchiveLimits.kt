package com.mrfilefixit.core.domain.archive

import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.success

/**
 * Bounds for ZIP work. Archives can be far larger than the 50 MB the image and PDF tools accept, because entries are
 * streamed and never decoded, but a "zip bomb" (a tiny archive that claims or expands to terabytes) must still be
 * stopped: every entry is checked against its declared size while it is copied, not only before.
 */
data class ArchiveLimits(
    val maxArchiveBytes: Long = 4L * GIB,
    val maxEntries: Int = 20_000,
    val maxExtractedBytes: Long = 8L * GIB,
    /** An entry that expands more than this many times its compressed size and past [ratioFloorBytes] is refused. */
    val maxCompressionRatio: Long = 1_000,
    val ratioFloorBytes: Long = 64L * MIB,
    val maxFilesToAdd: Int = 500,
) {
    fun checkArchiveSize(bytes: Long?): AppResult<Unit> = if (bytes != null && bytes > maxArchiveBytes) {
        failure(AppError.FileTooLarge(bytes, maxArchiveBytes))
    } else {
        success(Unit)
    }

    fun checkListing(listing: ArchiveListing): AppResult<Unit> = when {
        listing.entries.size > maxEntries -> failure(AppError.TooManyFiles(listing.entries.size, maxEntries))
        listing.totalBytes > maxExtractedBytes -> failure(AppError.FileTooLarge(listing.totalBytes, maxExtractedBytes))
        else -> success(Unit)
    }

    /** True when writing [written] bytes of [entry] means the archive lied about the entry or is a bomb. */
    fun exceeds(entry: ArchiveEntry, written: Long): Boolean {
        val declared = entry.sizeBytes
        val overDeclared = declared >= 0 && written > declared
        val ratio = entry.compressedBytes > 0 && written > ratioFloorBytes &&
            written / entry.compressedBytes > maxCompressionRatio
        return overDeclared || ratio || written > maxExtractedBytes
    }

    companion object {
        private const val MIB = 1024L * 1024L
        private const val GIB = 1024L * MIB
        val DEFAULT = ArchiveLimits()
    }
}
