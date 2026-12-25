package com.mrfilefixit.core.storage.recent

import android.content.ContentResolver
import android.content.Context
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import com.mrfilefixit.core.domain.file.AppFolder
import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.file.SaveNotifier
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.recent.RecentAction
import com.mrfilefixit.core.domain.recent.RecentEntry
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentFile
import com.mrfilefixit.core.domain.recent.RecentHistory
import com.mrfilefixit.core.domain.recent.RecentJson
import com.mrfilefixit.core.domain.recent.RecentPolicy
import com.mrfilefixit.core.domain.recent.RecentRepository
import com.mrfilefixit.core.domain.recent.fileFormatOf
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.runCatchingApp
import com.mrfilefixit.core.domain.result.runCatchingAppFlat
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.domain.security.FilenameSanitizer
import com.mrfilefixit.core.storage.files.MediaStoreAppFolder
import com.mrfilefixit.core.storage.files.jobFileOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Recent Changes on disk, in app-private `files/recent/`: `index.json` with the entries, and `files/<id>/<name>` with a
 * private copy of each file so it can be reopened, saved again and shared after the tool's temporary files are wiped.
 * Like resume drafts, these stay on the phone: backup is disabled app-wide and nothing is uploaded. The list is capped
 * ([RecentPolicy]) and copies of entries that fall off are deleted at once; "Clear" removes everything.
 */
@Singleton
internal class FileRecentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val resolver: ContentResolver,
    private val folder: MediaStoreAppFolder,
    private val notifier: SaveNotifier,
    private val dispatchers: DispatcherProvider,
) : RecentRepository {
    private val root = File(context.filesDir, DIR)
    private val copies = File(root, FILES)
    private val index = File(root, INDEX)
    private val lock = Mutex()
    private val state = MutableStateFlow<List<RecentEntry>?>(null)

    override val entries: Flow<List<RecentEntry>> = state.filterNotNull().onStart { ensureLoaded() }

    override suspend fun record(
        output: OutputFile,
        feature: RecentFeature,
        action: RecentAction,
        location: SavedLocation?,
    ) {
        // A failure here must never turn a successful save or share into an error, so the result is ignored.
        io {
            val id = UUID.randomUUID().toString()
            val title = location?.displayName?.takeIf { it.isNotBlank() } ?: output.displayName
            val cached = copyIn(output, id, title)
            val entry = RecentEntry(
                id = id,
                title = title,
                feature = feature,
                fileFormat = fileFormatOf(title, output.mimeType),
                mimeType = output.mimeType,
                action = action,
                timestampMillis = System.currentTimeMillis(),
                sizeBytes = output.sizeBytes,
                folderLabel = location?.folderLabel,
                savedUri = location?.uri,
                cachedName = cached,
                sourceKey = output.path.hashCode().toString(),
            )
            val update = RecentHistory.add(loaded(), entry)
            update.evicted.forEach { evicted -> if (evicted.id != id) deleteCopy(evicted.id) }
            persist(update.entries)
        }
    }

    override suspend fun open(id: String): AppResult<RecentFile> = withContext(dispatchers.io) {
        val entry = lock.withLock { loaded() }.firstOrNull { it.id == id }
            ?: return@withContext failure(AppError.FileNotFound)
        val copy = entry.cachedName?.let { copyFile(entry.id, it) }?.takeIf { it.isFile }
        val saved = entry.savedUri
        when {
            copy != null -> success(
                RecentFile(entry, FileProvider.getUriForFile(context, authority(), copy).toString()),
            )
            saved != null && isReadable(saved) -> success(RecentFile(entry, saved))
            else -> failure(AppError.FileNotFound)
        }
    }

    override suspend fun saveCopy(id: String, destination: DestinationUri): AppResult<SavedLocation> {
        val file = when (val opened = open(id)) {
            is Result.Success -> opened.value
            is Result.Failure -> return opened
        }
        val entry = file.entry
        val source = { resolver.openInputStream(file.uri.toUri()) }
        val name = AppFolder.nameOf(destination)
        val saved: AppResult<SavedLocation> = if (name != null) {
            folder.saveFrom(name.ifBlank { entry.title }, entry.mimeType, source)
        } else {
            withContext(dispatchers.io) {
                runCatchingAppFlat {
                    val written = source()?.use { input ->
                        resolver.openOutputStream(destination.value.toUri(), "w")?.use { input.copyTo(it) }
                    }
                    if (written == null) {
                        failure(AppError.PermissionDenied)
                    } else {
                        success(SavedLocation(destination.value, entry.title, "", entry.mimeType))
                    }
                }
            }
        }
        if (saved is Result.Success) {
            if (name != null) notifier.notify(saved.value)
            val location = saved.value
            io {
                val moved = entry.copy(
                    action = RecentAction.SAVED,
                    timestampMillis = System.currentTimeMillis(),
                    savedUri = location.uri,
                    folderLabel = location.folderLabel,
                )
                persist(listOf(moved) + loaded().filterNot { it.id == id })
            }
        }
        return saved
    }

    override suspend fun remove(id: String) {
        io {
            deleteCopy(id)
            persist(loaded().filterNot { it.id == id })
        }
    }

    override suspend fun clear() {
        io {
            copies.deleteRecursively()
            persist(emptyList())
        }
    }

    /** The saved copy is still there and readable: our own MediaStore file, or a "Save as" document we can open. */
    private suspend fun isReadable(uri: String): Boolean {
        val parsed = uri.toUri()
        if (parsed.authority == MEDIA_AUTHORITY) return folder.exists(uri)
        return try {
            resolver.openFileDescriptor(parsed, "r")?.use { true } == true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun copyIn(output: OutputFile, id: String, title: String): String? {
        if (output.sizeBytes > RecentPolicy.MAX_CACHED_BYTES) return null
        val source = context.jobFileOf(output) ?: return null
        val name = FilenameSanitizer.sanitize(title).ifBlank { FALLBACK_NAME }
        val dir = File(copies, id).apply { mkdirs() }
        source.copyTo(File(dir, name), overwrite = true)
        return name
    }

    private fun copyFile(id: String, name: String): File? {
        if (!ID.matches(id)) return null
        val file = File(File(copies, id), name).canonicalFile
        return file.takeIf { it.path.startsWith(copies.canonicalPath + File.separator) }
    }

    private fun deleteCopy(id: String) {
        if (ID.matches(id)) File(copies, id).deleteRecursively()
    }

    private suspend fun ensureLoaded() {
        if (state.value == null) io { loaded() }
    }

    /** Call under [lock]. */
    private fun loaded(): List<RecentEntry> = state.value ?: run {
        val read = if (index.isFile) RecentJson.decode(index.readText()) else emptyList()
        state.value = read
        read
    }

    /** Call under [lock]. Written to a temporary file and renamed, so a crash cannot leave a broken index. */
    private fun persist(entries: List<RecentEntry>) {
        root.mkdirs()
        val tmp = File(root, INDEX + TMP)
        tmp.writeText(RecentJson.encode(entries))
        if (!tmp.renameTo(index)) {
            tmp.copyTo(index, overwrite = true)
            tmp.delete()
        }
        state.value = entries
    }

    private fun authority() = "${context.packageName}.files"

    private suspend fun io(block: () -> Unit) {
        withContext(dispatchers.io) { lock.withLock { runCatchingApp { block() } } }
    }

    private companion object {
        const val DIR = "recent"
        const val FILES = "files"
        const val INDEX = "index.json"
        const val TMP = ".tmp"
        const val FALLBACK_NAME = "file"
        const val MEDIA_AUTHORITY = "media"
        val ID = Regex("^[A-Za-z0-9-]{1,64}$")
    }
}
