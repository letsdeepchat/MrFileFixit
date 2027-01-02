package com.mrfilefixit.feature.files.manager

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A storage the phone has mounted: internal shared storage, an SD card or a USB drive. */
data class StorageVolumeInfo(
    val path: String,
    val label: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val removable: Boolean,
) {
    val usedBytes: Long get() = totalBytes - freeBytes
}

/** Count and total size of a category tile. */
data class CategorySummary(val count: Int, val bytes: Long)

/** How a copy, move or delete ended. */
data class OperationResult(val done: Int, val failed: Int, val changedPaths: List<String>)

/**
 * File access for the File Manager, on plain java.io.File paths (the app has all-files access while this is used)
 * plus MediaStore for fast category counts and lists. Every call runs on the IO dispatcher and never throws: a file
 * that cannot be read is skipped and counted as failed. File names are never logged.
 */
@Singleton
class FileRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) {
    val primaryRoot: String get() = Environment.getExternalStorageDirectory().absolutePath

    val downloadsDir: String
        get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /** Internal storage first, then SD cards and USB drives that are mounted. Readable without any permission. */
    fun volumes(): List<StorageVolumeInfo> {
        val manager = context.getSystemService(StorageManager::class.java)
        val found = mutableListOf<StorageVolumeInfo>()
        val primary = File(primaryRoot)
        found += volume(primary, context.getString(com.mrfilefixit.feature.files.R.string.files_internal), false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && manager != null) {
            manager.storageVolumes
                .filter { !it.isPrimary && it.state == Environment.MEDIA_MOUNTED }
                .forEach { v -> v.directory?.let { found += volume(it, v.getDescription(context), true) } }
        } else {
            // Android 8 to 10: the app-specific folder on each card, minus "Android/data/<package>/files".
            context.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { dir ->
                val root = dir.absolutePath.substringBefore("/Android/")
                found += volume(File(root), File(root).name, true)
            }
        }
        return found
    }

    private fun volume(dir: File, label: String, removable: Boolean): StorageVolumeInfo {
        val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull()
        return StorageVolumeInfo(
            path = dir.absolutePath,
            label = label,
            totalBytes = stat?.totalBytes ?: 0,
            freeBytes = stat?.availableBytes ?: 0,
            removable = removable,
        )
    }

    suspend fun list(dir: String, showHidden: Boolean): List<FileItem> = withContext(dispatchers.io) {
        val children = File(dir).listFiles() ?: return@withContext emptyList()
        children.asSequence()
            .filter { showHidden || !it.name.startsWith('.') }
            .map { it.toItem(countChildren = true) }
            .toList()
    }

    /** Files of a category, newest first, from MediaStore (fast, indexed). Downloads walks the Download folder. */
    suspend fun category(category: FileCategory, limit: Int = CATEGORY_LIMIT): List<FileItem> =
        withContext(dispatchers.io) {
            if (category == FileCategory.DOWNLOADS) {
                return@withContext walk(File(downloadsDir), limit) { true }
            }
            query(selectionFor(category), limit)
        }

    /** Counts and sizes for every category tile. */
    suspend fun summaries(): Map<FileCategory, CategorySummary> = withContext(dispatchers.io) {
        FileCategory.entries.associateWith { category ->
            if (category == FileCategory.DOWNLOADS) {
                val files = walk(File(downloadsDir), WALK_LIMIT) { true }
                CategorySummary(files.size, files.sumOf { it.sizeBytes })
            } else {
                summary(selectionFor(category))
            }
        }
    }

    /** The newest files anywhere on the phone, changed in the last [days] days. */
    suspend fun recent(days: Int = RECENT_DAYS, limit: Int = RECENT_LIMIT): List<FileItem> =
        withContext(dispatchers.io) {
            val since = System.currentTimeMillis() / MS_PER_SECOND - days * SECONDS_PER_DAY
            query(Selection("${MediaStore.MediaColumns.DATE_MODIFIED} >= ?", arrayOf(since.toString())), limit)
                .filterNot { it.name.startsWith('.') }
        }

    /** Files and folders under [root] whose name contains [text], depth first, at most [limit]. */
    suspend fun search(root: String, text: String, limit: Int = SEARCH_LIMIT): List<FileItem> =
        withContext(dispatchers.io) {
            val needle = text.trim().lowercase()
            if (needle.isEmpty()) return@withContext emptyList()
            walk(File(root), limit, includeDirs = true) { it.name.lowercase().contains(needle) }
        }

    suspend fun items(paths: Collection<String>): List<FileItem> = withContext(dispatchers.io) {
        paths.map(::File).filter(File::exists).map { it.toItem(countChildren = true) }
    }

    suspend fun createFolder(parent: String, name: String): Boolean = withContext(dispatchers.io) {
        val safe = FileRules.sanitizeName(name) ?: return@withContext false
        val dir = File(parent, safe)
        !dir.exists() && dir.mkdirs()
    }

    /** Renames in place; returns the new path, or null if the name is unusable or taken. */
    suspend fun rename(path: String, newName: String): String? = withContext(dispatchers.io) {
        val source = File(path)
        val safe = FileRules.sanitizeName(newName) ?: return@withContext null
        val target = File(source.parentFile, safe)
        if (target.exists() && !target.equals(source)) return@withContext null
        if (source.renameTo(target)) {
            scan(listOf(source.absolutePath, target.absolutePath))
            target.absolutePath
        } else {
            null
        }
    }

    suspend fun delete(paths: List<String>): OperationResult = withContext(dispatchers.io) {
        var done = 0
        var failed = 0
        paths.forEach { path ->
            ensureActive()
            if (File(path).deleteRecursively()) done++ else failed++
        }
        scan(paths)
        OperationResult(done, failed, paths)
    }

    /**
     * Copies (or moves) [paths] into [destination]; a taken name gets " (1)". A folder is never copied into itself.
     * Moves on the same storage are a rename; across storages they are a copy then delete. [onProgress] gets 0..1.
     */
    suspend fun transfer(
        paths: List<String>,
        destination: String,
        move: Boolean,
        onProgress: (Float) -> Unit = {},
    ): OperationResult = withContext(dispatchers.io) {
        val target = File(destination)
        var done = 0
        var failed = 0
        val changed = mutableListOf<String>()
        paths.forEachIndexed { index, path ->
            ensureActive()
            val source = File(path)
            if (!source.exists() || FileRules.isSameOrInside(target.absolutePath, source.absolutePath)) {
                failed++
                return@forEachIndexed
            }
            val name = FileRules.uniqueName(source.name, source.isDirectory) { File(target, it).exists() }
            val out = File(target, name)
            val ok = try {
                if (move && source.renameTo(out)) {
                    true
                } else {
                    val copied = source.copyRecursively(out, overwrite = false)
                    copied && (!move || source.deleteRecursively())
                }
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (ok) {
                done++
                changed += out.absolutePath
                if (move) changed += source.absolutePath
            } else {
                failed++
            }
            onProgress((index + 1f) / paths.size)
        }
        scan(changed)
        OperationResult(done, failed, changed)
    }

    /** Tells MediaStore about changed files so galleries and music apps see them. */
    fun scan(paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching { MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null) }
    }

    /** The MediaStore content URI for a media file, for the player's queue; null when it is not indexed. */
    // Lint misses the close: every cursor here is closed by use {}.
    @SuppressLint("Recycle")
    suspend fun mediaUri(path: String, video: Boolean): Uri? = withContext(dispatchers.io) {
        val collection = if (video) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA} = ?",
                arrayOf(path),
                null,
            )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null }
        }.getOrNull()
    }

    private class Selection(val where: String, val args: Array<String>)

    private fun mediaType(type: Int) =
        Selection("${MediaStore.Files.FileColumns.MEDIA_TYPE} = ?", arrayOf(type.toString()))

    /** Android/data and Android/obb belong to other apps; the walk skips them. */
    private fun isAppPrivate(dir: File): Boolean =
        dir.absolutePath.endsWith("/Android/data") || dir.absolutePath.endsWith("/Android/obb")

    private fun selectionFor(category: FileCategory): Selection {
        return when (category) {
            FileCategory.IMAGES -> mediaType(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)
            FileCategory.VIDEOS -> mediaType(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
            FileCategory.AUDIO -> mediaType(MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO)
            FileCategory.DOCUMENTS -> extensions(FileRules.documentExtensions)
            FileCategory.APKS -> extensions(setOf("apk"))
            FileCategory.ARCHIVES -> extensions(FileRules.archiveExtensions)
            FileCategory.DOWNLOADS -> Selection("1 = 1", emptyArray())
        }
    }

    private fun extensions(exts: Set<String>): Selection {
        val name = MediaStore.MediaColumns.DISPLAY_NAME
        return Selection(exts.joinToString(" OR ") { "$name LIKE ?" }, exts.map { "%.$it" }.toTypedArray())
    }

    // Lint misses the close: every cursor here is closed by use {}.
    @SuppressLint("Recycle")
    private fun query(selection: Selection, limit: Int): List<FileItem> {
        val projection = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )
        val out = mutableListOf<FileItem>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                "(${selection.where}) AND ${MediaStore.MediaColumns.SIZE} > 0",
                selection.args,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val path = c.getString(0) ?: continue
                    val name = c.getString(1) ?: path.substringAfterLast('/')
                    out += FileItem(path, name, false, c.getLong(COL_SIZE), c.getLong(COL_DATE) * MS_PER_SECOND)
                }
            }
        }
        return out
    }

    private fun summary(selection: Selection): CategorySummary = runCatching {
        context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            arrayOf(MediaStore.MediaColumns.SIZE),
            "(${selection.where}) AND ${MediaStore.MediaColumns.SIZE} > 0",
            selection.args,
            null,
        )?.use { c ->
            var bytes = 0L
            while (c.moveToNext()) bytes += c.getLong(0)
            CategorySummary(c.count, bytes)
        }
    }.getOrNull() ?: CategorySummary(0, 0)

    private fun walk(
        root: File,
        limit: Int,
        includeDirs: Boolean = false,
        match: (File) -> Boolean,
    ): List<FileItem> {
        val out = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>().apply { add(root) }
        var visited = 0
        while (stack.isNotEmpty() && out.size < limit && visited < WALK_LIMIT) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                visited++
                if (child.name.startsWith('.')) continue
                if (child.isDirectory) {
                    if (!isAppPrivate(child)) stack.add(child)
                    if (includeDirs && match(child)) out += child.toItem(countChildren = false)
                } else if (match(child)) {
                    out += child.toItem(countChildren = false)
                }
                if (out.size >= limit) break
            }
        }
        return out.sortedByDescending { it.modifiedMillis }
    }

    private fun File.toItem(countChildren: Boolean): FileItem = FileItem(
        path = absolutePath,
        name = name,
        isDirectory = isDirectory,
        sizeBytes = if (isDirectory) 0 else length(),
        modifiedMillis = lastModified(),
        childCount = if (isDirectory && countChildren) list()?.size ?: 0 else -1,
    )

    companion object {
        private const val CATEGORY_LIMIT = 2_000
        private const val RECENT_LIMIT = 300
        private const val SEARCH_LIMIT = 500
        private const val WALK_LIMIT = 20_000
        private const val RECENT_DAYS = 30
        private const val SECONDS_PER_DAY = 86_400L
        private const val MS_PER_SECOND = 1000L
        private const val COL_SIZE = 2
        private const val COL_DATE = 3
    }
}
