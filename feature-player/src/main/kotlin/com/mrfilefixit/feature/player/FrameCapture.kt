package com.mrfilefixit.feature.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Video screenshots. The frame is decoded again from the file at the playing position with [MediaMetadataRetriever]
 * (the picture on screen lives in a SurfaceView, which cannot be read back reliably), so it is the video's own
 * resolution, without controls or subtitles. Saved as JPEG to Pictures/Mr File Fixit through MediaStore, which needs
 * no storage permission on Android 10 and later; older phones get false.
 */
internal object FrameCapture {
    fun save(context: Context, uri: Uri, positionUs: Long, title: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val frame = grab(context, uri, positionUs) ?: return false
        return try {
            insert(context, frame, fileName(title))
        } finally {
            frame.recycle()
        }
    }

    private fun grab(context: Context, uri: Uri, positionUs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(positionUs, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun insert(context: Context, frame: Bitmap, name: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val item = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return false
        val written = runCatching {
            resolver.openOutputStream(item)?.use { frame.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) } == true
        }.getOrDefault(false)
        if (!written) {
            runCatching { resolver.delete(item, null, null) }
            return false
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        runCatching { resolver.update(item, values, null, null) }
        return true
    }

    /** "Movie_20270102_101530.jpg": the video's name without unsafe characters, and the time. */
    internal fun fileName(title: String, now: Date = Date()): String {
        val safe = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(MAX_NAME).ifBlank { "video" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(now)
        return "${safe}_$stamp.jpg"
    }

    private const val FOLDER = "Mr File Fixit"
    private const val QUALITY = 92
    private const val MAX_NAME = 80
}
