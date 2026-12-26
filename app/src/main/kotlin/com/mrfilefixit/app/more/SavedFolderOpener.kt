package com.mrfilefixit.app.more

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.mrfilefixit.core.domain.file.APP_SAVE_FOLDER_NAME
import java.io.File
import timber.log.Timber

/**
 * Opens the folder that Save writes to (Download/Mr File Fixit, the same RELATIVE_PATH MediaStoreAppFolder uses) in a
 * file manager, without any storage permission.
 *
 * Android has no single "show this folder" intent that every phone honours, so it tries, in order:
 *  1. ACTION_VIEW on the external-storage document URI with the directory MIME type (Files / DocumentsUI on Pixel,
 *     Android One and most AOSP-based phones open the folder itself);
 *  2. the same URI typed "resource/folder", which several OEM file managers register for instead;
 *  3. the system Downloads view (DownloadManager.ACTION_VIEW_DOWNLOADS), one tap away from the folder.
 * Every launch is wrapped in try/catch rather than checked with resolveActivity(), because package visibility on
 * Android 11+ can hide a handler that does exist. If all three are refused it returns false and the caller shows the
 * path so it can be copied.
 */
internal object SavedFolderOpener {

    /** "Download/Mr File Fixit": the folder as people see it, and as the More screen shows it. */
    val FOLDER_LABEL = "${Environment.DIRECTORY_DOWNLOADS}/$APP_SAVE_FOLDER_NAME"

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val OEM_FOLDER_MIME = "resource/folder"

    /** content://com.android.externalstorage.documents/document/primary%3ADownload%2FMr%20File%20Fixit */
    fun folderDocumentUri(): Uri =
        DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:$FOLDER_LABEL")

    /**
     * Makes sure the folder is there before a file manager is asked to show it; MediaStore only creates it with the
     * first save. Android 11+ lets any app create folders inside Download without a permission. On Android 10 that
     * needs legacy storage, which the app does not use, so there it is left to MediaStore (the Downloads fallback still
     * works). Blocking file I/O: call off the main thread.
     */
    fun ensureFolderExists() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            @Suppress("DEPRECATION") // The public Download path is the only way to reach it as a File; no permission.
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val folder = File(downloads, APP_SAVE_FOLDER_NAME)
            if (!folder.isDirectory) folder.mkdirs()
        } catch (e: SecurityException) {
            Timber.w(e, "Could not create the saved files folder")
        }
    }

    /** Opens the folder (or the nearest thing the phone allows). False when no app accepted any of the intents. */
    fun open(context: Context): Boolean {
        val uri = folderDocumentUri()
        return tryStart(context, viewIntent(uri, DocumentsContract.Document.MIME_TYPE_DIR)) ||
            tryStart(context, viewIntent(uri, OEM_FOLDER_MIME)) ||
            tryStart(context, Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun viewIntent(uri: Uri, mimeType: String): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
