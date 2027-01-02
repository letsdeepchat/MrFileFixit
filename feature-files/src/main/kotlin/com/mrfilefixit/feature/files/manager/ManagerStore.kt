package com.mrfilefixit.feature.files.manager

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.managerStore: DataStore<Preferences> by preferencesDataStore(name = "file_manager")

/**
 * File Manager settings in DataStore: starred paths, sort order, hidden files, and the Safe Folder PIN as a salted
 * PBKDF2 hash (never the PIN itself). The app has backup turned off, so none of this leaves the phone.
 */
@Singleton
class ManagerStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val store get() = context.managerStore

    val starred: Flow<Set<String>> = store.data.map { it[STARRED].orEmpty() }

    suspend fun setStarred(paths: Collection<String>, starred: Boolean) {
        store.edit { prefs ->
            val now = prefs[STARRED].orEmpty()
            prefs[STARRED] = if (starred) now + paths else now - paths.toSet()
        }
    }

    /** Keeps stars on files that were renamed or moved. */
    suspend fun movedStar(from: String, to: String) {
        store.edit { prefs ->
            val now = prefs[STARRED].orEmpty()
            if (from in now) prefs[STARRED] = now - from + to
        }
    }

    val sort: Flow<SortOrder> = store.data.map { prefs ->
        SortOrder(
            field = SortField.entries.firstOrNull { it.name == prefs[SORT_FIELD] } ?: SortField.NAME,
            ascending = prefs[SORT_ASC] ?: true,
        )
    }

    suspend fun setSort(order: SortOrder) {
        store.edit {
            it[SORT_FIELD] = order.field.name
            it[SORT_ASC] = order.ascending
        }
    }

    val showHidden: Flow<Boolean> = store.data.map { it[SHOW_HIDDEN] ?: false }

    suspend fun setShowHidden(show: Boolean) {
        store.edit { it[SHOW_HIDDEN] = show }
    }

    suspend fun pinHash(): String? = store.data.first()[PIN_HASH]

    suspend fun setPinHash(hash: String) {
        store.edit { it[PIN_HASH] = hash }
    }

    suspend fun biometricEnabled(): Boolean = store.data.first()[BIOMETRIC] ?: false

    suspend fun setBiometric(enabled: Boolean) {
        store.edit { it[BIOMETRIC] = enabled }
    }

    private companion object {
        val STARRED = stringSetPreferencesKey("starred")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ASC = booleanPreferencesKey("sort_ascending")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val PIN_HASH = stringPreferencesKey("safe_pin")
        val BIOMETRIC = booleanPreferencesKey("safe_biometric")
    }
}
