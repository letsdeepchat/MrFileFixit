package com.mrfilefixit.app.theme

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import com.mrfilefixit.core.domain.prefs.DEFAULT_THEME_MODE
import com.mrfilefixit.core.domain.prefs.ThemeMode

/**
 * The theme known before the first frame. The saved choice lives in DataStore, which is read asynchronously, so the
 * first frame would otherwise be drawn with a guess and could flash. This mirror is a tiny SharedPreferences value
 * read synchronously in onCreate, the same way the app language is.
 *
 * On Android 12+ the choice is also handed to the system ([UiModeManager.setApplicationNightMode]), which then draws
 * the launch window (splash) in the right theme too. The activity handles `uiMode` changes itself, so this never
 * recreates it.
 */
internal object ThemeBoot {
    private const val PREFS = "theme_boot"
    private const val KEY_MODE = "mode"

    /** The last theme the app showed; Light on a fresh install. */
    fun read(context: Context): ThemeMode = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_MODE, null)
        ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
        ?: DEFAULT_THEME_MODE

    /** Paints the window in [mode]'s background before Compose draws, so no other colour shows in between. */
    fun paintWindow(activity: Activity, mode: ThemeMode) {
        val night = when (mode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> return
        }
        activity.window.setBackgroundDrawable((if (night) DARK_WINDOW else LIGHT_WINDOW).toDrawable())
    }

    /** Remembers [mode] for the next start and tells the system, when it changed. */
    fun remember(context: Context, mode: ThemeMode) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_MODE, null) == mode.name) return
        prefs.edit { putString(KEY_MODE, mode.name) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                when (mode) {
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                },
            )
        }
    }

    /** Same values as res/values(-night)/colors.xml window_background and the Compose page colours. */
    private const val LIGHT_WINDOW = 0xFFF7F9FC.toInt()
    private const val DARK_WINDOW = 0xFF121212.toInt()
}
