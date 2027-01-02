package com.mrfilefixit.feature.files.manager

import com.mrfilefixit.core.domain.archive.ArchiveLimits
import com.mrfilefixit.core.domain.archive.ArchivePaths
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException

/**
 * "Compress to ZIP" and "Extract here" in the File Manager, on files it can already reach by path. Extraction uses the
 * same entry-path checks as ZIP tools ([ArchivePaths]), so an archive can never write outside its own new folder.
 * Password-protected archives open in ZIP tools instead, which asks for the password.
 */
@Singleton
class ArchiveActions @Inject constructor(private val dispatchers: DispatcherProvider) {
    suspend fun zip(paths: List<String>, folder: String, name: String, onProgress: (Float) -> Unit): OperationResult =
        withContext(dispatchers.io) {
            val base = FileRules.sanitizeName(name.removeSuffix(".zip")) ?: "archive"
            val fileName = FileRules.uniqueName("$base.zip", false) { File(folder, it).exists() }
            val target = File(folder, fileName)
            var done = 0
            var failed = 0
            try {
                ZipFile(target).use { zip ->
                    paths.forEachIndexed { i, path ->
                        val source = File(path)
                        runCatching { if (source.isDirectory) zip.addFolder(source) else zip.addFile(source) }
                            .onSuccess { done++ }
                            .onFailure { failed++ }
                        onProgress((i + 1f) / paths.size)
                    }
                }
            } catch (_: ZipException) {
                target.delete()
                return@withContext OperationResult(0, paths.size, emptyList())
            }
            OperationResult(done, failed, listOf(target.absolutePath))
        }

    /** Extracts into a new folder next to the archive, named after it. */
    suspend fun unzip(path: String, onProgress: (Float) -> Unit): OperationResult = withContext(dispatchers.io) {
        val archive = File(path)
        val parent = archive.parentFile ?: return@withContext OperationResult(0, 1, emptyList())
        val folderName = FileRules.uniqueName(archive.nameWithoutExtension, true) { File(parent, it).exists() }
        val out = File(parent, folderName)
        var done = 0
        var failed = 0
        try {
            ZipFile(archive).use { zip ->
                if (zip.isEncrypted) return@withContext OperationResult(0, 1, emptyList())
                val headers = zip.fileHeaders
                val limits = ArchiveLimits()
                // Zip-bomb guard on the declared sizes; ZIP tools also checks every entry while it streams.
                val tooMany = headers.size > limits.maxEntries
                if (tooMany || headers.sumOf { it.uncompressedSize } > limits.maxExtractedBytes) {
                    return@withContext OperationResult(0, 1, emptyList())
                }
                out.mkdirs()
                headers.forEachIndexed { i, header ->
                    val safe = ArchivePaths.safeSegments(header.fileName)?.joinToString("/")
                    val bomb = header.uncompressedSize > limits.ratioFloorBytes && header.compressedSize > 0 &&
                        header.uncompressedSize / header.compressedSize > limits.maxCompressionRatio
                    if (safe == null || bomb) {
                        failed++
                    } else if (!header.isDirectory) {
                        val target = File(out, safe)
                        if (FileRules.isSameOrInside(target.canonicalPath, out.canonicalPath)) {
                            runCatching { zip.extractFile(header, out.absolutePath, safe) }
                                .onSuccess { done++ }
                                .onFailure { failed++ }
                        } else {
                            failed++
                        }
                    }
                    onProgress((i + 1f) / headers.size.coerceAtLeast(1))
                }
            }
        } catch (_: ZipException) {
            return@withContext OperationResult(done, failed + 1, listOf(out.absolutePath))
        }
        OperationResult(done, failed, listOf(out.absolutePath))
    }
}
