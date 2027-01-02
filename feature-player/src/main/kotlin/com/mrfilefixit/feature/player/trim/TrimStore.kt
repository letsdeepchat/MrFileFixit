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

/** Adds a trimmed file to the phone's media library: Music/Mr File Fixit or Movies/Mr File Fixit. */
internal object TrimStore {
    const val FOLDER = "Mr File Fixit"

    /** Never replaces a file: when the name is taken, a number is added. Null when it cannot be saved. */
    suspend fun save(context: Context, file: File, name: String, video: Boolean): Trimmed? {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.'))
        val kind = if (video) "video/" else "audio/"
        val mime = type?.takeIf { it.startsWith(kind) } ?: (kind + name.substringAfterLast('.'))
        val directory = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            insert(context, file, name, mime, video, directory)
        } else {
            copy(context, file, name, mime, directory)
        }
    }

    @Suppress("LongParameterList")
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insert(
        context: Context,
        file: File,
        name: String,
        mime: String,
        video: Boolean,
        directory: String,
    ): Trimmed? {
        val resolver = context.contentResolver
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val item = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        try {
            val output = resolver.openOutputStream(item) ?: throw IOException("No output for $item")
            output.use { to -> file.inputStream().use { it.copyTo(to) } }
        } catch (_: IOException) {
            runCatching { resolver.delete(item, null, null) }
            return null
        }
        resolver.update(item, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        val saved = resolver.query(item, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        return Trimmed(item, saved ?: name, mime)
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
        return Trimmed(uri, target.name, mime)
    }

    internal fun freeName(folder: File, name: String): File = generateSequence(0) { it + 1 }
        .map { n ->
            val base = name.substringBeforeLast('.')
            File(folder, if (n == 0) name else "$base ($n).${name.substringAfterLast('.')}")
        }
        .first { !it.exists() }
}
