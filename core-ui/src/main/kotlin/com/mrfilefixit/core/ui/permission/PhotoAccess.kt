package com.mrfilefixit.core.ui.permission

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * First-pick fix: on Android 14+ "Select photos" in that dialog opens Android's own photo selection screen, which
 * looks just like the gallery. The user picks the photo they want there and taps Done, and used to land back in
 * the tool with nothing loaded (a second, empty picker followed, or nothing at all), which looked like the app had
 * reverted. Only the very first pick after install went through the dialog, so every later pick worked. Now, when
 * the dialog ends in limited access and [onSelected] is given, the photos the user just selected (the only ones
 * the app can see) are handed straight to the tool, newest first and at most [maxItems]; no second picker opens.
 * With full access, "Don't allow", or nothing readable, the picker opens as before. The MediaStore query runs off
 * the main thread; any failure to read it falls back to the picker, never to an empty tool.
 *
 * Once the user has answered with limited or full access the dialog is not shown again; after "Don't allow"
 * Android itself stops asking after the second time, so the user is never sent to Settings to pick a photo.
 */
@Composable
fun rememberPhotoAccess(
    onSelected: ((List<Uri>) -> Unit)? = null,
    maxItems: Int = 1,
    open: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val proceed by rememberUpdatedState(open)
    val handOff by rememberUpdatedState(onSelected)
    val limit by rememberUpdatedState(maxItems)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val deliver = handOff
        if (deliver == null || photoAccess(context) != PhotoAccess.LIMITED) {
            proceed()
        } else {
            scope.launch {
                val selected = withContext(Dispatchers.IO) { userSelectedPhotos(context, limit) }
                if (selected.isEmpty()) proceed() else deliver(selected)
            }
        }
    }
    return {
        if (photoAccess(context) == PhotoAccess.NONE) request.launch(photoPermissions()) else proceed()
    }
}

/**
 * The photos the app can see with limited access, newest first, at most [maxItems]: right after the permission
 * dialog these are exactly the ones the user selected on Android's selection screen. Empty when nothing can be read.
 */
internal fun userSelectedPhotos(context: Context, maxItems: Int): List<Uri> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || maxItems <= 0) return emptyList()
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val args = Bundle().apply {
        putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_ADDED))
        putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        putInt(ContentResolver.QUERY_ARG_LIMIT, maxItems)
    }
    return try {
        context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), args, null)?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            buildList {
                while (cursor.moveToNext() && size < maxItems) {
                    add(ContentUris.withAppendedId(collection, cursor.getLong(id)))
                }
            }
        }.orEmpty()
    } catch (_: SecurityException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}
