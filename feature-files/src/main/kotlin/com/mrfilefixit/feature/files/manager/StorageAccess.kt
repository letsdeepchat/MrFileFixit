package com.mrfilefixit.feature.files.manager

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

/**
 * Storage access for the File Manager. A file manager has to see every folder, so it asks for "All files access"
 * (MANAGE_EXTERNAL_STORAGE) on Android 11 and later, which the user grants on a system settings page, and for the
 * classic storage permission on Android 8 to 10. Nothing else in the app uses this access: every other tool still
 * works through the system pickers. Android never lets any app into Android/data or Android/obb.
 */
object StorageAccess {
    fun granted(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** True when access is granted on a settings page (Android 11+) rather than with a permission dialog. */
    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.R)
    val usesSettingsPage: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** The settings page where the user turns on "Allow access to manage all files" for this app. */
    fun settingsIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${context.packageName}".toUri())
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
        }

    /** Fallback when a phone has no per-app page: the list of apps with all-files access. */
    fun settingsListIntent(): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    } else {
        null
    }

    /** Runtime permissions to ask for on Android 8 to 10. */
    val legacyPermissions =
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
}
