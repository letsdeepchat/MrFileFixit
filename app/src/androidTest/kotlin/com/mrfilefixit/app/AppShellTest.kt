package com.mrfilefixit.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mrfilefixit.app.help.HelpScreen
import com.mrfilefixit.app.navigation.MffApp
import com.mrfilefixit.core.ui.theme.MffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The walkthrough, the exit question, the rating prompt and Help, from the tester report of December 2026. */
@RunWith(AndroidJUnit4::class)
class AppShellTest {
    @get:Rule
    val rule = createAndroidComposeRule<HiltTestActivity>()

    private var firstRun by mutableStateOf(false)
    private var ratingDue by mutableStateOf(false)
    private val ratingAnswers = mutableListOf<Boolean>()

    private fun launch() = rule.setContent {
        MffTheme {
            MffApp(
                firstRun = firstRun,
                onWalkthroughDone = { firstRun = false },
                ratingPromptDue = ratingDue,
                onRatingAnswered = {
                    ratingAnswers += it
                    ratingDue = false
                },
            )
        }
    }

    private fun pressBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun text(id: Int) = rule.activity.getString(id)

    @Test
    fun backOnHomeAsksBeforeLeavingAndNoStays() {
        launch()
        pressBack()
        rule.onNodeWithTag("exit_dialog").assertIsDisplayed()
        rule.onNodeWithTag("exit_no").performClick()
        rule.onNodeWithTag("exit_dialog").assertDoesNotExist()
        rule.onNodeWithTag("home").assertIsDisplayed()
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun walkthroughCanBeSkipped() {
        firstRun = true
        launch()
        rule.onNodeWithTag("walkthrough_skip").performClick()
        rule.onNodeWithTag("walkthrough").assertDoesNotExist()
        rule.onNodeWithTag("home").assertIsDisplayed()
    }

    @Test
    fun walkthroughStepsForwardAndBackWithoutAskingToExit() {
        firstRun = true
        launch()
        rule.onNodeWithTag("walkthrough_next").performClick()
        rule.onNodeWithText(text(R.string.walkthrough_photos_title)).assertIsDisplayed()
        pressBack()
        rule.onNodeWithText(text(R.string.walkthrough_welcome_title)).assertIsDisplayed()
        // Seven steps: the button walks through all of them, and Back on screen returns one step.
        rule.onNodeWithTag("walkthrough_next").performClick()
        rule.onNodeWithTag("walkthrough_back").performClick()
        rule.onNodeWithText(text(R.string.walkthrough_welcome_title)).assertIsDisplayed()
        repeat(WALKTHROUGH_STEPS - 1) { rule.onNodeWithTag("walkthrough_next").performClick() }
        rule.onNodeWithText(text(R.string.walkthrough_sponsor_title)).assertIsDisplayed()
        rule.onNodeWithTag("walkthrough_next").performClick()
        rule.onNodeWithTag("walkthrough").assertDoesNotExist()
        rule.onNodeWithTag("exit_dialog").assertDoesNotExist()
    }

    @Test
    fun ratingPromptWaitsForTheWalkthroughAndCanBeDeclined() {
        firstRun = true
        ratingDue = true
        launch()
        rule.onNodeWithTag("rating_dialog").assertDoesNotExist()
        rule.onNodeWithTag("walkthrough_skip").performClick()
        rule.onNodeWithTag("rating_not_now").performClick()
        rule.onNodeWithTag("rating_dialog").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(false), ratingAnswers) }
    }

    @Test
    fun examFormsNeverOpenWithTheSearchFieldFocused() {
        launch()
        // The second visit is the one that used to open the keyboard: the exam list is already loaded by then.
        repeat(2) {
            rule.onNodeWithTag("home_grid").performScrollToNode(hasTestTag("home_exam"))
            rule.onNodeWithTag("home_exam").performClick()
            rule.waitUntil(LOAD_MS) { rule.onAllNodesWithTag("exam_search").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            rule.onNodeWithTag("exam_search").assertIsNotFocused()
            pressBack()
            rule.onNodeWithTag("home").assertIsDisplayed()
        }
    }

    @Test
    fun helpAnswersOpenAndCloseOnTap() {
        rule.setContent { MffTheme { HelpScreen(onBack = {}, onShowWalkthrough = {}) } }
        val answer = text(R.string.faq_scan_a)
        rule.onNodeWithText(answer).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.faq_scan_q)).performScrollTo().performClick()
        rule.onNodeWithText(answer, substring = true).assertExists()
        rule.onNodeWithText(text(R.string.faq_scan_q), substring = true).performClick()
        rule.onNodeWithText(answer).assertDoesNotExist()
    }
}

private const val WALKTHROUGH_STEPS = 7
private const val LOAD_MS = 10_000L
