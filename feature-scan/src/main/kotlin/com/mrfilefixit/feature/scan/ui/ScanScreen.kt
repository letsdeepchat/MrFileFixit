package com.mrfilefixit.feature.scan.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.PersistableBundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.ocr.OcrScript
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.scan.ScanCapture
import com.mrfilefixit.core.domain.scan.ScanFilter
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.BeforeAfterCard
import com.mrfilefixit.core.ui.components.ChoiceGrid
import com.mrfilefixit.core.ui.components.ErrorCard
import com.mrfilefixit.core.ui.components.ImageFacts
import com.mrfilefixit.core.ui.components.JobProgressCard
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.components.revealWhenReady
import com.mrfilefixit.core.ui.format.formatBytes
import com.mrfilefixit.core.ui.navigation.ReportInnerScreen
import com.mrfilefixit.core.ui.navigation.rememberGuardedBack
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.save.rememberSaveLauncher
import com.mrfilefixit.core.ui.share.findActivity
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.core.ui.thumbnail.Thumbnail
import com.mrfilefixit.feature.scan.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ScanActions(
    val onCaptured: (ScanCapture) -> Unit,
    val onScannerUnavailable: () -> Unit,
    val onPickOcr: (List<String>) -> Unit,
    val onScript: (OcrScript) -> Unit,
    val onFilter: (ScanFilter) -> Unit,
    val onRecognize: () -> Unit,
    val onCancel: () -> Unit,
    val onSave: (OutputFile, String) -> Unit,
    val onShare: (OutputFile) -> Unit,
    val onCopyText: (String) -> Unit,
    val onShareText: (String) -> Unit,
    val onReset: () -> Unit,
)

/** The scanner runs in Google Play services: we get a JPEG per page plus one PDF, all on-device. */
private fun scannerClient(): GmsDocumentScanner = GmsDocumentScanning.getClient(
    GmsDocumentScannerOptions.Builder()
        .setGalleryImportAllowed(true)
        .setPageLimit(MAX_SCAN_PAGES)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .build(),
)

/**
 * Opens Google's document scanner (edge detection, perspective crop, clean-up, up to [MAX_SCAN_PAGES] pages). It
 * runs in Google Play services, which holds the camera permission itself. Anything that goes wrong
 * while starting it (no Play services, scanner module not installed yet, an activity that cannot launch it) is
 * reported on the Scan screen instead of crashing the app.
 */
private fun startScanner(
    activity: Activity?,
    launcher: ActivityResultLauncher<IntentSenderRequest>,
    onUnavailable: () -> Unit,
) {
    if (activity == null || activity.isFinishing) {
        onUnavailable()
        return
    }
    runCatching {
        scannerClient().getStartScanIntent(activity)
            .addOnSuccessListener(activity) { sender ->
                runCatching { launcher.launch(IntentSenderRequest.Builder(sender).build()) }
                    .onFailure { onUnavailable() }
            }
            .addOnFailureListener(activity) { onUnavailable() }
    }.onFailure { onUnavailable() }
}

@Composable
internal fun ScanScreen(
    state: ScanUiState,
    actions: ScanActions,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    onOpenOcr: (List<String>) -> Unit = {},
) {
    val context = LocalContext.current
    val scanLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            // Cancelled (Back in the scanner) simply returns here, to the same Scan screen.
            val scan = result.data
                ?.takeIf { result.resultCode == Activity.RESULT_OK }
                ?.let { data -> runCatching { GmsDocumentScanningResult.fromActivityResultIntent(data) }.getOrNull() }
            if (scan != null) {
                actions.onCaptured(
                    ScanCapture(
                        scan.pdf?.uri?.toString(),
                        scan.pages.orEmpty().map {
                            it.imageUri.toString()
                        },
                    ),
                )
            }
        }
    // The scanner and its camera run in Google Play services, which asks for camera access itself.
    val scan = {
        startScanner(context.findActivity(), scanLauncher, actions.onScannerUnavailable)
    }
    val ocrPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        actions.onPickOcr(uris.map { it.toString() })
    }
    val pickForOcr = { ocrPicker.launch(arrayOf("image/*", "application/pdf")) }
    // Quick photo: the system camera's own shutter, instant, then the same clean-up filters. Kept across process
    // death, since the camera app often pushes this one out of memory.
    var quickPhotoUri by rememberSaveable { mutableStateOf<String?>(null) }
    val quickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = quickPhotoUri
        if (taken && uri != null) actions.onCaptured(ScanCapture(pdfUri = null, pageUris = listOf(uri)))
    }
    val takeQuickPhoto = {
        val target = quickPhotoTarget(context)
        quickPhotoUri = target?.toString()
        if (target == null) {
            actions.onScannerUnavailable()
        } else {
            try {
                quickPhoto.launch(target)
            } catch (_: ActivityNotFoundException) {
                actions.onScannerUnavailable()
            }
        }
    }
    val hasWork = state.scan !is JobState.Idle || state.ocrFiles.isNotEmpty() || state.ocr !is JobState.Idle
    // A scan or picked files make this an inner screen: Back starts over, asking first if the scan is unsaved.
    ReportInnerScreen(hasWork)
    val startOver = rememberGuardedBack(
        unsaved = state.document != null && !state.delivered,
        onBack = actions.onReset,
        enabled = hasWork,
    )
    ToolScaffold(
        title = stringResource(R.string.scan_title),
        modifier = modifier,
        onBack = startOver.takeIf { hasWork },
        actions = {
            if (hasWork) {
                TextButton(onClick = actions.onReset) { Text(stringResource(CoreR.string.action_clear_all)) }
            }
        },
        snackbarHost = snackbarHost,
    ) { padding ->
        // Hero cards on top, the privacy note pinned to the bottom when there is room, scrolling otherwise.
        BoxWithConstraints(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.contentWidth(),
                    verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                ) {
                    Text(
                        stringResource(R.string.scan_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HeroCard(
                        icon = Icons.Filled.DocumentScanner,
                        title = stringResource(R.string.scan_camera_title),
                        subtitle = stringResource(R.string.scan_camera_subtitle),
                        onClick = scan,
                        modifier = Modifier.testTag("scan_camera"),
                    )
                    QuickPhotoRow(onClick = takeQuickPhoto)
                    HeroCard(
                        icon = Icons.AutoMirrored.Filled.TextSnippet,
                        title = stringResource(R.string.scan_storage_title),
                        subtitle = stringResource(R.string.scan_storage_subtitle),
                        onClick = pickForOcr,
                        modifier = Modifier.testTag("scan_storage"),
                    )
                    if (state.ocrFiles.isNotEmpty()) SelectedFilesCard(state.ocrFiles.map { it.displayName })
                    state.inputError?.let { error ->
                        ErrorCard(error, onRetry = null)
                        // The camera hint only helps when Play services itself is switched off. When the scanner
                        // module is simply missing (no Play Store, old Play services), the error above already says
                        // what to use instead, and a second, contradicting hint only confused people.
                        if (error == SCANNER_UNAVAILABLE && playServicesDisabled(context)) ScannerSettingsHint()
                    }
                    ScanSection(state, actions)
                    if (state.canRecognize || state.ocr !is JobState.Idle) OcrSection(state, actions, onOpenOcr)
                }
                PrivacyCard(Modifier.contentWidth().padding(top = Dimens.SpaceL))
            }
        }
    }
}

/**
 * For when the scanner keeps waiting on "hold steady" (low light, glossy paper, a busy background): the round shutter
 * in the scanner always captures at once, and Quick photo skips edge detection entirely.
 */
@Composable
private fun QuickPhotoRow(onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
        Text(
            stringResource(R.string.scan_shutter_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag("scan_quick_photo"),
        ) {
            Icon(Icons.Filled.PhotoCamera, contentDescription = null)
            Text(stringResource(R.string.scan_quick_photo), Modifier.padding(start = Dimens.SpaceS))
        }
    }
}

/** Width and height of the picture at [path], read from its header off the main thread. */
@Composable
private fun rememberImageAspect(path: String): Pair<Int, Int>? {
    val size by produceState<Pair<Int, Int>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
        }
    }
    return size
}

/** A fresh file under cache/jobs (the only folder FileProvider serves) for the camera app to write into. */
private fun quickPhotoTarget(context: Context): Uri? = try {
    val file = File(context.cacheDir, "jobs/quick-capture/photo.jpg")
    file.parentFile?.mkdirs()
    file.delete()
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)
} catch (_: IllegalArgumentException) {
    null
}

/** Large tappable entry point: gradient icon, title, one-line explanation and a chevron. */
@Composable
private fun HeroCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceContainer),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(Dimens.SectionPadding),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(Dimens.IconBadge)
                    .clip(RoundedCornerShape(Dimens.ButtonCorner))
                    .background(Brush.linearGradient(listOf(colors.primary, colors.tertiary))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = colors.onPrimary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrivacyCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(Dimens.CardCorner))
            .background(colors.secondaryContainer)
            .padding(Dimens.ScreenPadding)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = colors.onSecondaryContainer)
        Text(
            stringResource(R.string.scan_privacy),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSecondaryContainer,
        )
    }
}

private fun Modifier.contentWidth(): Modifier = widthIn(max = Dimens.CardMaxWidth).fillMaxWidth()

@Composable
private fun ScanSection(state: ScanUiState, actions: ScanActions) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        when (val job = state.scan) {
            is JobState.Running -> {
                Text(stringResource(R.string.scan_importing))
                JobProgressCard(job.progress, actions.onCancel)
            }
            is JobState.Failed -> ErrorCard(job.error, onRetry = null)
            is JobState.Success -> {
                if (job.value.pages.isNotEmpty()) FilterPicker(state.filter, actions.onFilter)
                when (val enhanced = state.enhanced) {
                    is JobState.Running -> {
                        Text(stringResource(R.string.scan_enhancing))
                        JobProgressCard(enhanced.progress, actions.onCancel)
                    }
                    is JobState.Failed -> ErrorCard(enhanced.error, onRetry = null)
                    else -> Unit
                }
                state.document?.let { ScanOutputs(it.pdf, it.pages, job.value.pages, actions) }
            }
            else -> Unit
        }
    }
}

/**
 * Post-scan look, applied to every page at full resolution: Document clean (default) removes shadows and
 * whitens the paper, Magic colour keeps colour but evens out lighting, Grayscale keeps soft grey tones.
 */
@Composable
private fun FilterPicker(selected: ScanFilter, onSelect: (ScanFilter) -> Unit) {
    Text(stringResource(R.string.scan_filter_title), style = MaterialTheme.typography.titleSmall)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        ScanFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(filterLabel(filter)) },
                modifier = Modifier
                    .heightIn(min = Dimens.MinTouchTarget)
                    .testTag("scan_filter_${filter.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun filterLabel(filter: ScanFilter): String = stringResource(
    when (filter) {
        ScanFilter.DOCUMENT_CLEAN -> R.string.scan_filter_DOCUMENT_CLEAN
        ScanFilter.MAGIC_COLOR -> R.string.scan_filter_MAGIC_COLOR
        ScanFilter.GRAYSCALE -> R.string.scan_filter_GRAYSCALE
        ScanFilter.ORIGINAL -> R.string.scan_filter_ORIGINAL
    },
)

@Composable
private fun ScanOutputs(
    pdf: OutputFile?,
    pages: List<OutputFile>,
    originals: List<OutputFile>,
    actions: ScanActions,
) {
    var pendingSave by remember { mutableStateOf<OutputFile?>(null) }
    val saver = rememberSaveLauncher("*/*") { uri ->
        val output = pendingSave
        if (uri != null && output != null) actions.onSave(output, uri.toString())
        pendingSave = null
    }
    Text(
        pluralStringResource(R.plurals.scan_pages, pages.size, pages.size),
        style = MaterialTheme.typography.titleSmall,
    )
    // The selected page large, original against the chosen filter (slider, before / after, full screen with
    // zoom), so the clean-up can be inspected before saving or running OCR. Thumbnails pick the page.
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    pages.getOrNull(index)?.let { page ->
        val pageUri = "file://${page.path}"
        val originalUri = originals.getOrNull(index)?.let { "file://${it.path}" } ?: pageUri
        val aspect = rememberImageAspect(page.path)
        val facts = ImageFacts(aspect?.first, aspect?.second, null, null)
        BeforeAfterCard(
            beforeUri = originalUri,
            afterUri = pageUri.takeIf { it != originalUri },
            before = facts,
            after = facts,
            showFacts = false,
            modifier = Modifier
                .revealWhenReady(originals.firstOrNull()?.path ?: pages.firstOrNull()?.path)
                .testTag("scan_preview"),
        )
    }
    if (pages.size > 1) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            itemsIndexed(pages, key = { _, page -> page.path }) { i, page ->
                val label = stringResource(R.string.scan_page, i + 1)
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Dimens.SpaceXs))
                        .border(
                            if (i == index) 2.dp else 1.dp,
                            if (i == index) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            RoundedCornerShape(Dimens.SpaceXs),
                        )
                        .clickable(onClickLabel = label) { selected = i }
                        .testTag("scan_page_$i"),
                ) {
                    Thumbnail("file://${page.path}", label, Dimens.ThumbnailSize, contentScale = ContentScale.Fit)
                }
            }
        }
    }
    val rows = listOfNotNull(pdf?.let { stringResource(R.string.scan_pdf) to it }) +
        pages.mapIndexed { index, page -> stringResource(R.string.scan_page, index + 1) to page }
    rows.forEach { (label, output) ->
        ListItem(
            headlineContent = { Text(label) },
            supportingContent = { Text(formatBytes(output.sizeBytes)) },
            trailingContent = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                    OutlinedButton(onClick = {
                        pendingSave = output
                        saver.launch(output.displayName)
                    }) { Text(stringResource(CoreR.string.action_save)) }
                    FilledTonalButton(onClick = {
                        actions.onShare(output)
                    }) { Text(stringResource(CoreR.string.action_share)) }
                }
            },
        )
    }
    OutlinedButton(onClick = actions.onReset, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
        Text(stringResource(CoreR.string.action_reset))
    }
}

@Composable
private fun OcrSection(state: ScanUiState, actions: ScanActions, onOpenOcr: (List<String>) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        Text(stringResource(R.string.scan_script), style = MaterialTheme.typography.titleSmall)
        ChoiceGrid(
            options = OcrScript.entries,
            selected = state.script,
            label = { scriptLabel(it) },
            onSelect = actions.onScript,
            enabled = state.ocr !is JobState.Running,
            modifier = Modifier.fillMaxWidth(),
        )
        when (val job = state.ocr) {
            is JobState.Running -> JobProgressCard(job.progress, actions.onCancel)
            is JobState.Success -> TextResult(job.value.text, job.value.pageCount, actions)
            else -> {
                if (job is JobState.Failed) ErrorCard(job.error, onRetry = actions.onRecognize)
                if (job is JobState.Cancelled) Text(stringResource(CoreR.string.job_cancelled))
                PrimaryActionButton(
                    stringResource(R.string.scan_recognize),
                    onClick = actions.onRecognize,
                    enabled = state.canRecognize,
                    // A fresh pick from storage scrolls here, so the next step is on screen.
                    modifier = Modifier
                        .revealWhenReady(state.ocrFiles.takeIf { it.isNotEmpty() }?.joinToString { it.uri })
                        .testTag("scan_recognize"),
                )
            }
        }
        // More languages, auto-detect, searchable PDF and Word export live on the text recognition screen.
        if (state.ocrSourceUris.isNotEmpty()) {
            OutlinedButton(
                onClick = { onOpenOcr(state.ocrSourceUris) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimens.MinTouchTarget)
                    .testTag("scan_open_ocr"),
            ) { Text(stringResource(R.string.scan_open_ocr)) }
        }
    }
}

/** What was picked from storage, right under the card that picked it, and what to tap next. */
@Composable
private fun SelectedFilesCard(names: List<String>) {
    OutlinedCard(Modifier.fillMaxWidth().testTag("scan_selected")) {
        Column(Modifier.padding(Dimens.SpaceM), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.scan_selected_title),
                    Modifier.padding(start = Dimens.SpaceS),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            names.take(MAX_SELECTED_LISTED).forEach { name ->
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                    modifier = Modifier.testTag("scan_selected_name"),
                )
            }
            if (names.size > MAX_SELECTED_LISTED) {
                Text(
                    pluralStringResource(R.plurals.scan_ocr_files, names.size, names.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                stringResource(R.string.scan_selected_next),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val MAX_SELECTED_LISTED = 5

@Composable
private fun TextResult(text: String, pageCount: Int, actions: ScanActions) {
    Text(
        pluralStringResource(R.plurals.scan_text_result, pageCount, pageCount),
        style = MaterialTheme.typography.titleSmall,
    )
    Card(Modifier.fillMaxWidth()) {
        SelectionContainer {
            Text(
                text.ifBlank {
                    stringResource(R.string.scan_no_text)
                },
                Modifier.padding(Dimens.SpaceM),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    if (text.isNotBlank()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            FilledTonalButton(onClick = {
                actions.onCopyText(text)
            }, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
                Text(stringResource(R.string.scan_copy))
            }
            OutlinedButton(onClick = {
                actions.onShareText(text)
            }, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
                Text(stringResource(R.string.scan_share_text))
            }
        }
    }
}

@Composable
private fun scriptLabel(script: OcrScript): String = stringResource(
    when (script) {
        OcrScript.AUTO -> R.string.scan_script_AUTO
        OcrScript.LATIN -> R.string.scan_script_LATIN
        OcrScript.DEVANAGARI -> R.string.scan_script_DEVANAGARI
        OcrScript.CHINESE -> R.string.scan_script_CHINESE
        OcrScript.JAPANESE -> R.string.scan_script_JAPANESE
        OcrScript.KOREAN -> R.string.scan_script_KOREAN
    },
)

/** Clip data for OCR text. Marked sensitive so Android 13+ hides it from the clipboard preview. */
internal fun sensitiveClip(text: String): ClipData = ClipData.newPlainText("text", text).apply {
    description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
}

// ClipDescription.EXTRA_IS_SENSITIVE is API 33; the literal key is honoured there and ignored below.
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
private const val MAX_SCAN_PAGES = 20

@AllPreviews
@Composable
private fun ScanPreview() {
    MffTheme(dynamicColor = false) {
        ScanScreen(
            ScanUiState(),
            ScanActions({}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}),
        )
    }
}

private val SCANNER_UNAVAILABLE = AppError.FeatureUnavailable(AppError.Feature.DOCUMENT_SCANNER)

/**
 * The scanner and its camera belong to Google Play services, which asks for the camera itself; Mr File Fixit has
 * no camera permission to ask for. When the scanner cannot start (camera blocked, Play services disabled or out
 * of date), this opens Play services' own settings, where the camera can be allowed.
 */
@Composable
private fun ScannerSettingsHint() {
    val context = LocalContext.current
    Text(
        stringResource(R.string.scan_camera_settings_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(
        onClick = {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$PLAY_SERVICES".toUri())
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        },
        modifier = Modifier.testTag("scan_camera_settings"),
    ) { Text(stringResource(R.string.scan_camera_settings)) }
}

private const val PLAY_SERVICES = "com.google.android.gms"

/** True only when Google Play services is installed but switched off, which its settings page can fix. */
private fun playServicesDisabled(context: Context): Boolean = runCatching {
    !context.packageManager.getApplicationInfo(PLAY_SERVICES, 0).enabled
}.getOrDefault(false)
