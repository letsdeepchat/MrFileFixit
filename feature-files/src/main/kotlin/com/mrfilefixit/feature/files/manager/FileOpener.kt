package com.mrfilefixit.feature.files.manager

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.mrfilefixit.core.domain.viewer.ViewableKind
import com.mrfilefixit.feature.files.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The File Manager's own FileProvider, separate from the job-output one, so each keeps its own narrow paths. */
class ManagerFileProvider : FileProvider(R.xml.manager_file_paths)

/**
 * Opens and shares files from the File Manager. Files the app can show (PDF, Office, text, images, ZIP, video and
 * music) open in its own viewer and player; anything else goes to the system's "Open with" list. Each file is handed
 * over as a content URI with a one-off read grant, never as a file path.
 */
object FileOpener {
    fun uriFor(context: Context, path: String): Uri? = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.manager", File(path))
    }.getOrNull()

    /** Returns false when nothing on the phone can open the file. */
    fun open(context: Context, item: FileItem): Boolean {
        val uri = uriFor(context, item.path) ?: return false
        val mime = FileRules.mimeOf(item.name)
        val ownViewer = ViewableKind.detect(mime, item.name) != null
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (ownViewer) intent.setPackage(context.packageName)
        return try {
            context.startActivity(
                if (ownViewer) intent else Intent.createChooser(intent, context.getString(R.string.files_open_with)),
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Plays [item] with the other songs or videos of its list as the queue. */
    suspend fun playFiles(context: Context, list: List<FileItem>, item: FileItem): Boolean {
        val start = list.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        // Building a content URI reads the disk, so only the files that go into the queue, off the main thread.
        val uris = withContext(Dispatchers.IO) { queue(list, start).mapNotNull { uriFor(context, it.path) } }
        return startPlayer(context, uris, FileRules.mimeOf(item.name))
    }

    /** Plays [uris] in order in the app's player, starting at [start] and going round to the ones before it. */
    fun play(context: Context, uris: List<Uri>, start: Int, mime: String): Boolean =
        startPlayer(context, queue(uris, start), mime)

    private fun <T> queue(list: List<T>, start: Int): List<T> = (list.drop(start) + list.take(start)).take(MAX_QUEUE)

    private fun startPlayer(context: Context, uris: List<Uri>, mime: String): Boolean {
        val first = uris.firstOrNull() ?: return false
        val intent = playerIntent(context, first, mime)
        if (uris.size > 1) {
            val clip = ClipData.newRawUri(null, first)
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
        }
        return start(context, intent)
    }

    /** Opens the trim editor for one song or video. */
    fun trim(context: Context, uri: Uri, mime: String): Boolean =
        start(context, playerIntent(context, uri, mime).putExtra(EXTRA_TRIM, true))

    fun trim(context: Context, item: FileItem): Boolean {
        val uri = uriFor(context, item.path) ?: return false
        return trim(context, uri, FileRules.mimeOf(item.name))
    }

    private fun playerIntent(context: Context, uri: Uri, mime: String) = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mime)
        .setPackage(context.packageName)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    fun share(context: Context, items: List<FileItem>): Boolean {
        val files = items.filterNot { it.isDirectory }
        val uris = files.mapNotNull { uriFor(context, it.path) }
        if (uris.isEmpty()) return false
        val mimes = files.map { FileRules.mimeOf(it.name) }.distinct()
        val type = mimes.singleOrNull() ?: mimes.map { it.substringBefore('/') }.distinct().singleOrNull()
            ?.let { "$it/*" } ?: "*/*"
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        return try {
            context.startActivity(Intent.createChooser(send, context.getString(R.string.files_share)))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private const val MAX_QUEUE = 500

    /** Read by the player (feature-player): start in the trim editor instead of playing. */
    private const val EXTRA_TRIM = "com.mrfilefixit.extra.TRIM"
}
