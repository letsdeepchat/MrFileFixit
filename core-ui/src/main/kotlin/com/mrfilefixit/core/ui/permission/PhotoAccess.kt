package com.mrfilefixit.core.ui.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** How much of the photo library the user has allowed, as Android shows it in App info. */
enum class PhotoAccess {
    /** "Allow all" (Android 13+) or storage access (Android 12 and older). */
    FULL,

    /** "Allow limited access": only the photos the user selected (Android 14+). */
    LIMITED,

    /** Not asked yet, or "Don't allow". */
    NONE,
}

/** The runtime permissions behind photo access on this Android version. */
fun photoPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Reads the current photo access from the granted permissions. */
fun photoAccess(context: Context): PhotoAccess {
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_MEDIA_IMAGES) ->
            PhotoAccess.FULL
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> PhotoAccess.LIMITED
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && granted(Manifest.permission.READ_EXTERNAL_STORAGE) ->
            PhotoAccess.FULL
        else -> PhotoAccess.NONE
    }
}

/**
 * Wraps [open], which launches the photo picker, so that the first time the user picks photos Android's own
 * permission dialog asks for photo access: on Android 14+ "Allow limited access" or "Allow all", on Android 13
 * "Allow", on older versions storage access. The choice then shows, and can be changed, in App info > Permissions.
 *
 * The picker opens after the dialog whatever the answer, because the Photo Picker always hands over only the photos
 * the user taps; "Don't allow" just means the app gets nothing beyond them. Once the user has answered with limited
 * or full access the dialog is not shown again; after "Don't allow" Android itself stops asking after the second
 * time, so the user is never sent to Settings to pick a photo.
 */
@Composable
fun rememberPhotoAccess(open: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val proceed by rememberUpdatedState(open)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        proceed()
    }
    return {
        if (photoAccess(context) == PhotoAccess.NONE) request.launch(photoPermissions()) else proceed()
    }
}
