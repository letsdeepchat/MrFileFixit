package com.mrfilefixit.app.rating

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import com.mrfilefixit.app.R

/**
 * Opens this app's Google Play page, where people rate it or contact the developer: in the Play app when there is
 * one, otherwise in the browser. The app itself still never uses the network. Returns whether a page opened.
 */
internal fun Context.openPlayListing(): Boolean {
    val inPlayApp = Intent(Intent.ACTION_VIEW, "market://details?id=$PLAY_ID".toUri()).setPackage(PLAY_STORE)
    val inBrowser = Intent(Intent.ACTION_VIEW, PLAY_PAGE.toUri())
    val opened = tryStart(inPlayApp) || tryStart(inBrowser)
    if (!opened) Toast.makeText(this, R.string.play_unavailable, Toast.LENGTH_LONG).show()
    return opened
}

private fun Context.tryStart(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** Not BuildConfig.APPLICATION_ID: debug builds have a suffix that Play does not know. */
private const val PLAY_ID = "com.mrfilefixit.app"

/** The public page, for the browser and for "Share the app". */
internal const val PLAY_PAGE = "https://play.google.com/store/apps/details?id=$PLAY_ID"
private const val PLAY_STORE = "com.android.vending"
