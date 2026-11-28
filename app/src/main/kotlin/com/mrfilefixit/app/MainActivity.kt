package com.mrfilefixit.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.app.locale.AppLocale
import com.mrfilefixit.app.navigation.MffApp
import com.mrfilefixit.core.ui.permission.FileAccessConsent
import com.mrfilefixit.core.ui.permission.LocalFileAccessConsent
import com.mrfilefixit.core.ui.theme.MffTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    /** Phones before Android 13 have no per-app language: apply the one chosen in the app. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
            val consent = remember(prefs.fileAccessAllowed) {
                FileAccessConsent(prefs.fileAccessAllowed) { viewModel.setFileAccessAllowed(true) }
            }
            MffTheme(themeMode = prefs.themeMode, dynamicColor = prefs.dynamicColor) {
                CompositionLocalProvider(LocalFileAccessConsent provides consent) {
                    MffApp()
                }
            }
        }
    }
}
