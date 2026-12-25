package com.mrfilefixit.core.storage.files

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import com.mrfilefixit.core.domain.file.APP_SAVE_FOLDER_NAME
import com.mrfilefixit.core.domain.file.AppFolder
import com.mrfilefixit.core.domain.file.AppFolderStore
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.runCatchingAppFlat
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.domain.security.FilenameSanitizer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext

/**
 * Saves into Download/Mr File Fixit through MediaStore. On Android 10+ an app may add files to the shared Downloads
 * collection without any storage permission, and MediaStore creates the folder on first use, so the app still asks
 * for no write or all-files access. Every file type is allowed there (images, PDF, Word, text), and every file manager
 * and upload picker can reach it.
 *
 * The entry is created as pending (hidden from other apps), filled, then published; a failed copy deletes it, so no
 * empty or half-written file is ever left behind. Before Android 10 this needs WRITE_EXTERNAL_STORAGE, which the app
 * deliberately never asks for, so [isAvailable] is false there and the screens keep using "Save as".
 */
@Singleton
internal class MediaStoreAppFolder @Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    private val resolver: ContentResolver,
    private val dispatchers: DispatcherProvider,
) : AppFolderStore {

    override val isAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    override suspend fun save(output: OutputFile, displayName: String): AppResult<SavedLocation> =
        withContext(dispatchers.io) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext failure(AppError.PermissionDenied)
            runCatchingAppFlat {
                val file = context.jobFileOf(output) ?: return@runCatchingAppFlat failure(AppError.FileNotFound)
                val name = displayName.ifBlank { output.displayName }
                insert(name, output.mimeType) { file.inputStream() }
            }
        }

    /** Saves any readable file (a Recent Changes copy) into the folder; same rules as [save]. */
    suspend fun saveFrom(displayName: String, mimeType: String, open: () -> InputStream?): AppResult<SavedLocation> =
        withContext(dispatchers.io) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext failure(AppError.PermissionDenied)
            runCatchingAppFlat { insert(displayName, mimeType, open) }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insert(displayName: String, mimeType: String, open: () -> InputStream?): AppResult<SavedLocation> {
        val name = AppFolder.uniqueName(FilenameSanitizer.sanitize(displayName).ifBlank { DEFAULT_NAME }, ::isTaken)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection(), values) ?: return failure(AppError.PermissionDenied)
        var published = false
        try {
            val source = open() ?: throw FileNotFoundException()
            source.use { input -> resolver.openOutputStream(uri, "w")?.use { input.copyTo(it) } }
                ?: throw FileNotFoundException()
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            published = true
        } finally {
            // Out of space, or the copy failed: take the hidden entry away again.
            if (!published) resolver.delete(uri, null, null)
        }
        return success(SavedLocation(uri.toString(), name, FOLDER_LABEL, mimeType))
    }

    override suspend fun exists(uri: String): Boolean = withContext(dispatchers.io) {
        try {
            resolver.query(uri.toUri(), arrayOf(MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.moveToFirst() } ?: false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    /** A file of that name already in our folder (only files this app added are visible to it, which is enough). */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun isTaken(name: String): Boolean = resolver.query(
        collection(),
        arrayOf(MediaStore.MediaColumns._ID),
        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
        arrayOf(RELATIVE_PATH, name),
        null,
    )?.use { it.count > 0 } ?: false

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun collection(): Uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private companion object {
        val RELATIVE_PATH = "${Environment.DIRECTORY_DOWNLOADS}/$APP_SAVE_FOLDER_NAME/"
        val FOLDER_LABEL = "${Environment.DIRECTORY_DOWNLOADS}/$APP_SAVE_FOLDER_NAME"
        const val DEFAULT_NAME = "MrFileFixit"
    }
}
