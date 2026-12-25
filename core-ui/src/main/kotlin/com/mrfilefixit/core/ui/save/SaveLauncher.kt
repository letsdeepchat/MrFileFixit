package com.mrfilefixit.core.ui.save

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.net.toUri
import com.mrfilefixit.core.domain.file.AppFolder

/** What a Save button calls: [launch] with the suggested file name. */
@Stable
fun interface SaveLauncher {
    fun launch(suggestedName: String)
}

/**
 * The Save action of every tool. On Android 10+ the file goes straight into the app's own "Mr File Fixit" folder
 * (Download/Mr File Fixit), created on first use, without any dialog or storage permission: [onDestination] receives
 * the app-folder destination ([AppFolder.destination]), which the screen hands to its view model's save exactly like
 * a "Save as" URI, and the shell then confirms "Saved to Mr File Fixit". Older Android versions would need a storage
 * permission for that, so there the system "Save as" dialog opens as before and [onDestination] gets the picked URI
 * (or null when the user backs out).
 */
@Composable
fun rememberSaveLauncher(mimeType: String, onDestination: (Uri?) -> Unit): SaveLauncher {
    val callback by rememberUpdatedState(onDestination)
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { callback(it) }
    return remember(saveAs) {
        SaveLauncher { name ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                callback(AppFolder.destination(name).value.toUri())
            } else {
                saveAs.launch(name)
            }
        }
    }
}
