package com.mrfilefixit.feature.files.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.ui.components.ErrorCard
import com.mrfilefixit.core.ui.components.PdfPageSource
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.files.R
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Opening state of a PDF for the viewer. */
private sealed interface PdfOpen {
    data object Opening : PdfOpen

    data object Failed : PdfOpen

    data class Ready(val source: PdfPageSource) : PdfOpen
}

/**
 * A PDF, one page under the other, rendered one page at a time with the platform PdfRenderer: only the pages on
 * screen (and one either side) hold a bitmap. Pinch to zoom (1x to 4x, the pages are re-rendered sharp at the new
 * width), double-tap for 2x and back, drag sideways when zoomed. The bar below jumps to any page; [night] shows the
 * pages inverted for reading in the dark.
 */
@Composable
internal fun PdfPagesViewer(uri: String, night: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val open by produceState<PdfOpen>(PdfOpen.Opening, uri) {
        val source = PdfPageSource.open(context, uri)
        value = if (source == null) PdfOpen.Failed else PdfOpen.Ready(source)
        awaitDispose { source?.close() }
    }
    when (val o = open) {
        PdfOpen.Opening -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        PdfOpen.Failed -> Box(modifier.fillMaxSize().padding(Dimens.ScreenPadding)) {
            ErrorCard(AppError.CorruptFile, onRetry = null)
        }
        is PdfOpen.Ready -> Pages(o.source, night, modifier)
    }
}

@Composable
private fun Pages(source: PdfPageSource, night: Boolean, modifier: Modifier) {
    val listState = rememberLazyListState()
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var jumpOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val transform = rememberTransformableState { change, _, _ -> zoom = (zoom * change).coerceIn(1f, MAX_ZOOM) }
    val background = if (night) Color(NIGHT_BACKGROUND) else MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(background)
                // Pinch only: one finger keeps scrolling the pages.
                .transformable(transform, canPan = { false })
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else DOUBLE_TAP_ZOOM })
                }
                .testTag("pdf_viewer"),
        ) {
            val pageWidth = maxWidth * zoom
            val horizontal = rememberScrollState()
            Box(Modifier.fillMaxSize().horizontalScroll(horizontal, enabled = zoom > 1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.width(pageWidth).fillMaxSize(),
                    contentPadding = PaddingValues(vertical = Dimens.SpaceS),
                    verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                ) {
                    items(source.pageCount, key = { it }) { index ->
                        PageImage(source, index, zoom, night)
                    }
                }
            }
        }
        PageBar(
            listState = listState,
            pageCount = source.pageCount,
            onJump = { page -> scope.launch { listState.scrollToItem(page) } },
            onOpenJump = { jumpOpen = true },
        )
    }
    if (jumpOpen) {
        GoToPageDialog(
            pageCount = source.pageCount,
            onGo = { page ->
                jumpOpen = false
                scope.launch { listState.scrollToItem(page) }
            },
            onDismiss = { jumpOpen = false },
        )
    }
}

@Composable
private fun PageImage(source: PdfPageSource, index: Int, zoom: Float, night: Boolean) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceS)) {
        // Re-render only when the zoom moves by a visible step, not on every frame of the pinch.
        val step = (zoom * ZOOM_STEPS).roundToInt() / ZOOM_STEPS
        val widthPx = with(density) { (maxWidth.toPx() * step / zoom).roundToInt() }.coerceIn(1, MAX_RENDER_PX)
        val aspect by produceState(DEFAULT_ASPECT, source, index) { value = source.aspect(index) ?: DEFAULT_ASPECT }
        val bitmap by produceState<ImageBitmap?>(null, source, index, widthPx) { value = source.render(index, widthPx) }
        val label = stringResource(R.string.viewer_page, index + 1, source.pageCount)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .background(if (night) Color.Black else Color.White)
                .semantics { contentDescription = label },
        ) {
            bitmap?.let {
                Image(
                    it,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    colorFilter = if (night) NightFilter else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PageBar(listState: LazyListState, pageCount: Int, onJump: (Int) -> Unit, onOpenJump: () -> Unit) {
    var current by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect { current = it }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onOpenJump, modifier = Modifier.testTag("pdf_viewer_page")) {
            Text(stringResource(R.string.viewer_page, current + 1, pageCount))
        }
        if (pageCount > 1) {
            var dragging by remember { mutableStateOf<Float?>(null) }
            Slider(
                value = dragging ?: current.toFloat(),
                onValueChange = { value ->
                    dragging = value
                    onJump(value.roundToInt())
                },
                onValueChangeFinished = { dragging = null },
                valueRange = 0f..(pageCount - 1).toFloat(),
                modifier = Modifier.weight(1f).padding(start = Dimens.SpaceS),
            )
        }
    }
}

@Composable
private fun GoToPageDialog(pageCount: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val page = text.toIntOrNull()?.takeIf { it in 1..pageCount }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_go_to_page)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter(Char::isDigit).take(PAGE_DIGITS) },
                label = { Text(stringResource(R.string.viewer_page_number, pageCount)) },
                singleLine = true,
                isError = text.isNotEmpty() && page == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { page?.let { onGo(it - 1) } }, enabled = page != null) {
                Text(stringResource(R.string.viewer_go))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Inverts the page (white paper becomes black, black text white) for reading at night. */
private val NightFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2f
private const val ZOOM_STEPS = 2f
private const val MAX_RENDER_PX = 2048
private const val DEFAULT_ASPECT = 1f / 1.414f
private const val PAGE_DIGITS = 5
private const val NIGHT_BACKGROUND = 0xFF121212
