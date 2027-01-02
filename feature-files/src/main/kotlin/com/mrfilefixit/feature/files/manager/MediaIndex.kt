package com.mrfilefixit.feature.files.manager

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** One video or song in the library. */
data class MediaEntry(val uri: Uri, val item: FileItem, val folder: String, val durationMs: Long = 0)

/** Every video or every song, already grouped and sorted so the screen only draws. */
data class MediaShelf(
    val all: List<MediaEntry>,
    /** Folder name to its items, folders and items by name. */
    val folders: List<Pair<String, List<MediaEntry>>>,
    val recent: List<MediaEntry>,
) {
    companion object {
        private const val RECENT_COUNT = 100

        fun of(entries: List<MediaEntry>): MediaShelf {
            val byName = entries.sortedWith { a, b -> FileRules.naturalCompare(a.item.name, b.item.name) }
            return MediaShelf(
                all = byName,
                folders = byName.groupBy { it.folder }.toList()
                    .sortedWith { a, b -> FileRules.naturalCompare(a.first, b.first) },
                recent = entries.sortedByDescending { it.item.modifiedMillis }.take(RECENT_COUNT),
            )
        }
    }
}

/**
 * The video and music library, kept in memory while the app runs. Home fills it in the background, so opening the
 * Video or Music Player draws the list in its first frame; each later visit shows the kept list at once and refreshes
 * it quietly. All reading, grouping and sorting happens on the IO dispatcher, never on the main thread.
 */
@Singleton
class MediaIndex @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val videos = MutableStateFlow<MediaShelf?>(null)
    private val songs = MutableStateFlow<MediaShelf?>(null)

    /** The kept shelf, or null until the first read finished. */
    fun shelf(audio: Boolean): StateFlow<MediaShelf?> = (if (audio) songs else videos).asStateFlow()

    suspend fun refresh(audio: Boolean) {
        if (!StorageAccess.granted(context)) return
        val fresh = withContext(dispatchers.io) { MediaShelf.of(query(audio)) }
        (if (audio) songs else videos).value = fresh
    }

    /** First read ahead of time, from Home; does nothing when already filled or without access. */
    suspend fun warm() {
        if (videos.value == null) refresh(audio = false)
        if (songs.value == null) refresh(audio = true)
    }

    // Lint misses the close: every cursor here is closed by use {}.
    @SuppressLint("Recycle")
    private fun query(audio: Boolean): List<MediaEntry> {
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val own = if (audio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val type = if (audio) {
            MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
        } else {
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        }
        // Android does not recognise every format this player can play (.eac3, .dts, .flv on some phones) and indexes
        // those as plain files, so they are also matched by extension.
        val extra = if (audio) EXTRA_AUDIO else EXTRA_VIDEO
        val name = MediaStore.MediaColumns.DATA
        val selection = "${MediaStore.MediaColumns.SIZE} > 0 AND (${MediaStore.Files.FileColumns.MEDIA_TYPE} = $type" +
            extra.joinToString("") { " OR $name LIKE '%.$it'" } + ")"
        val out = mutableListOf<MediaEntry>()
        runCatching {
            context.contentResolver.query(files, PROJECTION, selection, null, null)?.use { c ->
                while (c.moveToNext() && out.size < LIMIT) {
                    val path = c.getString(COL_PATH) ?: continue
                    val item = FileItem(
                        path = path,
                        name = c.getString(COL_NAME) ?: path.substringAfterLast('/'),
                        isDirectory = false,
                        sizeBytes = c.getLong(COL_SIZE),
                        modifiedMillis = c.getLong(COL_DATE) * MS_PER_SECOND,
                    )
                    // ".ts" is also TypeScript and the like: only what this app treats as media counts.
                    val indexed = c.getInt(COL_TYPE) == type
                    if (!indexed && item.kind != (if (audio) FileKind.AUDIO else FileKind.VIDEO)) continue
                    out += MediaEntry(
                        uri = ContentUris.withAppendedId(if (indexed) own else files, c.getLong(COL_ID)),
                        item = item,
                        folder = path.substringBeforeLast('/').substringAfterLast('/'),
                        durationMs = c.getLong(COL_DURATION),
                    )
                }
            }
        }
        return out
    }

    private companion object {
        const val LIMIT = 10_000
        const val MS_PER_SECOND = 1000L
        val EXTRA_AUDIO = listOf("ac3", "eac3", "ec3", "dts", "opus", "aac", "flac", "mka", "alac")
        val EXTRA_VIDEO = listOf("mkv", "flv", "avi", "webm", "m2ts", "mts")
        val PROJECTION = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            // The column exists in the files table on every version; the constant moved to MediaColumns in Android 10.
            "duration",
        )
        const val COL_ID = 0
        const val COL_PATH = 1
        const val COL_NAME = 2
        const val COL_SIZE = 3
        const val COL_DATE = 4
        const val COL_TYPE = 5
        const val COL_DURATION = 6
    }
}
