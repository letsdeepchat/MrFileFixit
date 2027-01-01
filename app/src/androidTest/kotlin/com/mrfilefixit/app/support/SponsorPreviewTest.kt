package com.mrfilefixit.app.support

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.support.Sponsor
import com.mrfilefixit.core.domain.support.Sponsorship
import com.mrfilefixit.core.ui.theme.MffTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Become a Sponsor's "Preview sponsor experience" demo and the launch sponsor slot. */
@RunWith(AndroidJUnit4::class)
class SponsorPreviewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = rule.activity.getString(id)

    @Test
    fun becomeASponsorOffersThePreview() {
        rule.setContent { MffTheme { SponsorScreen(onBack = {}) } }
        rule.onNodeWithTag("sponsor_preview_button").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.sponsor_preview_button)).assertIsDisplayed()
    }

    @Test
    fun theDemoShowsTheAppAndTheSampleSponsorAndCloses() {
        var closed = 0
        rule.setContent {
            MffTheme {
                SponsorSplash(
                    credit = SponsorCredit(Sponsorship.DEMO_SPONSOR_NAME),
                    onClose = { closed++ },
                    demo = true,
                )
            }
        }
        rule.onNodeWithText("Lokira Labs").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.sponsors_featured)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.app_name)).assertIsDisplayed()
        rule.onNodeWithTag("sponsor_preview_badge").assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.sponsor_preview_close)).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun theDemoReturnsByItself() {
        var timedOut = 0
        rule.setContent {
            MffTheme {
                SponsorSplash(
                    credit = SponsorCredit(Sponsorship.DEMO_SPONSOR_NAME),
                    onClose = {},
                    demo = true,
                    autoReturnMillis = 1_000,
                    onTimeout = { timedOut++ },
                )
            }
        }
        rule.mainClock.advanceTimeBy(RETURN_WAIT)
        rule.waitForIdle()
        assertEquals(1, timedOut)
    }

    @Test
    fun theRealLaunchScreenHasNoSponsor() {
        rule.setContent { MffTheme { LaunchSponsorCredit() } }
        rule.onNodeWithTag("launch_sponsor").assertDoesNotExist()
    }

    @Test
    fun aLaunchSponsorWouldBeCreditedLikeTheDemo() {
        rule.mainClock.autoAdvance = false
        rule.setContent { MffTheme { LaunchSponsorCredit(Sponsor("Acme", "featured")) } }
        rule.mainClock.advanceTimeBy(SHORT)
        rule.onNodeWithText("Acme").assertExists()
    }

    private companion object {
        const val RETURN_WAIT = 2_000L
        const val SHORT = 800L
    }
}
