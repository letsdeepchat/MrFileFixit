package com.mrfilefixit.app.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.app.BuildConfig
import com.mrfilefixit.app.MainViewModel
import com.mrfilefixit.app.R
import com.mrfilefixit.app.rating.openPlayListing
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.recent.RecentPolicy
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenSupport: (() -> Unit)?,
    onOpenPrivacyPolicy: () -> Unit,
    viewModel: MainViewModel = hiltViewModel(),
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showLicences by rememberSaveable { mutableStateOf(false) }
    if (showLicences) LicencesDialog(onDismiss = { showLicences = false })
    ToolScaffold(title = stringResource(R.string.nav_settings), onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Dimens.SpaceM)
                .widthIn(max = Dimens.CardMaxWidth),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        ) {
            SectionTitle(stringResource(R.string.settings_help_section))
            SettingsLink(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                title = stringResource(R.string.help_title),
                body = stringResource(R.string.settings_help_body),
                onClick = onOpenHelp,
                modifier = Modifier.testTag("settings_help"),
            )
            SettingsLink(
                icon = Icons.Filled.StarRate,
                title = stringResource(R.string.rate_title),
                body = stringResource(R.string.rate_body),
                onClick = { if (context.openPlayListing()) viewModel.ratingPromptAnswered(openedStore = true) },
                modifier = Modifier.testTag("settings_rate"),
            )

            SectionTitle(stringResource(R.string.settings_open_with_section))
            SettingsLink(
                icon = Icons.Filled.FolderOpen,
                title = stringResource(R.string.settings_default_viewer_title),
                body = stringResource(R.string.settings_default_viewer_body),
                onClick = { context.openAppDetailsSettings() },
                modifier = Modifier.testTag("settings_default_viewer"),
            )

            SectionTitle(stringResource(R.string.settings_theme))
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    val label = stringResource(
                        when (mode) {
                            ThemeMode.SYSTEM -> R.string.settings_theme_system
                            ThemeMode.LIGHT -> R.string.settings_theme_light
                            ThemeMode.DARK -> R.string.settings_theme_dark
                        },
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .selectable(prefs.themeMode == mode, role = Role.RadioButton) {
                                viewModel.setThemeMode(mode)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = prefs.themeMode == mode, onClick = null)
                        Text(label, Modifier.padding(start = Dimens.SpaceM))
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimens.MinTouchTarget)
                    .toggleable(prefs.dynamicColor, role = Role.Switch) { viewModel.setDynamicColor(it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.settings_dynamic_color), Modifier.weight(1f))
                Switch(checked = prefs.dynamicColor, onCheckedChange = null)
            }

            SectionTitle(stringResource(R.string.settings_language))
            LanguageSection()

            if (onOpenSupport != null) {
                SectionTitle(stringResource(R.string.settings_support_title))
                SettingsLink(
                    icon = Icons.Filled.Favorite,
                    title = stringResource(R.string.support_title),
                    body = stringResource(R.string.settings_support_body),
                    onClick = onOpenSupport,
                    modifier = Modifier.testTag("settings_support"),
                )
            }

            SectionTitle(stringResource(R.string.settings_privacy_title))
            Text(stringResource(R.string.settings_privacy_body), style = MaterialTheme.typography.bodyMedium)
            privacyPoints.forEach { PrivacyPoint(it) }
            SettingsLink(
                icon = Icons.Filled.Policy,
                title = stringResource(R.string.privacy_policy_title),
                body = stringResource(R.string.privacy_policy_link_body),
                onClick = onOpenPrivacyPolicy,
                modifier = Modifier.testTag("settings_privacy_policy"),
            )
            SettingsLink(
                icon = Icons.Filled.Description,
                title = stringResource(R.string.settings_licences_title),
                body = stringResource(R.string.settings_licences_body),
                onClick = { showLicences = true },
                modifier = Modifier.testTag("settings_licences"),
            )
            Text(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = Dimens.SpaceL),
            )
        }
    }
}

/** A row that opens another screen or app. */
@Composable
private fun SettingsLink(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Dimens.SpaceS),
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

private class PrivacyPointSpec(
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val body: Int,
    val bodyArg: Int? = null,
)

private val privacyPoints = listOf(
    PrivacyPointSpec(Icons.Filled.PhoneAndroid, R.string.privacy_offline_title, R.string.privacy_offline_body),
    PrivacyPointSpec(Icons.Filled.CloudOff, R.string.privacy_network_title, R.string.privacy_network_body),
    PrivacyPointSpec(Icons.Filled.AutoDelete, R.string.privacy_cache_title, R.string.privacy_cache_body),
    PrivacyPointSpec(
        Icons.Filled.History,
        R.string.privacy_recent_title,
        R.string.privacy_recent_body,
        bodyArg = RecentPolicy.MAX_ENTRIES,
    ),
    PrivacyPointSpec(Icons.Filled.PersonOff, R.string.privacy_metadata_title, R.string.privacy_metadata_body),
)

/** One privacy promise: icon, short title and the detail. Read by TalkBack as a single item. */
@Composable
private fun PrivacyPoint(point: PrivacyPointSpec) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.SpaceXs)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
    ) {
        Icon(point.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
            Text(stringResource(point.title), style = MaterialTheme.typography.titleSmall)
            Text(
                point.bodyArg?.let { stringResource(point.body, it) } ?: stringResource(point.body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = Dimens.SpaceM)
            .semantics { heading() },
    )
}
