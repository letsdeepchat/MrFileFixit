package com.mrfilefixit.app.more

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.mrfilefixit.app.viewer.ViewerActivity

/**
 * The in-app doors to the "Open with" viewer and player. Until 1.4.0 they could only be reached from another app
 * (Files, WhatsApp, Downloads), so people never found them. The system file picker hands back a read grant for the
 * one chosen file; [ViewerActivity] then routes it exactly as it does an "Open with" intent: videos and music to the
 * player, ZIPs to ZIP tools, everything else to the viewer. No storage permission is needed.
 */
internal object OpenFileTypes {
    val MEDIA = arrayOf("video/*", "audio/*")

    val DOCUMENTS = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/plain",
        "image/*",
        "application/zip",
        "application/x-zip-compressed",
    )
}

/** Returns an action that shows the system picker for [mimeTypes] and opens the chosen file in the viewer/player. */
@Composable
internal fun rememberOpenFileAction(mimeTypes: Array<String>): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) context.openInViewer(uri)
    }
    return {
        try {
            launcher.launch(mimeTypes)
        } catch (_: ActivityNotFoundException) {
            // No document picker on this phone (some stripped-down builds): nothing to open.
        }
    }
}

private fun Context.openInViewer(uri: Uri) {
    val mime = contentResolver.getType(uri)
    startActivity(
        Intent(this, ViewerActivity::class.java)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
}
