package com.mrfilefixit.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrfilefixit.app.di.InstallState
import com.mrfilefixit.app.recent.RecentServices
import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.SaveNotifier
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.prefs.UserPreferences
import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import com.mrfilefixit.core.domain.recent.RecentEntry
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentFeatureTracker
import com.mrfilefixit.core.domain.recent.RecentFile
import com.mrfilefixit.core.domain.recent.RecentRepository
import com.mrfilefixit.core.domain.result.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    installState: InstallState,
    private val recentRepository: RecentRepository,
    private val tracker: RecentFeatureTracker,
    notifier: SaveNotifier,
) : ViewModel(), RecentServices {
    override val recent: StateFlow<List<RecentEntry>> = recentRepository.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    override val saved: Flow<SavedLocation> = notifier.saved

    override fun onFeatureShown(feature: RecentFeature?) {
        tracker.feature = feature
    }

    override suspend fun open(id: String): AppResult<RecentFile> = recentRepository.open(id)

    override suspend fun saveCopy(id: String, destination: DestinationUri): AppResult<SavedLocation> =
        recentRepository.saveCopy(id, destination)

    override fun remove(id: String) {
        viewModelScope.launch { recentRepository.remove(id) }
    }

    override fun clear() {
        viewModelScope.launch { recentRepository.clear() }
    }

    val preferences: StateFlow<UserPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UserPreferences())

    /** False until the saved settings have been read once; until then the theme comes from ThemeBoot. */
    val preferencesLoaded: StateFlow<Boolean> = repository.preferences
        .map { true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    /** False until the settings are read, so the walkthrough never flashes for someone who has seen it. */
    val showWalkthrough: StateFlow<Boolean> = repository.preferences
        .map { !it.walkthroughSeen && installState.isNewInstall }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val ratingPromptDue: StateFlow<Boolean> = repository.preferences
        .map { it.rating.isPromptDue }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun finishWalkthrough() {
        viewModelScope.launch { repository.setWalkthroughSeen() }
    }

    /** [openedStore] is true when the user went on to the rating page, so they are not asked again. */
    fun ratingPromptAnswered(openedStore: Boolean) {
        viewModelScope.launch { repository.ratingPromptAnswered(finished = openedStore) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
