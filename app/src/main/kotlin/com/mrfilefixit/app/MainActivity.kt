package com.mrfilefixit.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mrfilefixit.app.locale.AppLocale
import com.mrfilefixit.app.navigation.MffApp
import com.mrfilefixit.app.recent.LocalRecentServices
import com.mrfilefixit.app.support.LaunchSponsorCredit
import com.mrfilefixit.app.theme.ThemeBoot
import com.mrfilefixit.app.viewer.OpenRequest
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.files.manager.MediaIndex
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject
    lateinit var mediaIndex: MediaIndex

    /** A file the viewer handed over for Image tools or PDF tools; cleared once the shell has opened it. */
    private val openRequest = MutableStateFlow<OpenRequest?>(null)

    /** Phones before Android 13 have no per-app language: apply the one chosen in the app. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch screen shows the app logo (Theme.MrFileFixit.Starting), then hands over to Theme.MrFileFixit.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openRequest.value = OpenRequest.from(intent)
        // The theme shown last time (Light on a fresh install) until the saved settings are read, so the first frame
        // is already in the right theme and nothing flashes.
        val bootTheme = ThemeBoot.read(this)
        ThemeBoot.paintWindow(this, bootTheme)
        enableEdgeToEdge()
        // After Home's first frames: read the video and music library ahead, so the players open instantly.
        lifecycleScope.launch {
            delay(LIBRARY_WARM_DELAY_MS)
            mediaIndex.warm()
        }
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
            val loaded by viewModel.preferencesLoaded.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
            val themeMode = if (loaded) prefs.themeMode else bootTheme
            LaunchedEffect(loaded, themeMode) { if (loaded) ThemeBoot.remember(applicationContext, themeMode) }
            MffTheme(themeMode = themeMode, dynamicColor = prefs.dynamicColor) {
                val showWalkthrough by viewModel.showWalkthrough.collectAsStateWithLifecycle()
                val ratingPromptDue by viewModel.ratingPromptDue.collectAsStateWithLifecycle()
                val request by openRequest.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalRecentServices provides viewModel) {
                    MffApp(
                        firstRun = showWalkthrough,
                        onWalkthroughDone = viewModel::finishWalkthrough,
                        ratingPromptDue = ratingPromptDue,
                        onRatingAnswered = viewModel::ratingPromptAnswered,
                        openRequest = request,
                        onOpenRequestHandled = { openRequest.value = null },
                    )
                    // Sponsor launch credit slot: draws nothing while Sponsorship.launchSponsor is null.
                    LaunchSponsorCredit()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        OpenRequest.from(intent)?.let { openRequest.value = it }
    }

    private companion object {
        const val LIBRARY_WARM_DELAY_MS = 800L
    }
}
