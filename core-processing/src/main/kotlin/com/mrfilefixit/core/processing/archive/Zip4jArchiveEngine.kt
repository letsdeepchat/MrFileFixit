package com.mrfilefixit.core.processing.archive

import android.content.ContentResolver
import android.content.Context
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.mrfilefixit.core.domain.archive.ArchiveCompression
import com.mrfilefixit.core.domain.archive.ArchiveEngine
import com.mrfilefixit.core.domain.archive.ArchiveEntry
import com.mrfilefixit.core.domain.archive.ArchiveLimits
import com.mrfilefixit.core.domain.archive.ArchiveListing
import com.mrfilefixit.core.domain.archive.ArchivePaths
import com.mrfilefixit.core.domain.archive.CreateArchiveRequest
import com.mrfilefixit.core.domain.archive.ExtractArchiveRequest
import com.mrfilefixit.core.domain.archive.ExtractSummary
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.job.ProgressReporter
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.runCatchingAppFlat
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.processing.io.mapEngineError
import com.mrfilefixit.core.processing.io.newOutputFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod

/**
 * ZIP tools on zip4j (Apache-2.0, pure Java). Reading uses random access on the picked file ([ZipSource]), so the
 * archive is never loaded whole; each entry is copied through a 64 KB buffer straight into the folder the user picked
 * with the Storage Access Framework, and checked against [ArchiveLimits] while it is copied.
 */
internal class Zip4jArchiveEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val resolver: ContentResolver,
    private val dispatchers: DispatcherProvider,
) : ArchiveEngine {
    private val limits = ArchiveLimits.DEFAULT

    override suspend fun list(source: FileRef, password: CharArray?): AppResult<ArchiveListing> =
        withContext(dispatchers.io) {
            runCatchingAppFlat(::mapZipError) {
                val size = limits.checkArchiveSize(source.sizeBytes)
                if (size is Result.Failure) return@runCatchingAppFlat size
                ZipSource.open(context, source.uri, password, limits.maxArchiveBytes).use { zip ->
                    val listing = ArchiveListing(zip.headers.mapIndexed { i, h -> h.toEntry(i) })
                    when (val check = limits.checkListing(listing)) {
                        is Result.Failure -> check
                        else -> success(listing)
                    }
                }
            }
        }

    override suspend fun create(request: CreateArchiveRequest, progress: ProgressReporter): AppResult<OutputFile> =
        withContext(dispatchers.io) {
            runCatchingAppFlat(::mapZipError) {
                if (request.sources.isEmpty()) return@runCatchingAppFlat failure(AppError.EmptyFile)
                if (request.sources.size > limits.maxFilesToAdd) {
                    return@runCatchingAppFlat failure(AppError.TooManyFiles(request.sources.size, limits.maxFilesToAdd))
                }
                val file = newOutputFile(request.outputDir, request.baseName, "zip")
                val names = ArchivePaths.entryNames(request.sources.map { it.displayName })
                val total = request.sources.sumOf { it.sizeBytes?.coerceAtLeast(0) ?: 0 }.coerceAtLeast(1)
                var done = 0L
                val password = request.password?.takeIf { it.isNotEmpty() }
                try {
                    ZipOutputStream(file.outputStream().buffered(BUFFER), password).use { zip ->
                        request.sources.forEachIndexed { i, source ->
                            zip.putNextEntry(parameters(request.compression, source, names[i], password != null))
                            open(source.uri).use { input ->
                                copy(input, zip) { n ->
                                    done += n
                                    progress.report(done.toFloat() / total)
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                } catch (e: Throwable) {
                    file.delete()
                    throw e
                }
                progress.report(1f)
                success(OutputFile(file.absolutePath, file.name, ZIP_MIME, file.length()))
            }
        }

    override suspend fun extract(
        request: ExtractArchiveRequest,
        progress: ProgressReporter,
    ): AppResult<ExtractSummary> =
        withContext(dispatchers.io) {
            runCatchingAppFlat(::mapZipError) {
                val root = DocumentFile.fromTreeUri(context, request.destinationTree.toUri())
                    ?.takeIf { it.canWrite() } ?: return@runCatchingAppFlat failure(AppError.PermissionDenied)
                ZipSource.open(context, request.source.uri, request.password, limits.maxArchiveBytes).use { zip ->
                    val entries = zip.headers.mapIndexed { i, h -> h to h.toEntry(i) }
                        .filter { (_, e) -> !e.isDirectory && request.wants(e.index) }
                    if (entries.any { it.second.encrypted } && request.password?.isNotEmpty() != true) {
                        return@runCatchingAppFlat failure(AppError.PasswordRequired)
                    }
                    val total = entries.sumOf { it.second.sizeBytes.coerceAtLeast(0) }.coerceAtLeast(1)
                    val existing = root.listFiles().mapNotNull { it.name?.lowercase() }.toSet()
                    val folderName = ArchivePaths.unique(ArchivePaths.folderFor(request.folderName)) {
                        it.lowercase() in existing
                    }
                    val folder = root.createDirectory(folderName) ?: return@runCatchingAppFlat failure(
                        AppError.PermissionDenied,
                    )
                    val writer = TreeWriter(folder)
                    var done = 0L
                    var skipped = 0
                    var written = 0
                    var bytes = 0L
                    for ((header, entry) in entries) {
                        currentCoroutineContext().ensureActive()
                        val segments = ArchivePaths.safeSegments(entry.path)
                        if (segments == null) {
                            skipped++
                            continue
                        }
                        val target = writer.newFile(segments) ?: return@runCatchingAppFlat failure(
                            AppError.PermissionDenied,
                        )
                        val out = resolver.openOutputStream(target.uri) ?: throw FileNotFoundException()
                        var entryBytes = 0L
                        try {
                            out.buffered(BUFFER).use { sink ->
                                zip.file.getInputStream(header).use { input ->
                                    copy(input, sink) { n ->
                                        entryBytes += n
                                        done += n
                                        if (limits.exceeds(entry, entryBytes)) throw ArchiveBombException()
                                        progress.report(done.toFloat() / total)
                                    }
                                }
                            }
                        } catch (e: Throwable) {
                            target.delete()
                            throw e
                        }
                        written++
                        bytes += entryBytes
                    }
                    progress.report(1f)
                    success(ExtractSummary(written, writer.renamed, skipped, bytes))
                }
            }
        }

    @Suppress("Recycle") // Closed by the caller's use {}.
    private fun open(uri: String): InputStream =
        resolver.openInputStream(uri.toUri())?.buffered(BUFFER) ?: throw FileNotFoundException()

    private fun parameters(
        compression: ArchiveCompression,
        source: FileRef,
        name: String,
        encrypt: Boolean,
    ): ZipParameters = ZipParameters().apply {
        fileNameInZip = name
        val size = source.sizeBytes
        // zip4j needs the exact size up front to store an entry uncompressed; without it, use the fastest deflate.
        if (compression == ArchiveCompression.STORE && size != null && size >= 0) {
            compressionMethod = CompressionMethod.STORE
            entrySize = size
        } else {
            compressionMethod = CompressionMethod.DEFLATE
            compressionLevel = when (compression) {
                ArchiveCompression.STORE, ArchiveCompression.FAST -> CompressionLevel.FASTEST
                ArchiveCompression.NORMAL -> CompressionLevel.NORMAL
                ArchiveCompression.MAXIMUM -> CompressionLevel.MAXIMUM
            }
        }
        if (encrypt) {
            isEncryptFiles = true
            encryptionMethod = EncryptionMethod.AES
            aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        }
    }

    private suspend fun copy(input: InputStream, output: OutputStream, onBytes: (Int) -> Unit) {
        val buffer = ByteArray(BUFFER)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
            onBytes(n)
        }
    }

    private fun ExtractArchiveRequest.wants(index: Int) = entries.isEmpty() || index in entries

    private fun FileHeader.toEntry(index: Int) = ArchiveEntry(
        index = index,
        path = fileName.orEmpty(),
        sizeBytes = uncompressedSize,
        compressedBytes = compressedSize,
        isDirectory = isDirectory,
        encrypted = isEncrypted,
    )

    private fun mapZipError(throwable: Throwable): AppError = when {
        throwable is ArchiveBombException ->
            AppError.FileTooLarge(limits.maxExtractedBytes + 1, limits.maxExtractedBytes)
        throwable is ZipException && throwable.type == ZipException.Type.WRONG_PASSWORD -> AppError.WrongPassword
        throwable is ZipException && throwable.message?.contains("password", ignoreCase = true) == true ->
            AppError.PasswordRequired
        throwable is ZipException -> AppError.CorruptFile
        throwable is java.util.zip.ZipException -> AppError.CorruptFile
        throwable is java.io.EOFException -> AppError.CorruptFile
        else -> mapEngineError(throwable)
    }

    /**
     * Creates files and sub-folders under [root] from the entries' safe path parts. Folders are created once and
     * remembered; a name already taken in a folder gets " (1)", " (2)", ... like a file manager does.
     */
    private class TreeWriter(private val root: DocumentFile) {
        private val folders = HashMap<String, DocumentFile>()
        private val names = HashMap<String, MutableSet<String>>()
        var renamed = 0
            private set

        fun newFile(segments: List<String>): DocumentFile? {
            var dir = root
            var key = ""
            for (part in segments.dropLast(1)) {
                val parentKey = key
                key = "$key/${part.lowercase()}"
                dir = folders[key] ?: run {
                    val taken = names.getOrPut(parentKey) { HashSet() }
                    val name = ArchivePaths.unique(part) { it.lowercase() in taken }
                    taken += name.lowercase()
                    (dir.createDirectory(name) ?: return null).also { folders[key] = it }
                }
            }
            val taken = names.getOrPut(key) { HashSet() }
            val wanted = segments.last()
            val name = ArchivePaths.unique(wanted) { it.lowercase() in taken }
            if (name != wanted) renamed++
            taken += name.lowercase()
            // octet-stream keeps the exact name: providers add no extension of their own for it.
            return dir.createFile(OCTET_STREAM, name)
        }
    }

    private class ArchiveBombException : java.io.IOException("Entry larger than declared")

    private companion object {
        const val BUFFER = 64 * 1024
        const val ZIP_MIME = "application/zip"
        const val OCTET_STREAM = "application/octet-stream"
    }
}
