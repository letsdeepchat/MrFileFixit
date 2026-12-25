package com.mrfilefixit.app.more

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
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mrfilefixit.app.R
import com.mrfilefixit.app.navigation.MoreTool
import com.mrfilefixit.app.recent.NavigationRow
import com.mrfilefixit.core.domain.file.APP_SAVE_FOLDER_NAME
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme

/**
 * The More tab: the tools that left the navigation bar (Resume & Biodata, Exam forms), your files (Recent Changes and
 * where saved files go), and support and help. Every row keeps a 56 dp target and its icon plays the press animation.
 */
@Composable
internal fun MoreScreen(
    onOpenTool: (MoreTool) -> Unit,
    onOpenSupport: (() -> Unit)?,
    onOpenHelp: () -> Unit,
    onOpenRecentHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    ToolScaffold(title = stringResource(R.string.more_title), modifier = Modifier.testTag("more")) { padding ->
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

                SectionHeader(stringResource(R.string.more_files), Modifier.padding(top = Dimens.SpaceM))
                NavigationRow(
                    icon = Icons.Filled.History,
                    title = stringResource(R.string.recent_title),
                    body = stringResource(R.string.more_recent_body),
                    onClick = onOpenRecentHistory,
                    modifier = Modifier.testTag("more_recent"),
                )
                NavigationRow(
                    icon = Icons.Filled.FolderOpen,
                    title = stringResource(R.string.more_folder_title),
                    body = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        stringResource(R.string.more_folder_body, "Download/$APP_SAVE_FOLDER_NAME")
                    } else {
                        stringResource(R.string.more_folder_body_legacy)
                    },
                    onClick = null,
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

@AllPreviews
@Composable
private fun MorePreview() {
    MffTheme(dynamicColor = false) {
        MoreScreen(onOpenTool = {}, onOpenSupport = {}, onOpenHelp = {}, onOpenRecentHistory = {}, onOpenSettings = {})
    }
}
