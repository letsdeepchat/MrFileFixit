package com.mrfilefixit.core.processing.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.core.net.toUri
import com.mrfilefixit.core.processing.io.LimitedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader

/**
 * An open ZIP for random access. zip4j reads from a [File], so a picked `content://` file is opened by its descriptor
 * through `/proc/self/fd` when the provider hands out a real, seekable file (Downloads, phone storage, WhatsApp
 * media). Only providers that stream through a pipe (some cloud apps) get a bounded copy in the app's private cache,
 * which is deleted on [close].
 */
internal class ZipSource private constructor(
    val file: ZipFile,
    private val descriptor: ParcelFileDescriptor?,
    private val copy: File?,
) : Closeable {
    val headers: List<FileHeader> = file.fileHeaders.orEmpty()

    override fun close() {
        runCatching { file.close() }
        runCatching { descriptor?.close() }
        copy?.delete()
    }

    companion object {
        fun open(context: Context, uri: String, password: CharArray?, maxBytes: Long): ZipSource {
            if (!uri.startsWith("content:")) {
                val local = File(uri.removePrefix("file://"))
                return checked(ZipSource(ZipFile(local, password), null, null))
            }
            val descriptor = context.contentResolver.openFileDescriptor(uri.toUri(), "r")
                ?: throw FileNotFoundException()
            if (seekable(descriptor)) {
                try {
                    val path = File("/proc/self/fd/${descriptor.fd}")
                    return checked(ZipSource(ZipFile(path, password), descriptor, null))
                } catch (_: IOException) {
                    // Fall through to the private copy below.
                }
            }
            descriptor.close()
            val dir = File(context.cacheDir, "zip-sources").apply { mkdirs() }
            val copy = File.createTempFile("src", ".zip", dir)
            try {
                val input = context.contentResolver.openInputStream(uri.toUri()) ?: throw FileNotFoundException()
                LimitedInputStream(input, maxBytes).use { stream -> copy.outputStream().use { stream.copyTo(it) } }
                return checked(ZipSource(ZipFile(copy, password), null, copy))
            } catch (e: Throwable) {
                copy.delete()
                throw e
            }
        }

        private fun seekable(descriptor: ParcelFileDescriptor): Boolean = try {
            Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_CUR) >= 0 && descriptor.statSize > 0
        } catch (_: android.system.ErrnoException) {
            false
        }

        /** Reads the central directory now, so a damaged file fails here instead of half way through. */
        private fun checked(source: ZipSource): ZipSource {
            try {
                if (!source.file.isValidZipFile) throw net.lingala.zip4j.exception.ZipException("Not a zip file")
                source.file.fileHeaders
            } catch (e: Throwable) {
                source.close()
                throw e
            }
            return source
        }
    }
}
