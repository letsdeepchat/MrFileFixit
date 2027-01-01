package com.mrfilefixit.feature.files.zip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.mrfilefixit.core.domain.archive.ArchiveCompression
import com.mrfilefixit.core.domain.archive.ArchiveEntry
import com.mrfilefixit.core.domain.archive.ArchiveListing
import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.ErrorCard
import com.mrfilefixit.core.ui.components.JobProgressCard
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.SegmentedChoice
import com.mrfilefixit.core.ui.components.StickyActionBar
import com.mrfilefixit.core.ui.components.SwitchRow
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.components.UploadDropZone
import com.mrfilefixit.core.ui.format.formatBytes
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.files.R

/** Everything the ZIP screen can ask its view model or the route to do: one callback per user intent. */
@Suppress("LongParameterList")
class ZipActions(
    val onBack: () -> Unit,
    val onMode: (ZipMode) -> Unit,
    val onPickFiles: () -> Unit,
    val onRemoveFile: (String) -> Unit,
    val onArchiveName: (String) -> Unit,
    val onCompression: (ArchiveCompression) -> Unit,
    val onProtect: (Boolean) -> Unit,
    val onNewPassword: (String) -> Unit,
    val onCreate: () -> Unit,
    val onSave: () -> Unit,
    val onShare: () -> Unit,
    val onStartOver: () -> Unit,
    val onPickArchive: () -> Unit,
    val onToggleEntry: (Int) -> Unit,
    val onSelectAll: (Boolean) -> Unit,
    val onExtract: () -> Unit,
    val onPasswordEntered: (String) -> Unit,
    val onPasswordDismissed: () -> Unit,
    val onExtractDone: () -> Unit,
    val onCancel: () -> Unit,
)

@Composable
fun ZipScreen(state: ZipUiState, actions: ZipActions, snackbarHost: @Composable () -> Unit = {}) {
    ToolScaffold(
        title = stringResource(R.string.zip_title),
        onBack = actions.onBack,
        modifier = Modifier.testTag("zip"),
        snackbarHost = snackbarHost,
        bottomBar = {
            when (state.mode) {
                ZipMode.CREATE -> CreateActions(state, actions)
                ZipMode.EXTRACT -> ExtractActions(state, actions)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = Dimens.CardMaxWidth).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                item(key = "mode") {
                    SegmentedChoice(
                        options = ZipMode.entries,
                        selected = state.mode,
                        label = { mode ->
                            stringResource(if (mode == ZipMode.CREATE) R.string.zip_create else R.string.zip_extract)
                        },
                        onSelect = actions.onMode,
                    )
                }
                when (state.mode) {
                    ZipMode.CREATE -> createItems(state, actions)
                    ZipMode.EXTRACT -> extractItems(state, actions)
                }
            }
        }
    }
    if (state.passwordPrompt != PasswordPrompt.NONE) {
        PasswordDialog(
            wrong = state.passwordPrompt == PasswordPrompt.WRONG,
            onDone = actions.onPasswordEntered,
            onDismiss = actions.onPasswordDismissed,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.createItems(state: ZipUiState, actions: ZipActions) {
    if (state.files.isEmpty()) {
        item(key = "pick") {
            UploadDropZone(
                title = stringResource(R.string.zip_pick_files),
                subtitle = stringResource(R.string.zip_pick_files_body),
                onClick = actions.onPickFiles,
                icon = Icons.Filled.FolderZip,
            )
        }
        return
    }
    item(key = "files-header") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(
                    R.plurals.zip_files_count,
                    state.files.size,
                    state.files.size,
                    formatBytes(state.files.sumOf { it.sizeBytes?.coerceAtLeast(0) ?: 0 }),
                ),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            val running = state.create is JobState.Running
            TextButton(
                onClick = actions.onPickFiles,
                enabled = !running,
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
            ) { Text(stringResource(R.string.zip_add_more)) }
        }
    }
    items(state.files, key = { "f-" + it.uri }) { file ->
        PickedFileRow(file, removable = state.create !is JobState.Running, actions = actions)
    }
    item(key = "options") { CreateOptions(state, actions) }
    (state.create as? JobState.Failed)?.let { failed ->
        item(key = "create-error") { ErrorCard(failed.error, onRetry = actions.onCreate) }
    }
}

@Composable
private fun PickedFileRow(file: FileRef, removable: Boolean, actions: ZipActions) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            Icons.AutoMirrored.Filled.InsertDriveFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f).padding(horizontal = Dimens.SpaceS)) {
            Text(file.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            file.sizeBytes?.let {
                Text(
                    formatBytes(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (removable) {
            IconButton(onClick = { actions.onRemoveFile(file.uri) }) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.zip_remove_file, file.displayName),
                )
            }
        }
    }
}

@Composable
private fun CreateOptions(state: ZipUiState, actions: ZipActions) {
    SectionCard {
        OutlinedTextField(
            value = state.archiveName,
            onValueChange = actions.onArchiveName,
            label = { Text(stringResource(R.string.zip_name)) },
            suffix = { Text(".zip") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().testTag("zip_name"),
        )
        SectionHeader(stringResource(R.string.zip_compression), Modifier.padding(top = Dimens.SpaceS))
        SegmentedChoice(
            options = ArchiveCompression.entries,
            selected = state.compression,
            label = { stringResource(it.label) },
            onSelect = actions.onCompression,
        )
        Text(
            stringResource(R.string.zip_compression_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SwitchRow(
            label = stringResource(R.string.zip_protect),
            checked = state.protect,
            onChecked = actions.onProtect,
            supporting = stringResource(R.string.zip_protect_body),
        )
        if (state.protect) {
            OutlinedTextField(
                value = state.newPassword,
                onValueChange = actions.onNewPassword,
                label = { Text(stringResource(R.string.zip_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().testTag("zip_password"),
            )
        }
    }
}

private val ArchiveCompression.label: Int
    get() = when (this) {
        ArchiveCompression.STORE -> R.string.zip_level_store
        ArchiveCompression.FAST -> R.string.zip_level_fast
        ArchiveCompression.NORMAL -> R.string.zip_level_normal
        ArchiveCompression.MAXIMUM -> R.string.zip_level_max
    }

@Composable
private fun CreateActions(state: ZipUiState, actions: ZipActions) {
    if (state.mode != ZipMode.CREATE || state.files.isEmpty()) return
    StickyActionBar {
        when (val job = state.create) {
            is JobState.Running -> JobProgressCard(job.progress, actions.onCancel)
            is JobState.Success -> {
                Text(
                    stringResource(R.string.zip_created, job.value.displayName, formatBytes(job.value.sizeBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                PrimaryActionButton(stringResource(CoreR.string.action_save), actions.onSave)
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                    TextButton(onClick = actions.onShare, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
                        Text(stringResource(CoreR.string.action_share))
                    }
                    TextButton(
                        onClick = actions.onStartOver,
                        modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
                    ) { Text(stringResource(R.string.zip_start_over)) }
                }
            }
            else -> PrimaryActionButton(
                text = stringResource(R.string.zip_create_action),
                onClick = actions.onCreate,
                enabled = state.canCreate,
                modifier = Modifier.testTag("zip_create"),
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.extractItems(state: ZipUiState, actions: ZipActions) {
    val listing = state.listing
    when {
        state.listingLoading -> item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(Dimens.SpaceL), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        state.inputError != null -> {
            item(key = "list-error") { ErrorCard(state.inputError, onRetry = null) }
            item(key = "pick-other") { OpenArchiveZone(actions, another = true) }
        }
        listing == null -> item(key = "pick") { OpenArchiveZone(actions, another = false) }
        else -> listingItems(state, listing, actions)
    }
}

@Composable
private fun OpenArchiveZone(actions: ZipActions, another: Boolean) {
    UploadDropZone(
        title = stringResource(if (another) R.string.zip_open_another else R.string.zip_open),
        subtitle = stringResource(R.string.zip_open_body),
        onClick = actions.onPickArchive,
        icon = Icons.Filled.Unarchive,
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.listingItems(
    state: ZipUiState,
    listing: ArchiveListing,
    actions: ZipActions,
) {
    item(key = "summary") {
        SectionCard {
            Text(
                state.archive?.displayName.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pluralStringResource(
                    R.plurals.zip_files_count,
                    listing.files.size,
                    listing.files.size,
                    formatBytes(listing.totalBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (listing.encrypted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.zip_encrypted_note),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = Dimens.SpaceS),
                    )
                }
            }
            TextButton(onClick = actions.onPickArchive, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
                Text(stringResource(R.string.zip_open_another))
            }
        }
    }
    if (listing.files.isEmpty()) {
        item(key = "empty") { Text(stringResource(R.string.zip_empty)) }
        return
    }
    item(key = "select-all") {
        CheckRow(
            checked = state.selected.isEmpty(),
            onChecked = actions.onSelectAll,
            title = stringResource(R.string.zip_select_all),
            subtitle = null,
            folder = false,
        )
    }
    items(listing.files, key = { "e-" + it.index }) { entry -> EntryRow(entry, state.isSelected(entry.index), actions) }
}

@Composable
private fun EntryRow(entry: ArchiveEntry, checked: Boolean, actions: ZipActions) {
    val folder = entry.path.trimEnd('/').substringBeforeLast('/', "")
    CheckRow(
        checked = checked,
        onChecked = { actions.onToggleEntry(entry.index) },
        title = entry.name,
        subtitle = listOfNotNull(
            folder.takeIf { it.isNotEmpty() },
            entry.sizeBytes.takeIf { it >= 0 }?.let { formatBytes(it) },
        ).joinToString(" · "),
        folder = folder.isNotEmpty(),
    )
}

@Composable
private fun CheckRow(
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    title: String,
    subtitle: String?,
    folder: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChecked),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Icon(
            if (folder) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Dimens.SpaceS),
        )
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ExtractActions(state: ZipUiState, actions: ZipActions) {
    if (state.mode != ZipMode.EXTRACT || state.listing == null) return
    StickyActionBar {
        when (val job = state.extract) {
            is JobState.Running -> JobProgressCard(job.progress, actions.onCancel)
            is JobState.Success -> {
                val summary = job.value
                Text(
                    pluralStringResource(R.plurals.zip_extracted, summary.written, summary.written),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (summary.renamed > 0) {
                    Text(
                        pluralStringResource(R.plurals.zip_renamed, summary.renamed, summary.renamed),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (summary.skipped > 0) {
                    Text(
                        pluralStringResource(R.plurals.zip_skipped, summary.skipped, summary.skipped),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                PrimaryActionButton(stringResource(R.string.zip_done), actions.onExtractDone)
            }
            else -> {
                val failed = (job as? JobState.Failed)?.error
                if (failed != null && failed != AppError.PasswordRequired && failed != AppError.WrongPassword) {
                    ErrorCard(failed, onRetry = null)
                }
                val files = state.listing.files
                val count = if (state.selected.isEmpty()) files.size else state.selected.size
                PrimaryActionButton(
                    text = if (state.selected.isEmpty()) {
                        stringResource(R.string.zip_extract_all)
                    } else {
                        pluralStringResource(R.plurals.zip_extract_selected, count, count)
                    },
                    onClick = actions.onExtract,
                    enabled = state.canExtract,
                    modifier = Modifier.testTag("zip_extract"),
                )
            }
        }
    }
}

@Composable
private fun PasswordDialog(wrong: Boolean, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.zip_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                Text(stringResource(if (wrong) R.string.zip_password_wrong else R.string.zip_password_body))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.zip_password)) },
                    singleLine = true,
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("zip_password_prompt"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(password) }, enabled = password.isNotEmpty()) {
                Text(stringResource(R.string.zip_extract))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreR.string.action_cancel)) } },
    )
}

private val PreviewActions = ZipActions(
    {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
)

@AllPreviews
@Composable
private fun ZipCreatePreview() {
    MffTheme {
        ZipScreen(
            ZipUiState(
                files = listOf(FileRef("content://a", "Holiday photos.jpg", "image/jpeg", 2_400_000)),
                archiveName = "Holiday",
            ),
            PreviewActions,
        )
    }
}

@AllPreviews
@Composable
private fun ZipExtractPreview() {
    MffTheme {
        ZipScreen(
            ZipUiState(
                mode = ZipMode.EXTRACT,
                archive = FileRef("content://z", "Documents.zip", "application/zip", 5_000_000),
                listing = ArchiveListing(
                    listOf(
                        ArchiveEntry(0, "Resume.pdf", 120_000, 100_000, isDirectory = false, encrypted = true),
                        ArchiveEntry(1, "Photos/Passport.jpg", 800_000, 790_000, isDirectory = false, encrypted = true),
                    ),
                ),
            ),
            PreviewActions,
        )
    }
}
