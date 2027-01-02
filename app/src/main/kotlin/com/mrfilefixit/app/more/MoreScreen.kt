package com.mrfilefixit.app.more

import android.content.ClipData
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mrfilefixit.app.R
import com.mrfilefixit.app.navigation.MoreTool
import com.mrfilefixit.app.recent.NavigationRow
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.files.R as FilesR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The More tab: the tools that left the navigation bar (Resume & Biodata, Exam forms), ZIP tools, the video and music
 * player and the file viewer, your files (Recent Changes and where saved files go), and support and help. Every row
 * keeps a 56 dp target and its icon plays the press animation.
 * Tapping "Saved files folder" opens Download/Mr File Fixit in a file manager ([SavedFolderOpener]); if the phone has
 * no app that takes it, a snackbar shows the path with a Copy action.
 */
@Composable
internal fun MoreScreen(
    onOpenTool: (MoreTool) -> Unit,
    onOpenSupport: (() -> Unit)?,
    onOpenHelp: () -> Unit,
    onOpenRecentHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val openSavedFolder = rememberSavedFolderAction()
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
                SectionHeader(stringResource(R.string.more_tools))
                NavigationRow(
                    icon = MoreTool.RESUME.icon,
                    title = stringResource(MoreTool.RESUME.label),
                    body = stringResource(R.string.home_resume_body),
                    onClick = { onOpenTool(MoreTool.RESUME) },
                    modifier = Modifier.testTag("more_resume"),
                )
                NavigationRow(
                    icon = MoreTool.EXAM.icon,
                    title = stringResource(MoreTool.EXAM.label),
                    body = stringResource(R.string.home_exam_body),
                    onClick = { onOpenTool(MoreTool.EXAM) },
                    modifier = Modifier.testTag("more_exams"),
                )
                NavigationRow(
                    icon = MoreTool.ZIP.icon,
                    title = stringResource(MoreTool.ZIP.label),
                    body = stringResource(FilesR.string.zip_body),
                    onClick = { onOpenTool(MoreTool.ZIP) },
                    modifier = Modifier.testTag("more_zip"),
                )
                NavigationRow(
                    icon = Icons.Filled.PlayCircle,
                    title = stringResource(R.string.more_player_title),
                    body = stringResource(R.string.more_player_body),
                    onClick = rememberOpenFileAction(OpenFileTypes.MEDIA),
                    modifier = Modifier.testTag("more_player"),
                )
                NavigationRow(
                    icon = Icons.Filled.FileOpen,
                    title = stringResource(R.string.more_viewer_title),
                    body = stringResource(R.string.more_viewer_body),
                    onClick = rememberOpenFileAction(OpenFileTypes.DOCUMENTS),
                    modifier = Modifier.testTag("more_viewer"),
                )

                SectionHeader(stringResource(R.string.more_files), Modifier.padding(top = Dimens.SpaceM))
                NavigationRow(
                    icon = Icons.Filled.History,
                    title = stringResource(R.string.recent_title),
                    body = stringResource(R.string.more_recent_body),
                    onClick = onOpenRecentHistory,
                    modifier = Modifier.testTag("more_recent"),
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

                SectionHeader(stringResource(R.string.more_support_help), Modifier.padding(top = Dimens.SpaceM))
                if (onOpenSupport != null) {
                    NavigationRow(
                        icon = Icons.Filled.VolunteerActivism,
                        title = stringResource(R.string.support_title),
                        body = stringResource(R.string.more_support_body),
                        onClick = onOpenSupport,
                        modifier = Modifier.testTag("more_support"),
                    )
                }
                NavigationRow(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    title = stringResource(R.string.help_title),
                    body = stringResource(R.string.more_help_body),
                    onClick = onOpenHelp,
                    modifier = Modifier.testTag("more_help"),
                )
                NavigationRow(
                    icon = Icons.Filled.Settings,
                    title = stringResource(R.string.nav_settings),
                    body = stringResource(R.string.more_settings_body),
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("more_settings"),
                )
            }
        }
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

@AllPreviews
@Composable
private fun MorePreview() {
    MffTheme(dynamicColor = false) {
        MoreScreen(onOpenTool = {}, onOpenSupport = {}, onOpenHelp = {}, onOpenRecentHistory = {}, onOpenSettings = {})
    }
}
