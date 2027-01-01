package com.mrfilefixit.feature.files.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.viewer.ViewableKind
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.CenteredEmptyState
import com.mrfilefixit.core.ui.components.ErrorCard
import com.mrfilefixit.core.ui.components.JobProgressCard
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.components.UriImage
import com.mrfilefixit.core.ui.components.ZoomableContent
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.files.R

/** Where the viewer's shortcut button sends the file. */
enum class ViewerTool { IMAGE_TOOLS, PDF_TOOLS }

class ViewerActions(
    val onBack: () -> Unit,
    val onShare: () -> Unit,
    val onOpenTool: (ViewerTool) -> Unit,
    val onRetry: () -> Unit,
    val onCancel: () -> Unit,
)

/**
 * The offline viewer: PDF pages (also Word, PowerPoint and Excel, shown through their PDF), pictures with
 * pinch-to-zoom,
 * and plain text. The top bar has Share, night reading for PDFs, and a shortcut into Image tools or PDF tools.
 */
@Composable
fun ViewerScreen(state: ViewerUiState, actions: ViewerActions) {
    var night by rememberSaveable { mutableStateOf(false) }
    val content = state.content
    val tool = when (state.kind) {
        ViewableKind.IMAGE -> ViewerTool.IMAGE_TOOLS
        ViewableKind.PDF, ViewableKind.WORD, ViewableKind.SLIDES, ViewableKind.SHEET -> ViewerTool.PDF_TOOLS
        else -> null
    }
    ToolScaffold(
        title = state.file?.displayName ?: stringResource(R.string.viewer_title),
        onBack = actions.onBack,
        modifier = Modifier.testTag("viewer"),
        actions = {
            if (content is ViewerContent.Pdf) {
                IconButton(onClick = { night = !night }, modifier = Modifier.testTag("viewer_night")) {
                    Icon(
                        if (night) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = stringResource(if (night) R.string.viewer_day else R.string.viewer_night),
                    )
                }
            }
            if (state.file != null) {
                IconButton(onClick = actions.onShare) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(CoreR.string.action_share))
                }
            }
        },
        bottomBar = {
            if (tool != null && content != null) {
                TextButton(
                    onClick = { actions.onOpenTool(tool) },
                    modifier = Modifier.fillMaxWidth().padding(Dimens.SpaceS).testTag("viewer_open_tool"),
                ) {
                    Icon(
                        if (tool == ViewerTool.IMAGE_TOOLS) Icons.Filled.Edit else Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                    )
                    Text(
                        stringResource(
                            if (tool == ViewerTool.IMAGE_TOOLS) {
                                R.string.viewer_edit_image
                            } else {
                                R.string.viewer_pdf_tools
                            },
                        ),
                        modifier = Modifier.padding(start = Dimens.SpaceS),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val job = state.job) {
                is JobState.Running, JobState.Idle -> CenteredEmptyState {
                    if (state.kind?.conversion != null) {
                        Text(stringResource(R.string.viewer_preparing), style = MaterialTheme.typography.bodyLarge)
                    }
                    JobProgressCard((job as? JobState.Running)?.progress, actions.onCancel)
                }
                is JobState.Failed -> Column(Modifier.padding(Dimens.ScreenPadding)) {
                    ErrorCard(job.error, onRetry = actions.onRetry)
                }
                JobState.Cancelled -> CenteredEmptyState {
                    TextButton(onClick = actions.onRetry) { Text(stringResource(CoreR.string.action_retry)) }
                }
                is JobState.Success -> when (val c = job.value) {
                    is ViewerContent.Pdf -> Column(Modifier.fillMaxSize()) {
                        if (c.converted) {
                            Text(
                                stringResource(R.string.viewer_converted_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = Dimens.ScreenPadding,
                                    vertical = Dimens.SpaceXs,
                                ),
                            )
                        }
                        PdfPagesViewer(c.uri, night, Modifier.weight(1f))
                    }
                    is ViewerContent.Image -> ZoomableContent(Modifier.fillMaxSize().testTag("viewer_image")) {
                        UriImage(
                            c.uri,
                            state.file?.displayName,
                            maxDecodePx = IMAGE_DECODE_PX,
                            oversample = IMAGE_OVERSAMPLE,
                        )
                    }
                    is ViewerContent.Text -> TextContent(c)
                }
            }
        }
    }
}

@Composable
private fun TextContent(content: ViewerContent.Text) {
    SelectionContainer(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Dimens.ScreenPadding)
                .testTag("viewer_text"),
        ) {
            Text(content.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            if (content.truncated) {
                Text(
                    stringResource(R.string.viewer_text_truncated),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Dimens.SpaceM).align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

/** Pictures are decoded at twice the screen size (up to 4096 px) so zoomed detail stays sharp. */
private const val IMAGE_DECODE_PX = 4096
private const val IMAGE_OVERSAMPLE = 2f
