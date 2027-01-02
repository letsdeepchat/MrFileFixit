package com.mrfilefixit.feature.player.trim

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Adds a trimmed file to the phone's media library: Music/Mr File Fixit or Movies/Mr File Fixit. Android takes only
 * the types it knows there, and E-AC3 is not one of them, so such a file goes to Download/Mr File Fixit.
 */
internal object TrimStore {
    const val FOLDER = "Mr File Fixit"

    /** Never replaces a file: when the name is taken, a number is added. Null when it cannot be saved. */
    suspend fun save(context: Context, file: File, name: String, video: Boolean): Trimmed? {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.'))
        val kind = if (video) "video/" else "audio/"
        val known = type?.startsWith(kind) == true
        val mime = if (known) type else kind + name.substringAfterLast('.')
        val directory = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return copy(context, file, name, mime, directory)
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return (if (known) insert(context, file, name, mime, collection, directory) else null)
            ?: insert(context, file, name, mime, downloads, Environment.DIRECTORY_DOWNLOADS)
    }

    @Suppress("LongParameterList")
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insert(
        context: Context,
        file: File,
        name: String,
        mime: String,
        collection: Uri,
        directory: String,
    ): Trimmed? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            // Downloads name the type themselves, from the extension.
            if (directory != Environment.DIRECTORY_DOWNLOADS) put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val item = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        try {
            resolver.openOutputStream(item)?.use { to -> file.inputStream().use { it.copyTo(to) } }
                ?: throw IOException("No output for $item")
        } catch (_: IOException) {
            runCatching { resolver.delete(item, null, null) }
            return null
        }
        resolver.update(item, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        val saved = resolver.query(item, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        return Trimmed(item, saved ?: name, mime, directory)
    }

    /** Android 8 and 9 have no media folders for apps: a plain file, then the library is told about it. */
    @Suppress("DEPRECATION")
    private suspend fun copy(context: Context, file: File, name: String, mime: String, directory: String): Trimmed? {
        val folder = File(Environment.getExternalStoragePublicDirectory(directory), FOLDER)
        val target = freeName(folder, name)
        try {
            folder.mkdirs()
            file.copyTo(target)
        } catch (_: IOException) {
            target.delete()
            return null
        }
        val uri = suspendCancellableCoroutine<Uri?> { done ->
            MediaScannerConnection.scanFile(context, arrayOf(target.path), arrayOf(mime)) { _, uri ->
                if (done.isActive) done.resume(uri)
            }
        } ?: return null
        return Trimmed(uri, target.name, mime, directory)
    }

    internal fun freeName(folder: File, name: String): File = generateSequence(0) { it + 1 }
        .map { n ->
            val base = name.substringBeforeLast('.')
            File(folder, if (n == 0) name else "$base ($n).${name.substringAfterLast('.')}")
        }
        .first { !it.exists() }
}
