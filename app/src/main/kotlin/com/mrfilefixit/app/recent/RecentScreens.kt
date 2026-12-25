package com.mrfilefixit.app.recent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.file.DestinationUri
import com.mrfilefixit.core.domain.file.SavedLocation
import com.mrfilefixit.core.domain.recent.RecentEntry
import com.mrfilefixit.core.domain.recent.RecentFile
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.AnimatedIconButton
import com.mrfilefixit.core.ui.components.PdfPageStrip
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.StickyActionBar
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.components.UriImage
import com.mrfilefixit.core.ui.components.ZoomableImageDialog
import com.mrfilefixit.core.ui.error.ErrorSnackbarEffect
import com.mrfilefixit.core.ui.save.rememberSaveLauncher
import com.mrfilefixit.core.ui.share.shareFile
import com.mrfilefixit.core.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Every Recent Changes entry, newest first, with Clear all (asked first). */
@Composable
internal fun RecentHistoryScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val services = LocalRecentServices.current
    val entries by services.recent.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    ToolScaffold(
        title = stringResource(R.string.recent_title),
        onBack = onBack,
        modifier = Modifier.testTag("recent_history"),
        actions = {
            if (entries.isNotEmpty()) {
                AnimatedIconButton(
                    icon = Icons.Filled.DeleteSweep,
                    contentDescription = stringResource(R.string.recent_clear),
                    onClick = { confirmClear = true },
                    modifier = Modifier.testTag("recent_clear"),
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(Dimens.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (entries.isEmpty()) {
                item(key = "empty") {
                    RecentEmptyCard(stringResource(R.string.recent_history_empty), Modifier.contentWidth())
                }
            }
            items(entries, key = { it.id }) { entry ->
                RecentRow(entry, onClick = { onOpen(entry.id) }, modifier = Modifier.contentWidth())
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.recent_clear_title)) },
            text = { Text(stringResource(R.string.recent_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        services.clear()
                    },
                    modifier = Modifier.testTag("recent_clear_confirm"),
                ) { Text(stringResource(R.string.recent_clear_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.recent_cancel)) }
            },
        )
    }
}

/**
 * One recent file, reopened from its private copy: the preview (image, or the PDF's pages), where it was saved, and
 * what can be done next: Share, Save again into the Mr File Fixit folder, open it in another app, or carry on editing
 * in the tool it came from. A file that is gone (deleted from outside, or its copy cleared) says so and offers to
 * remove the entry, instead of failing.
 */
@Suppress("LongParameterList")
@Composable
internal fun RecentFileScreen(
    id: String,
    onBack: () -> Unit,
    onEditImage: (String) -> Unit,
    onEditPdf: (String) -> Unit,
    onExtractText: (String) -> Unit,
) {
    val services = LocalRecentServices.current
    val entries by services.recent.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val entry = entries.firstOrNull { it.id == id }
    val opened: AppResult<RecentFile>? by produceState<AppResult<RecentFile>?>(null, id, entry?.savedUri) {
        value = services.open(id)
    }
    val snackbar = remember { SnackbarHostState() }
    val file = (opened as? Result.Success)?.value
    ToolScaffold(
        title = entry?.title ?: stringResource(R.string.recent_title),
        onBack = onBack,
        modifier = Modifier.testTag("recent_file"),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (file != null) {
                RecentFileActions(file, snackbar, onEditImage, onEditPdf, onExtractText)
            }
        },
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
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                entry?.let { RecentFileHeader(it) }
                when {
                    opened == null -> Unit
                    file != null -> RecentPreview(file)
                    else -> MissingFileCard(onRemove = {
                        services.remove(id)
                        onBack()
                    })
                }
            }
        }
    }
}

@Composable
private fun RecentFileHeader(entry: RecentEntry) {
    SectionCard(Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(featureIcon(entry.feature), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                entry.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
        }
        Text(recentMeta(entry), style = MaterialTheme.typography.bodyMedium)
        Text(recentWhere(entry), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun RecentPreview(file: RecentFile) {
    val mime = file.entry.mimeType
    SectionCard(Modifier.fillMaxWidth().testTag("recent_preview")) {
        SectionHeader(stringResource(CoreR.string.preview_title))
        when {
            mime.startsWith("image/") -> {
                var zoom by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(PREVIEW_HEIGHT.dp)
                        .clickable { zoom = true },
                ) {
                    UriImage(file.uri, contentDescription = file.entry.title)
                }
                if (zoom) ZoomableImageDialog(file.uri, onDismiss = { zoom = false })
            }
            mime == PDF_MIME -> PdfPageStrip(file.uri)
            else -> Text(
                stringResource(R.string.recent_preview_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MissingFileCard(onRemove: () -> Unit) {
    SectionCard(Modifier.fillMaxWidth().testTag("recent_missing")) {
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM)) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                Text(stringResource(R.string.recent_missing_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.recent_missing_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
        OutlinedButton(
            onClick = onRemove,
            shape = RoundedCornerShape(Dimens.ButtonCorner),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag("recent_remove"),
        ) { Text(stringResource(R.string.recent_remove)) }
    }
}

@Composable
private fun RecentFileActions(
    file: RecentFile,
    snackbar: SnackbarHostState,
    onEditImage: (String) -> Unit,
    onEditPdf: (String) -> Unit,
    onExtractText: (String) -> Unit,
) {
    val services = LocalRecentServices.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val chooser = stringResource(CoreR.string.share_chooser_title)
    val mime = file.entry.mimeType
    var error by remember { mutableStateOf<AppError?>(null) }
    ErrorSnackbarEffect(error, snackbar) { error = null }
    val saver = rememberSaveLauncher(mime) { destination ->
        if (destination != null) {
            scope.launch {
                when (val saved = services.saveCopy(file.entry.id, DestinationUri(destination.toString()))) {
                    // Saves into the app folder are confirmed by the shell ("Saved to …"); "Save as" here.
                    is Result.Success -> if (saved.value.folderLabel.isBlank()) {
                        snackbar.showSnackbar(resources.getString(R.string.recent_saved))
                    }
                    is Result.Failure -> error = saved.error
                }
            }
        }
    }
    StickyActionBar {
        PrimaryActionButton(
            text = stringResource(CoreR.string.action_share),
            onClick = { context.shareFile(file.uri, mime, chooser) },
            icon = Icons.Filled.Share,
            modifier = Modifier.testTag("recent_share"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            ActionButton(stringResource(R.string.recent_save_again), Modifier.weight(1f).testTag("recent_save")) {
                saver.launch(file.entry.title)
            }
            ActionButton(stringResource(R.string.recent_open_with), Modifier.weight(1f)) {
                context.openWith(file.uri, mime)
            }
        }
        when {
            mime.startsWith(
                "image/",
            ) -> ActionButton(stringResource(R.string.recent_edit_image), Modifier.fillMaxWidth()) {
                onEditImage(file.uri)
            }
            mime == PDF_MIME -> Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                ActionButton(stringResource(R.string.recent_edit_pdf), Modifier.weight(1f)) { onEditPdf(file.uri) }
                ActionButton(stringResource(R.string.recent_extract_text), Modifier.weight(1f)) {
                    onExtractText(file.uri)
                }
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(Dimens.ButtonCorner),
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
    ) { Text(text, maxLines = 2) }
}

/**
 * "Saved to Download/Mr File Fixit" after every Save into the app folder, from any screen, with Open and Share for
 * the file just saved. Sits above the screens' own bottom bars.
 */
@Composable
internal fun SavedFileSnackbar(modifier: Modifier = Modifier) {
    val services = LocalRecentServices.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val host = remember { SnackbarHostState() }
    var location by remember { mutableStateOf<SavedLocation?>(null) }
    val chooser = stringResource(CoreR.string.share_chooser_title)
    LaunchedEffect(services) {
        services.saved.collect { saved ->
            location = saved
            host.currentSnackbarData?.dismiss()
            launch {
                host.showSnackbar(
                    resources.getString(R.string.saved_to_folder, saved.folderLabel),
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }
    SnackbarHost(host, modifier.padding(bottom = SNACKBAR_LIFT.dp).testTag("saved_snackbar")) { data ->
        val saved = location
        Snackbar(
            modifier = Modifier.padding(horizontal = Dimens.ScreenPadding),
            action = {
                if (saved != null) {
                    Row {
                        TextButton(onClick = {
                            data.dismiss()
                            context.openWith(saved.uri, saved.mimeType)
                        }) { Text(stringResource(R.string.saved_open)) }
                        TextButton(onClick = {
                            data.dismiss()
                            context.shareFile(saved.uri, saved.mimeType, chooser)
                        }) { Text(stringResource(R.string.saved_share)) }
                    }
                }
            },
        ) { Text(data.visuals.message) }
    }
}

/** Opens [uri] in another app with a read grant for that one file; says so when no app can open it. */
internal fun Context.openWith(uri: String, mimeType: String) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri.toUri(), mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(view)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.recent_open_failed, Toast.LENGTH_LONG).show()
    }
}

private fun Modifier.contentWidth(): Modifier = widthIn(max = Dimens.CardMaxWidth).fillMaxWidth()

private const val PDF_MIME = "application/pdf"
private const val PREVIEW_HEIGHT = 320

/** Keeps the message clear of the screens' sticky Save / Share bars. */
private const val SNACKBAR_LIFT = 88
