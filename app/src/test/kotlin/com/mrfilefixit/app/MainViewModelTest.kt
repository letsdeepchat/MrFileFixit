package com.mrfilefixit.app

import app.cash.turbine.test
import com.mrfilefixit.app.di.InstallState
import com.mrfilefixit.core.domain.file.SaveNotifier
import com.mrfilefixit.core.domain.prefs.RatingState
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.prefs.UserPreferences
import com.mrfilefixit.core.domain.prefs.UserPreferencesRepository
import com.mrfilefixit.core.domain.recent.RecentFeatureTracker
import com.mrfilefixit.core.domain.recent.RecentRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val preferences = Preferences()

    private val recent = mockk<RecentRepository>(relaxed = true) {
        every { entries } returns flowOf(emptyList())
    }

    private fun viewModel(isNewInstall: Boolean) =
        MainViewModel(preferences, InstallState(isNewInstall), recent, RecentFeatureTracker(), SaveNotifier())

    @BeforeEach
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the walkthrough shows on a new install until it is finished or skipped`() = runTest {
        val viewModel = viewModel(isNewInstall = true)
        viewModel.showWalkthrough.test {
            assertFalse(awaitItem()) // Settings not read yet.
            assertTrue(awaitItem())
            viewModel.finishWalkthrough()
            assertFalse(awaitItem())
        }
    }

    @Test
    fun `people who update an app they already use do not get the walkthrough`() = runTest {
        val viewModel = viewModel(isNewInstall = false)
        viewModel.showWalkthrough.test {
            assertFalse(awaitItem())
            testScheduler.advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `answering the rating prompt puts it away`() = runTest {
        preferences.state.update { it.copy(rating = RatingState(deliveries = 3)) }
        val viewModel = viewModel(isNewInstall = false)
        viewModel.ratingPromptDue.test {
            assertFalse(awaitItem())
            assertTrue(awaitItem())
            viewModel.ratingPromptAnswered(openedStore = false)
            assertFalse(awaitItem())
        }
        assertFalse(preferences.state.value.rating.finished)
    }

    private class Preferences : UserPreferencesRepository {
        val state = MutableStateFlow(UserPreferences())
        override val preferences = state

        override suspend fun setThemeMode(mode: ThemeMode) = state.update { it.copy(themeMode = mode) }

        override suspend fun setDynamicColor(enabled: Boolean) = state.update { it.copy(dynamicColor = enabled) }

        override suspend fun setKeepMetadata(enabled: Boolean) = state.update { it.copy(keepMetadata = enabled) }

        override suspend fun acknowledgeExamDisclaimer() = state.update { it.copy(examDisclaimerAcknowledged = true) }

        override suspend fun setWalkthroughSeen() = state.update { it.copy(walkthroughSeen = true) }

        override suspend fun countDelivery() =
            state.update { it.copy(rating = it.rating.copy(deliveries = it.rating.deliveries + 1)) }

        override suspend fun ratingPromptAnswered(finished: Boolean) = state.update {
            it.copy(rating = it.rating.copy(promptsAnswered = it.rating.promptsAnswered + 1, finished = finished))
        }
    }
}
