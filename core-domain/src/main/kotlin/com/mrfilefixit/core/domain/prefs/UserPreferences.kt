package com.mrfilefixit.core.domain.prefs

import kotlinx.coroutines.flow.Flow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Non-sensitive app settings. Passwords and file data are never stored. */
data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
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
