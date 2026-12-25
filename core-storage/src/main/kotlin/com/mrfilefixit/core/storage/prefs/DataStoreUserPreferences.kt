package com.mrfilefixit.core.storage.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mrfilefixit.core.domain.prefs.DEFAULT_THEME_MODE
import com.mrfilefixit.core.domain.prefs.RatingState
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.prefs.UserPreferences
import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Single DataStore file in app-private storage; excluded from backup by data_extraction_rules. */
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private object Keys {
    val THEME = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val KEEP_METADATA = booleanPreferencesKey("keep_metadata")
    val DISCLAIMER = booleanPreferencesKey("exam_disclaimer_ack")
    val WALKTHROUGH_SEEN = booleanPreferencesKey("walkthrough_seen")
    val DELIVERIES = intPreferencesKey("deliveries")
    val RATING_PROMPTS = intPreferencesKey("rating_prompts")
    val RATING_FINISHED = booleanPreferencesKey("rating_finished")
}

@Singleton
internal class DataStoreUserPreferences @Inject constructor(
    @ApplicationContext context: Context,
) : UserPreferencesRepository {
    private val store = context.settingsStore

    override val preferences: Flow<UserPreferences> = store.data.map { p ->
        UserPreferences(
            themeMode = p[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: DEFAULT_THEME_MODE,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            keepMetadata = p[Keys.KEEP_METADATA] ?: false,
            examDisclaimerAcknowledged = p[Keys.DISCLAIMER] ?: false,
            walkthroughSeen = p[Keys.WALKTHROUGH_SEEN] ?: false,
            rating = RatingState(
                deliveries = p[Keys.DELIVERIES] ?: 0,
                promptsAnswered = p[Keys.RATING_PROMPTS] ?: 0,
                finished = p[Keys.RATING_FINISHED] ?: false,
            ),
        )
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[Keys.THEME] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setKeepMetadata(enabled: Boolean) {
        store.edit { it[Keys.KEEP_METADATA] = enabled }
    }

    override suspend fun acknowledgeExamDisclaimer() {
        store.edit { it[Keys.DISCLAIMER] = true }
    }

    override suspend fun setWalkthroughSeen() {
        store.edit { it[Keys.WALKTHROUGH_SEEN] = true }
    }

    override suspend fun countDelivery() {
        try {
            store.edit { it[Keys.DELIVERIES] = (it[Keys.DELIVERIES] ?: 0) + 1 }
        } catch (_: IOException) {
            // The user's file is already saved; a full disk must not turn that into an error over a counter.
        }
    }

    override suspend fun ratingPromptAnswered(finished: Boolean) {
        store.edit {
            it[Keys.RATING_PROMPTS] = (it[Keys.RATING_PROMPTS] ?: 0) + 1
            if (finished) it[Keys.RATING_FINISHED] = true
        }
    }
}
