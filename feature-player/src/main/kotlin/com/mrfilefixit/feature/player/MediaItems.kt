package com.mrfilefixit.feature.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** Turns a file's URI into a queue entry with the name, folder and picture the player shows for it. */
internal object MediaItems {
    /** Key of the folder name in an item's metadata extras; shown where a file has no artist. */
    const val FOLDER = "folder"

    /** The file's own name is the title. Reads the file's entry from disk. */
    fun of(context: Context, uri: Uri, mime: String?): MediaItem {
        val name = displayName(context, uri)
        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(name?.substringBeforeLast('.'))
                    // ArtworkLoader makes a thumbnail of the file itself when it has no cover inside.
                    .setArtworkUri(uri)
                    .setExtras(Bundle().apply { putString(FOLDER, folderOf(context, uri)) })
                    .build(),
            )
        // Some apps send octet-stream: let Media3 sniff the container instead of trusting it.
        mime?.takeIf { it.startsWith("video/") || it.startsWith("audio/") }?.let(builder::setMimeType)
        return builder.build()
    }

    fun displayName(context: Context, uri: Uri): String? = if (uri.scheme == "content") {
        column(context, uri, OpenableColumns.DISPLAY_NAME)
    } else {
        uri.lastPathSegment
    }

    private fun folderOf(context: Context, uri: Uri): String? = when {
        // The File Manager's own addresses and plain paths end in folder/name.
        uri.authority == "${context.packageName}.manager" || uri.scheme == "file" ->
            uri.pathSegments.let { it.getOrNull(it.size - 2) }
        uri.authority == MediaStore.AUTHORITY -> column(context, uri, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        else -> null
    }?.takeIf(String::isNotBlank)

    private fun column(context: Context, uri: Uri, name: String): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(name), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()
}
