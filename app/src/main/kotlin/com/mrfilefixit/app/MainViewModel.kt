package com.mrfilefixit.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrfilefixit.app.di.InstallState
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.prefs.UserPreferences
import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    installState: InstallState,
) : ViewModel() {
    val preferences: StateFlow<UserPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UserPreferences())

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
