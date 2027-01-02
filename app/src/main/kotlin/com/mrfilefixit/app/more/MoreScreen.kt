package com.mrfilefixit.app.more

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.app.BuildConfig
import com.mrfilefixit.app.MainViewModel
import com.mrfilefixit.app.R
import com.mrfilefixit.app.rating.PLAY_PAGE
import com.mrfilefixit.app.rating.openPlayListing
import com.mrfilefixit.app.recent.NavigationRow
import com.mrfilefixit.app.settings.LicencesDialog
import com.mrfilefixit.app.settings.openAppDetailsSettings
import com.mrfilefixit.app.support.SponsorPreviewOverlay
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.ui.components.ChoiceGrid
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The More tab: settings and app information only. Every tool is on Home (and the three core ones on their own tabs),
 * so nothing here repeats them. Sections: app settings and appearance, set as default app, support, app info.
 * Tapping "Saved files folder" opens Download/Mr File Fixit in a file manager ([SavedFolderOpener]); if the phone has
 * no app that takes it, a snackbar shows the path with a Copy action.
 */
@Suppress("LongParameterList")
@Composable
internal fun MoreScreen(
    onOpenSupport: (() -> Unit)?,
    onOpenSponsor: (() -> Unit)?,
    onOpenHelp: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val openSavedFolder = rememberSavedFolderAction()
    val context = LocalContext.current
    var previewing by rememberSaveable { mutableStateOf(false) }
    if (previewing) SponsorPreviewOverlay(onDismiss = { previewing = false })
    ToolScaffold(
        title = stringResource(R.string.more_title),
        modifier = Modifier.testTag("more"),
        snackbarHost = { SnackbarHost(openSavedFolder.snackbar) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            ) {
                SectionHeader(stringResource(R.string.more_appearance))
                ThemeChoice()
                NavigationRow(
                    icon = Icons.Filled.Settings,
                    title = stringResource(R.string.nav_settings),
                    body = stringResource(R.string.more_settings_body),
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("more_settings"),
                )
                val hasAppFolder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                NavigationRow(
                    icon = Icons.Filled.FolderOpen,
                    title = stringResource(R.string.more_folder_title),
                    body = if (hasAppFolder) {
                        stringResource(R.string.more_folder_body, SavedFolderOpener.FOLDER_LABEL)
                    } else {
                        stringResource(R.string.more_folder_body_legacy)
                    },
                    // Before Android 10 there is no fixed folder (Save asks each time), so there is nothing to open.
                    onClick = if (hasAppFolder) openSavedFolder.onClick else null,
                    modifier = Modifier.testTag("more_folder"),
                )

                SectionHeader(stringResource(R.string.more_default_app), Modifier.padding(top = Dimens.SpaceM))
                NavigationRow(
                    icon = Icons.Filled.FileOpen,
                    title = stringResource(R.string.settings_default_viewer_title),
                    body = stringResource(R.string.settings_default_viewer_body),
                    onClick = { context.openAppDetailsSettings() },
                    modifier = Modifier.testTag("more_default_app"),
                )

                if (onOpenSupport != null && onOpenSponsor != null) {
                    SectionHeader(stringResource(R.string.support_title), Modifier.padding(top = Dimens.SpaceM))
                    NavigationRow(
                        icon = Icons.Filled.VolunteerActivism,
                        title = stringResource(R.string.settings_support_title),
                        body = stringResource(R.string.settings_support_body),
                        onClick = onOpenSupport,
                        modifier = Modifier.testTag("more_support"),
                    )
                    NavigationRow(
                        icon = Icons.Filled.Star,
                        title = stringResource(R.string.sponsor_title),
                        body = stringResource(R.string.more_sponsor_body),
                        onClick = onOpenSponsor,
                        modifier = Modifier.testTag("more_sponsor"),
                    )
                    NavigationRow(
                        icon = Icons.Filled.Visibility,
                        title = stringResource(R.string.sponsor_preview_button),
                        body = stringResource(R.string.sponsor_preview_title),
                        onClick = { previewing = true },
                        modifier = Modifier.testTag("more_sponsor_preview"),
                    )
                }

                AppInfoSection(onOpenHelp, onOpenPrivacyPolicy)
            }
        }
    }
}

/** Help, privacy, sharing and rating the app, licences and the version. */
@Composable
private fun AppInfoSection(onOpenHelp: () -> Unit, onOpenPrivacyPolicy: () -> Unit) {
    val context = LocalContext.current
    val viewModel: MainViewModel = hiltViewModel()
    var showLicences by rememberSaveable { mutableStateOf(false) }
    if (showLicences) LicencesDialog(onDismiss = { showLicences = false })
    SectionHeader(stringResource(R.string.more_app_info), Modifier.padding(top = Dimens.SpaceM))
    NavigationRow(
        icon = Icons.AutoMirrored.Filled.HelpOutline,
        title = stringResource(R.string.help_title),
        body = stringResource(R.string.more_help_body),
        onClick = onOpenHelp,
        modifier = Modifier.testTag("more_help"),
    )
    NavigationRow(
        icon = Icons.Filled.Policy,
        title = stringResource(R.string.privacy_policy_title),
        body = stringResource(R.string.privacy_policy_link_body),
        onClick = onOpenPrivacyPolicy,
        modifier = Modifier.testTag("more_privacy"),
    )
    val shareText = stringResource(R.string.more_share_text, PLAY_PAGE)
    NavigationRow(
        icon = Icons.Filled.Share,
        title = stringResource(R.string.more_share_title),
        body = stringResource(R.string.more_share_body),
        onClick = { context.shareApp(shareText) },
        modifier = Modifier.testTag("more_share"),
    )
    NavigationRow(
        icon = Icons.Filled.StarRate,
        title = stringResource(R.string.more_rate_title),
        body = stringResource(R.string.rate_body),
        onClick = { if (context.openPlayListing()) viewModel.ratingPromptAnswered(openedStore = true) },
        modifier = Modifier.testTag("more_rate"),
    )
    NavigationRow(
        icon = Icons.Filled.Info,
        title = stringResource(R.string.more_about_title),
        body = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME) + " · " +
            stringResource(R.string.settings_licences_title),
        onClick = { showLicences = true },
        modifier = Modifier.testTag("more_about"),
    )
}

/** System, Light or Dark, right on the tab. */
@Composable
private fun ThemeChoice() {
    val viewModel: MainViewModel = hiltViewModel()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    ChoiceGrid(
        options = ThemeMode.entries,
        selected = prefs.themeMode,
        label = { mode ->
            stringResource(
                when (mode) {
                    ThemeMode.SYSTEM -> R.string.settings_theme_system
                    ThemeMode.LIGHT -> R.string.settings_theme_light
                    ThemeMode.DARK -> R.string.settings_theme_dark
                },
            )
        },
        onSelect = viewModel::setThemeMode,
        columns = ThemeMode.entries.size,
        modifier = Modifier.testTag("more_theme"),
    )
}

/** Android's share sheet with a short line and the Play link; the app itself sends nothing. */
private fun Context.shareApp(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, null))
    } catch (_: ActivityNotFoundException) {
        // Nothing on this phone can share text.
    }
}

/** The "Saved files folder" tap: open the folder, or say where it is and offer to copy the path. */
private class SavedFolderAction(val snackbar: SnackbarHostState, val onClick: () -> Unit)

@Composable
private fun rememberSavedFolderAction(): SavedFolderAction {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val notOpened = stringResource(R.string.more_folder_not_opened, SavedFolderOpener.FOLDER_LABEL)
    val copyLabel = stringResource(R.string.more_folder_copy_path)
    val copied = stringResource(R.string.more_folder_path_copied)
    return remember(context, clipboard, scope, snackbar, notOpened, copyLabel, copied) {
        SavedFolderAction(snackbar) {
            scope.launch {
                withContext(Dispatchers.IO) { SavedFolderOpener.ensureFolderExists() }
                if (SavedFolderOpener.open(context)) return@launch
                val result = snackbar.showSnackbar(
                    message = notOpened,
                    actionLabel = copyLabel,
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    val path = SavedFolderOpener.FOLDER_LABEL
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(path, path)))
                    // Android 13+ shows its own "Copied" confirmation.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snackbar.showSnackbar(copied)
                }
            }
        }
    }
}
