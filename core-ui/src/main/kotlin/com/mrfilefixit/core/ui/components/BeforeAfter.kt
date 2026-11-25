package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mrfilefixit.core.ui.R
import com.mrfilefixit.core.ui.format.formatBytes
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.thumbnail.ThumbnailCache
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the comparison card shows under a picture. Null values are shown as "–". */
data class ImageFacts(val width: Int?, val height: Int?, val format: String?, val sizeBytes: Long?) {
    val aspect: Float? get() = if (width != null && height != null && height > 0) width.toFloat() / height else null
}

/** How the two pictures are compared. */
enum class CompareMode { SLIDER, BEFORE, AFTER }

/**
 * Before / after preview: the picked image right away, then the result next to it once there is one. With the
 * same shape on both sides, a draggable divider reveals one over the other (split-screen); otherwise (crop,
 * rotate) a toggle switches between them. A full-screen view supports pinch-to-zoom, and a small table compares
 * dimensions, format and exact file size.
 *
 * [beforeUri] and [afterUri] are `content://` or `file://` URIs. A live preview (made at a reduced size) passes
 * [showFacts] false, since its sizes are not the ones the saved file will have.
 */
@Composable
fun BeforeAfterCard(
    beforeUri: String,
    afterUri: String?,
    before: ImageFacts?,
    after: ImageFacts?,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    showFacts: Boolean = true,
) {
    val sameShape = sameShape(before?.aspect, after?.aspect)
    var mode by rememberSaveable(sameShape) {
        mutableStateOf(if (sameShape) CompareMode.SLIDER else CompareMode.AFTER)
    }
    val effectiveMode = when {
        afterUri == null -> CompareMode.BEFORE
        mode == CompareMode.SLIDER && !sameShape -> CompareMode.AFTER
        else -> mode
    }
    var fullScreen by remember { mutableStateOf(false) }
    val openLabel = stringResource(R.string.preview_open_full)
    SectionCard(modifier.testTag("before_after_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.preview_title), Modifier.weight(1f))
            IconButton(onClick = { fullScreen = true }) {
                Icon(Icons.Filled.OpenInFull, contentDescription = stringResource(R.string.preview_open_full))
            }
        }
        if (afterUri != null) {
            // Wraps instead of clipping when a translation is long.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                val modes = if (sameShape) CompareMode.entries else listOf(CompareMode.BEFORE, CompareMode.AFTER)
                modes.forEach { m ->
                    FilterChip(
                        selected = effectiveMode == m,
                        onClick = { mode = m },
                        label = { Text(modeLabel(m)) },
                        modifier = Modifier
                            .heightIn(min = Dimens.MinTouchTarget)
                            .testTag("compare_${m.name.lowercase()}"),
                    )
                }
            }
        }
        val aspect = (if (effectiveMode == CompareMode.AFTER) after?.aspect else before?.aspect)
            ?: before?.aspect ?: DEFAULT_ASPECT
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = windowHeight() * MAX_HEIGHT_SHARE),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .aspectRatio(aspect.coerceIn(MIN_ASPECT, MAX_ASPECT), matchHeightConstraintsFirst = aspect < 1f)
                    .clip(RoundedCornerShape(Dimens.ButtonCorner))
                    .checkerboard()
                    // Tapping the picture opens it full screen too; on the slider a tap moves the divider instead.
                    .then(
                        if (effectiveMode == CompareMode.SLIDER) {
                            Modifier
                        } else {
                            Modifier.clickable(onClickLabel = openLabel) { fullScreen = true }
                        },
                    ),
            ) {
                when (effectiveMode) {
                    CompareMode.SLIDER -> SplitCompare(beforeUri, afterUri ?: beforeUri)
                    CompareMode.BEFORE -> UriImage(beforeUri, stringResource(R.string.preview_before))
                    CompareMode.AFTER -> UriImage(afterUri ?: beforeUri, stringResource(R.string.preview_after))
                }
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
        if (loading) {
            Text(
                stringResource(R.string.preview_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showFacts) FactsTable(before, after.takeIf { afterUri != null })
    }
    if (fullScreen) {
        ImageLightbox(
            beforeUri = beforeUri,
            afterUri = afterUri,
            initialMode = effectiveMode,
            allowSlider = sameShape,
            onDismiss = { fullScreen = false },
        )
    }
}

/** The usual "see-through" pattern, so a cut-out with a transparent background shows as one. */
private fun Modifier.checkerboard(): Modifier = drawBehind {
    val cell = CHECKER_CELL.toPx()
    drawRect(CHECKER_LIGHT)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else cell
        while (x < size.width) {
            drawRect(CHECKER_DARK, Offset(x, y), Size(cell, cell))
            x += 2 * cell
        }
        y += cell
        row++
    }
}

/** Both pictures stacked; the "before" one is clipped to the left of a draggable divider. */
@Composable
private fun SplitCompare(beforeUri: String, afterUri: String) {
    var fraction by rememberSaveable { mutableFloatStateOf(HALF) }
    val description = stringResource(R.string.cd_compare_divider)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .testTag("compare_slider")
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { value ->
                    fraction = value.coerceIn(0f, 1f)
                    true
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    fraction = (fraction + dragAmount / size.width).coerceIn(0f, 1f)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset -> fraction = (offset.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val dividerPx = with(density) { DIVIDER_WIDTH.roundToPx() }
        val handlePx = with(density) { HANDLE_SIZE.roundToPx() }
        UriImage(afterUri, stringResource(R.string.preview_after))
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent { clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() } },
        ) {
            UriImage(beforeUri, stringResource(R.string.preview_before))
        }
        val handleOffset = (widthPx * fraction).roundToInt()
        Box(
            Modifier
                .offset { IntOffset(handleOffset - dividerPx / 2, 0) }
                .width(DIVIDER_WIDTH)
                .fillMaxHeight()
                .background(Color.White),
        )
        Surface(
            shape = CircleShape,
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(handleOffset - handlePx / 2, 0) }
                .size(HANDLE_SIZE),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.CompareArrows,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.padding(Dimens.SpaceXs),
            )
        }
        CornerLabel(stringResource(R.string.preview_before), Alignment.TopStart)
        CornerLabel(stringResource(R.string.preview_after), Alignment.TopEnd)
    }
}

@Composable
private fun CornerLabel(text: String, alignment: Alignment) {
    Box(Modifier.fillMaxSize().padding(Dimens.SpaceS), contentAlignment = alignment) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(Dimens.SpaceXs))
                .background(Color.Black.copy(alpha = LABEL_SCRIM))
                .padding(horizontal = Dimens.SpaceS, vertical = 2.dp),
        )
    }
}

/** Loads [uri] at the size it is drawn (capped), through the shared thumbnail cache. */
@Composable
fun UriImage(
    uri: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    maxDecodePx: Int = MAX_DECODE_PX,
    oversample: Float = 1f,
) {
    val context = LocalContext.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val px = with(LocalDensity.current) { (maxOf(maxWidth, maxHeight).toPx() * oversample).roundToInt() }
            .coerceIn(1, maxDecodePx)
        val image: ImageBitmap? by produceState(ThumbnailCache.get(uri, px)?.asImageBitmap(), uri, px) {
            value = ThumbnailCache.load(context, uri, px)?.asImageBitmap()
        }
        image?.let { Image(it, contentDescription, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** Original vs result: dimensions, format and exact size, side by side. */
@Composable
private fun FactsTable(before: ImageFacts?, after: ImageFacts?) {
    if (before == null && after == null) return
    val rows = listOf(
        stringResource(R.string.preview_dimensions) to { f: ImageFacts? ->
            if (f?.width != null && f.height != null) "${f.width} × ${f.height} px" else DASH
        },
        stringResource(R.string.preview_format) to { f: ImageFacts? -> f?.format ?: DASH },
    )
    FactsRow("", stringResource(R.string.preview_original), stringResource(R.string.preview_processed), header = true)
    rows.forEach { (label, value) -> FactsRow(label, value(before), if (after != null) value(after) else DASH) }
    FactsRow(
        stringResource(R.string.preview_file_size),
        before?.sizeBytes?.let { formatBytes(it) } ?: DASH,
        after?.sizeBytes?.let { formatBytes(it) } ?: DASH,
    )
}

@Composable
private fun FactsRow(label: String, original: String, result: String, header: Boolean = false) {
    val style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    val color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(original, style = style, color = color, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        Text(result, style = style, color = color, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

/** Full-screen picture with pinch-to-zoom, drag to pan and double-tap to reset. */
@Composable
fun ZoomableImageDialog(uri: String, onDismiss: () -> Unit) = ImageLightbox(beforeUri = uri, onDismiss = onDismiss)

/**
 * The app's one full-screen viewer for pictures. Pinch zooms around the fingers (1x to [MAX_ZOOM]x), drag pans
 * within the picture, double-tap resets. The picture is decoded at twice the screen size (up to
 * [LIGHTBOX_DECODE_PX]) so zoomed detail stays sharp. With an [afterUri] the Slider / Before / After choice
 * comes along; the slider's divider moves with a slider control under the picture, so one-finger drags stay pans.
 */
@Composable
fun ImageLightbox(
    beforeUri: String,
    onDismiss: () -> Unit,
    afterUri: String? = null,
    initialMode: CompareMode = CompareMode.AFTER,
    allowSlider: Boolean = true,
) {
    var mode by rememberSaveable { mutableStateOf(if (afterUri == null) CompareMode.BEFORE else initialMode) }
    if (mode == CompareMode.SLIDER && !allowSlider) mode = CompareMode.AFTER
    var fraction by rememberSaveable { mutableFloatStateOf(HALF) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize().testTag("lightbox")) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (afterUri != null) {
                        val modes =
                            if (allowSlider) CompareMode.entries else listOf(CompareMode.BEFORE, CompareMode.AFTER)
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                            modes.forEach { m ->
                                FilterChip(
                                    selected = mode == m,
                                    onClick = { mode = m },
                                    label = { Text(modeLabel(m), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier
                                        .heightIn(min = Dimens.MinTouchTarget)
                                        .testTag("lightbox_${m.name.lowercase()}"),
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("lightbox_close")) {
                        Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = Color.White)
                    }
                }
                ZoomableContent(Modifier.weight(1f).fillMaxWidth()) {
                    val hiRes = Modifier.fillMaxSize()
                    when {
                        afterUri == null || mode == CompareMode.BEFORE ->
                            LightboxImage(beforeUri, stringResource(R.string.preview_before), hiRes)
                        mode == CompareMode.AFTER ->
                            LightboxImage(afterUri, stringResource(R.string.preview_after), hiRes)
                        else -> Box(hiRes) {
                            LightboxImage(afterUri, stringResource(R.string.preview_after), Modifier.fillMaxSize())
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        clipRect(right = size.width * fraction) { this@drawWithContent.drawContent() }
                                    },
                            ) {
                                val label = stringResource(R.string.preview_before)
                                LightboxImage(beforeUri, label, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
                if (afterUri != null && mode == CompareMode.SLIDER) {
                    Slider(
                        value = fraction,
                        onValueChange = { fraction = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.ScreenPadding)
                            .testTag("lightbox_divider"),
                    )
                }
                Text(
                    stringResource(R.string.preview_zoom_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(Dimens.SpaceM),
                )
            }
        }
    }
}

@Composable
private fun LightboxImage(uri: String, description: String, modifier: Modifier) =
    UriImage(uri, description, modifier, maxDecodePx = LIGHTBOX_DECODE_PX, oversample = LIGHTBOX_OVERSAMPLE)

/** A round "open full screen" button for the top-right corner of any preview. */
@Composable
fun ExpandPreviewButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = LABEL_SCRIM),
        contentColor = Color.White,
        modifier = modifier
            .padding(Dimens.SpaceXs)
            .size(Dimens.MinTouchTarget)
            .testTag("preview_expand"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.OpenInFull, stringResource(R.string.preview_open_full), Modifier.size(EXPAND_ICON))
        }
    }
}

/**
 * Pinch, pan and double-tap-to-reset for any content. Zoom keeps the point under the fingers in place, and panning
 * stops at the content's edges. State lives in plain floats read only in the graphics layer, so gestures redraw
 * without recomposing the content.
 */
@Composable
fun ZoomableContent(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    Box(
        modifier
            .clipToBounds()
            .testTag("zoomable")
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = 1f
                        offsetX = 0f
                        offsetY = 0f
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                    val applied = newScale / scale
                    // Keep the content point under the centroid fixed: offsets are measured from the centre.
                    val cx = centroid.x - size.width / 2f
                    val cy = centroid.y - size.height / 2f
                    val maxX = (newScale - 1f) * size.width / 2f
                    val maxY = (newScale - 1f) * size.height / 2f
                    offsetX = ((offsetX - cx) * applied + cx + pan.x).coerceIn(-maxX, maxX)
                    offsetY = ((offsetY - cy) * applied + cy + pan.y).coerceIn(-maxY, maxY)
                    scale = newScale
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                },
        ) { content() }
    }
}

@Composable
private fun modeLabel(mode: CompareMode): String = stringResource(
    when (mode) {
        CompareMode.SLIDER -> R.string.preview_mode_slider
        CompareMode.BEFORE -> R.string.preview_before
        CompareMode.AFTER -> R.string.preview_after
    },
)

/** Two pictures can share a split view when their shapes match within 2%. */
fun sameShape(a: Float?, b: Float?): Boolean = a != null && b != null && abs(a - b) / a <= SAME_SHAPE_TOLERANCE

private const val DASH = "–"
private const val HALF = 0.5f
private const val DEFAULT_ASPECT = 3f / 4f
private const val MIN_ASPECT = 0.25f
private const val MAX_ASPECT = 4f
private const val MAX_HEIGHT_SHARE = 0.6f
private const val MAX_DECODE_PX = 2048
private const val MAX_ZOOM = 6f
private const val LIGHTBOX_DECODE_PX = 4096
private const val LIGHTBOX_OVERSAMPLE = 2f
private val EXPAND_ICON = 20.dp
private const val SAME_SHAPE_TOLERANCE = 0.02f
private const val LABEL_SCRIM = 0.55f
private val DIVIDER_WIDTH = 3.dp
private val HANDLE_SIZE = 44.dp
private val CHECKER_CELL = 8.dp
private val CHECKER_LIGHT = Color(0xFFFFFFFF)
private val CHECKER_DARK = Color(0xFFDADCE0)
