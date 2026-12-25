package com.mrfilefixit.core.domain.prefs

import kotlinx.coroutines.flow.Flow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** First launch, and anyone who never chose a theme, gets the light theme. */
val DEFAULT_THEME_MODE = ThemeMode.LIGHT

/** Non-sensitive app settings. Passwords and file data are never stored. */
data class UserPreferences(
    /** Light until the user picks another theme; an explicit choice (also System) is kept across restarts. */
    val themeMode: ThemeMode = DEFAULT_THEME_MODE,
    /** Off by default so buttons keep the brand blue; "Use wallpaper colours" turns it on. */
    val dynamicColor: Boolean = false,
    /** EXIF is stripped on export unless the user turns this on (location is always removed). */
    val keepMetadata: Boolean = false,
    /** The exam disclaimer was acknowledged at least once. It is still shown on every exam screen. */
    val examDisclaimerAcknowledged: Boolean = false,
    /** The first-time walkthrough was finished or skipped. */
    val walkthroughSeen: Boolean = false,
    val rating: RatingState = RatingState(),
)

interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setDynamicColor(enabled: Boolean)

    suspend fun setKeepMetadata(enabled: Boolean)

    suspend fun acknowledgeExamDisclaimer()

    suspend fun setWalkthroughSeen()

    /** One more result was saved or shared. Only the number is kept, never anything about the file. */
    suspend fun countDelivery()

    /** The rating prompt was answered. [finished] means it must never come back. */
    suspend fun ratingPromptAnswered(finished: Boolean)
}
