package com.mrfilefixit.feature.image.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.domain.image.ColourFill
import com.mrfilefixit.core.domain.image.EraseStroke
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.SegmentedChoice
import com.mrfilefixit.core.ui.components.windowHeight
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.thumbnail.ThumbnailCache
import com.mrfilefixit.feature.image.R
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Erase object: the photo with a paint layer on top, in two modes.
 *
 * - **Auto erase** (unchanged): painting marks what should go (shown in red); the live preview above shows it
 *   filled in from the surroundings.
 * - **Fill with colour**: the eyedropper picks a colour from a clean spot next to the object (a magnifier above
 *   the finger shows the exact pixels), and the brush paints it over the object with a soft edge, adjustable blend
 *   and the spot's own grain, so a tattoo on skin can be covered with the skin's colour.
 *
 * Pinch with two fingers to zoom and move the photo; one finger paints or picks. Undo, Redo and Reset work on the
 * stroke list, never on pixels, and the saved photo applies the same strokes at full resolution. Everything runs
 * on the phone.
 */
@Composable
internal fun EraseOptionsCard(state: ImageToolUiState, actions: ImageToolActions, modifier: Modifier = Modifier) {
    val erase = state.options.erase
    val file = state.files.firstOrNull()
    val info = state.firstInfo
    var picking by remember { mutableStateOf(false) }
    // Fill with colour needs a colour first: until one is picked, a touch on the photo picks.
    val eyedropper = erase.mode == EraseMode.COLOUR && (picking || erase.colour == null)
    SectionCard(modifier) {
        SectionHeader(stringResource(R.string.image_erase_title))
        SegmentedChoice(
            options = EraseMode.entries,
            selected = erase.mode,
            label = { modeLabel(it) },
            onSelect = { mode -> actions.editErase { it.copy(mode = mode) } },
        )
        val hint = when {
            erase.mode == EraseMode.AUTO -> R.string.image_erase_hint
            eyedropper -> R.string.image_erase_picking
            else -> R.string.image_erase_color_hint
        }
        Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
        if (state.files.size > 1) {
            Text(stringResource(R.string.image_erase_single_only), color = MaterialTheme.colorScheme.error)
        } else if (file != null && info != null) {
            PaintArea(
                uri = file.uri,
                aspect = info.width.toFloat() / info.height.coerceAtLeast(1),
                strokes = erase.strokes,
                radius = erase.brushRadius,
                eyedropper = eyedropper,
                onStroke = { points -> actions.editErase { e -> e.strokeFor(points)?.let(e::withStroke) ?: e } },
                onSample = { sample ->
                    picking = false
                    actions.editErase { it.copy(colour = sample) }
                },
            )
            Text(
                stringResource(R.string.image_erase_zoom_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (erase.mode == EraseMode.AUTO) {
                Text(stringResource(R.string.image_erase_brush), style = MaterialTheme.typography.labelLarge)
                SegmentedChoice(
                    options = EraseBrush.entries,
                    selected = erase.brush,
                    label = { brushLabel(it) },
                    onSelect = { brush -> actions.editErase { it.copy(brush = brush) } },
                )
            } else {
                ColourControls(erase, picking = eyedropper, onPick = { picking = true }, actions = actions)
            }
            HistoryButtons(erase, actions)
            Text(
                stringResource(R.string.image_erase_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The picked colour's swatch with Pick / Re-sample, then brush size, blend and edge softness. */
@Composable
private fun ColourControls(erase: EraseOptions, picking: Boolean, onPick: () -> Unit, actions: ImageToolActions) {
    val colour = erase.colour
    Row(
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val swatchLabel = stringResource(R.string.image_erase_selected_color)
        Box(
            Modifier
                .size(SWATCH.dp)
                .clip(CircleShape)
                .background(colour?.let { Color(it.argb) } ?: MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .semantics { contentDescription = swatchLabel }
                .testTag("erase_swatch"),
        )
        Text(
            if (colour == null) stringResource(R.string.image_erase_no_color) else swatchLabel,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onPick,
            enabled = !picking,
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_pick_color"),
        ) {
            Icon(Icons.Filled.Colorize, contentDescription = null)
            Text(
                stringResource(if (colour == null) R.string.image_erase_pick_color else R.string.image_erase_resample),
                Modifier.padding(start = Dimens.SpaceS),
            )
        }
    }
    val span = EraseOptions.MAX_COLOUR_RADIUS - EraseOptions.MIN_COLOUR_RADIUS
    val sizePercent = ((erase.colourRadius - EraseOptions.MIN_COLOUR_RADIUS) / span * PERCENT).roundToInt()
    Text(stringResource(R.string.image_erase_brush_size, sizePercent), style = MaterialTheme.typography.labelLarge)
    Slider(
        value = erase.colourRadius,
        onValueChange = { v -> actions.editErase { it.copy(colourRadius = v) } },
        valueRange = EraseOptions.MIN_COLOUR_RADIUS..EraseOptions.MAX_COLOUR_RADIUS,
        modifier = Modifier.testTag("erase_brush_size"),
    )
    Text(
        stringResource(R.string.image_erase_blend, (erase.opacity * PERCENT).roundToInt()),
        style = MaterialTheme.typography.labelLarge,
    )
    Slider(
        value = erase.opacity,
        onValueChange = { v -> actions.editErase { it.copy(opacity = v) } },
        valueRange = MIN_BLEND..1f,
        modifier = Modifier.testTag("erase_blend"),
    )
    Text(
        stringResource(R.string.image_erase_softness, (erase.softness * PERCENT).roundToInt()),
        style = MaterialTheme.typography.labelLarge,
    )
    Slider(
        value = erase.softness,
        onValueChange = { v -> actions.editErase { it.copy(softness = v) } },
        valueRange = 0f..1f,
        modifier = Modifier.testTag("erase_softness"),
    )
}

@Composable
private fun HistoryButtons(erase: EraseOptions, actions: ImageToolActions) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        OutlinedButton(
            onClick = { actions.editErase { it.undo() } },
            enabled = erase.canUndo,
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_undo"),
        ) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
            Text(stringResource(R.string.image_erase_undo), Modifier.padding(start = Dimens.SpaceS))
        }
        OutlinedButton(
            onClick = { actions.editErase { it.redoLast() } },
            enabled = erase.canRedo,
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_redo"),
        ) {
            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null)
            Text(stringResource(R.string.image_erase_redo), Modifier.padding(start = Dimens.SpaceS))
        }
        OutlinedButton(
            onClick = { actions.editErase { it.reset() } },
            enabled = erase.canUndo || erase.canRedo,
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_clear"),
        ) {
            Icon(Icons.Filled.Clear, contentDescription = null)
            Text(stringResource(CoreR.string.action_clear_all), Modifier.padding(start = Dimens.SpaceS))
        }
    }
}

/**
 * The photo with the strokes on top, pinch-zoomable. Every touch goes through the same two steps: the screen
 * point is taken back through the zoom ([unzoom]) and then through the rectangle the photo is drawn in
 * ([fittedRect], the same maths as ContentScale.Fit), so paint and eyedropper land exactly under the finger at
 * any zoom, pan and photo shape. The photo is the upright decode (EXIF rotation applied), the same orientation the
 * strokes are stored and processed in.
 */
@Suppress("LongParameterList", "LongMethod")
@Composable
private fun PaintArea(
    uri: String,
    aspect: Float,
    strokes: List<EraseStroke>,
    radius: Float,
    eyedropper: Boolean,
    onStroke: (List<Float>) -> Unit,
    onSample: (ColourFill.Sample) -> Unit,
) {
    val context = LocalContext.current
    val bitmap: Bitmap? by produceState<Bitmap?>(ThumbnailCache.get(uri, EDIT_PX), uri) {
        value = ThumbnailCache.load(context, uri, EDIT_PX)
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var zoom by remember(uri) { mutableStateOf(ViewZoom.NONE) }
    var loupeAt by remember { mutableStateOf<Offset?>(null) }
    val currentRadius by rememberUpdatedState(radius)
    val currentAspect by rememberUpdatedState(aspect)
    val picking by rememberUpdatedState(eyedropper)
    val emit by rememberUpdatedState(onStroke)
    val sampled by rememberUpdatedState(onSample)
    val source by rememberUpdatedState(bitmap)
    val autoPaint = MaterialTheme.colorScheme.error.copy(alpha = PAINT_ALPHA)
    val loupeRing = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val loupeRadius = with(density) { LOUPE_RADIUS.dp.toPx() }
    val loupeLift = with(density) { LOUPE_LIFT.dp.toPx() }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = windowHeight() * PAINT_MAX_HEIGHT_FRACTION),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .aspectRatio(aspect.coerceIn(MIN_ASPECT, MAX_ASPECT), matchHeightConstraintsFirst = aspect < 1f)
                .clip(RoundedCornerShape(Dimens.ButtonCorner))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag("erase_canvas"),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val box = size
                            fun toPicture(p: Offset) = normalised(zoom.unzoom(p), fittedRect(box, currentAspect))
                            var multi = false
                            var last = down.position
                            if (picking) loupeAt = down.position else current = listOf(toPicture(down.position))
                            down.consume()
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    if (!multi) {
                                        multi = true
                                        current = emptyList()
                                        loupeAt = null
                                    }
                                    zoom = zoom.transformed(
                                        event.calculateCentroid(),
                                        event.calculatePan(),
                                        event.calculateZoom(),
                                        box,
                                    )
                                    event.changes.forEach { it.consume() }
                                } else if (!multi && pressed.size == 1) {
                                    val p = pressed.first().position
                                    last = p
                                    if (picking) {
                                        loupeAt = p
                                    } else {
                                        val next = toPicture(p)
                                        val prev = current.lastOrNull()
                                        if (prev == null || hypot(next.x - prev.x, next.y - prev.y) > MIN_STEP) {
                                            current = current + next
                                        }
                                    }
                                    pressed.first().consume()
                                }
                            } while (event.changes.any { it.pressed })
                            if (!multi) {
                                if (picking) {
                                    val at = toPicture(last)
                                    source?.let { sampled(sampleAt(it, at)) }
                                } else if (current.isNotEmpty()) {
                                    emit(current.flatMap { listOf(it.x, it.y) })
                                }
                            }
                            current = emptyList()
                            loupeAt = null
                        }
                    },
            ) {
                val box = IntSize(size.width.toInt(), size.height.toInt())
                val rect = fittedRect(box, aspect)
                withTransform({
                    translate(zoom.offsetX, zoom.offsetY)
                    scale(zoom.scale, zoom.scale, pivot = Offset.Zero)
                }) {
                    image?.let { drawPicture(it, rect) }
                    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                        strokes.forEach { stroke ->
                            val points =
                                stroke.points.chunked(2).filter { it.size == 2 }.map { Offset(it[0], it[1]) }
                            val colour = stroke.fill?.let { Color(it.argb).copy(alpha = it.opacity) } ?: autoPaint
                            drawStroke(points, stroke.radius, colour, rect)
                        }
                        if (current.isNotEmpty()) drawStroke(current, currentRadius, autoPaint, rect)
                    }
                }
                val finger = loupeAt
                if (finger != null && image != null) {
                    drawLoupe(image, finger, zoom, rect, loupeRadius, loupeLift, loupeRing)
                }
            }
        }
    }
}

/** The pinch zoom of the paint area: content point c is drawn at c * [scale] + offset. */
internal data class ViewZoom(val scale: Float, val offsetX: Float, val offsetY: Float) {
    /** The unzoomed content point under the screen point [p]. */
    fun unzoom(p: Offset): Offset = Offset((p.x - offsetX) / scale, (p.y - offsetY) / scale)

    /**
     * After a pinch: zoomed by [factor] around [centroid] and moved by [pan], kept between 1x and [MAX_ZOOM] and
     * clamped so the content always covers the [box] (no empty margins after panning).
     */
    fun transformed(centroid: Offset, pan: Offset, factor: Float, box: IntSize): ViewZoom {
        val newScale = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val applied = newScale / scale
        val x = centroid.x - (centroid.x - offsetX) * applied + pan.x
        val y = centroid.y - (centroid.y - offsetY) * applied + pan.y
        val minX = box.width - box.width * newScale
        val minY = box.height - box.height * newScale
        return ViewZoom(newScale, x.coerceIn(minX, 0f), y.coerceIn(minY, 0f))
    }

    companion object {
        val NONE = ViewZoom(1f, 0f, 0f)
        const val MAX_ZOOM = 6f
    }
}

/** The colour at normalised point [at] of [bitmap] (an upright decode of the photo), from a small patch. */
internal fun sampleAt(bitmap: Bitmap, at: Offset): ColourFill.Sample {
    val w = bitmap.width
    val h = bitmap.height
    val (cx, cy) = bitmapPixel(at, w, h)
    val r = ColourFill.SAMPLE_RADIUS
    val left = (cx - r).coerceAtLeast(0)
    val top = (cy - r).coerceAtLeast(0)
    val right = (cx + r).coerceAtMost(w - 1)
    val bottom = (cy + r).coerceAtMost(h - 1)
    val pw = right - left + 1
    val ph = bottom - top + 1
    val patch = IntArray(pw * ph)
    bitmap.getPixels(patch, 0, pw, left, top, pw, ph)
    return ColourFill.sample(patch, pw, ph, cx - left, cy - top)
}

/** The pixel of a [width] x [height] bitmap under normalised point [at] (pixel centres at +0.5). */
internal fun bitmapPixel(at: Offset, width: Int, height: Int): Pair<Int, Int> =
    (at.x * width).toInt().coerceIn(0, width - 1) to (at.y * height).toInt().coerceIn(0, height - 1)

private fun DrawScope.drawPicture(image: ImageBitmap, rect: Rect) {
    drawImage(
        image,
        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
        dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
    )
}

/**
 * The magnifier: a circle lifted above the finger (so the thumb does not hide it) showing the photo around the
 * spot at [LOUPE_MAGNIFY] times the current zoom, with a crosshair and a box the size of the sampled patch.
 */
@Suppress("LongParameterList")
private fun DrawScope.drawLoupe(
    image: ImageBitmap,
    finger: Offset,
    zoom: ViewZoom,
    rect: Rect,
    radius: Float,
    lift: Float,
    ring: Color,
) {
    val at = normalised(zoom.unzoom(finger), rect)
    val centre = Offset(
        finger.x.coerceIn(radius, size.width - radius),
        (finger.y - lift).let { if (it - radius < 0f) finger.y + lift else it },
    )
    // Image pixels per screen pixel inside the loupe.
    val pxPerScreen = image.width / (rect.width * zoom.scale * LOUPE_MAGNIFY)
    val half = (radius * pxPerScreen).roundToInt().coerceAtLeast(1)
    val (bx, by) = bitmapPixel(at, image.width, image.height)
    val circle = Path().apply { addOval(Rect(centre, radius)) }
    clipPath(circle) {
        drawRect(Color.Black, Offset(centre.x - radius, centre.y - radius), Size(2 * radius, 2 * radius))
        // Source window clamped to the picture; the destination shifts with it, so the spot stays centred.
        val scale = radius / half
        val srcLeft = (bx - half).coerceAtLeast(0)
        val srcTop = (by - half).coerceAtLeast(0)
        val srcRight = (bx + half).coerceAtMost(image.width)
        val srcBottom = (by + half).coerceAtMost(image.height)
        if (srcRight > srcLeft && srcBottom > srcTop) {
            drawImage(
                image,
                srcOffset = IntOffset(srcLeft, srcTop),
                srcSize = IntSize(srcRight - srcLeft, srcBottom - srcTop),
                dstOffset = IntOffset(
                    (centre.x - radius + (srcLeft - (bx - half)) * scale).roundToInt(),
                    (centre.y - radius + (srcTop - (by - half)) * scale).roundToInt(),
                ),
                dstSize = IntSize(
                    ((srcRight - srcLeft) * scale).roundToInt(),
                    ((srcBottom - srcTop) * scale).roundToInt(),
                ),
            )
        }
    }
    drawCircle(ring, radius, centre, style = Stroke(width = LOUPE_RING))
    val patch = (2 * ColourFill.SAMPLE_RADIUS + 1) / pxPerScreen
    drawRect(Color.White, centre - Offset(patch / 2, patch / 2), Size(patch, patch), style = Stroke(LOUPE_LINE))
    drawLine(Color.White, centre - Offset(radius, 0f), centre - Offset(patch, 0f), LOUPE_LINE)
    drawLine(Color.White, centre + Offset(patch, 0f), centre + Offset(radius, 0f), LOUPE_LINE)
    drawLine(Color.White, centre - Offset(0f, radius), centre - Offset(0f, patch), LOUPE_LINE)
    drawLine(Color.White, centre + Offset(0f, patch), centre + Offset(0f, radius), LOUPE_LINE)
}

private fun ImageToolActions.editErase(transform: (EraseOptions) -> EraseOptions) =
    onOptions { it.copy(erase = transform(it.erase)) }

/** Where a picture of [aspect] (width / height) is drawn inside [box] when scaled to fit and centred. */
internal fun fittedRect(box: IntSize, aspect: Float): Rect {
    val w = box.width.toFloat().coerceAtLeast(1f)
    val h = box.height.toFloat().coerceAtLeast(1f)
    val safe = aspect.takeIf { it.isFinite() && it > 0f } ?: (w / h)
    return if (w / h > safe) {
        val drawnW = h * safe
        Rect((w - drawnW) / 2f, 0f, (w + drawnW) / 2f, h)
    } else {
        val drawnH = w / safe
        Rect(0f, (h - drawnH) / 2f, w, (h + drawnH) / 2f)
    }
}

/** A touch at [point] as a share (0..1) of the picture drawn in [image]; touches beside it clamp to its edge. */
internal fun normalised(point: Offset, image: Rect): Offset = Offset(
    ((point.x - image.left) / image.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
    ((point.y - image.top) / image.height.coerceAtLeast(1f)).coerceIn(0f, 1f),
)

private fun DrawScope.drawStroke(points: List<Offset>, radius: Float, color: Color, image: Rect) {
    // Same radius rule as ObjectErase.rasterize: a share of the picture's shorter side.
    val side = min(image.width, image.height)
    val r = radius * side
    val scaled = points.map { Offset(image.left + it.x * image.width, image.top + it.y * image.height) }
    if (scaled.isEmpty()) return
    if (scaled.size == 1) {
        drawCircle(color, r, scaled.first())
        return
    }
    val path = Path().apply {
        moveTo(scaled.first().x, scaled.first().y)
        scaled.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(path, color, style = Stroke(width = 2 * r, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun brushLabel(brush: EraseBrush): String = stringResource(
    when (brush) {
        EraseBrush.SMALL -> R.string.image_erase_brush_small
        EraseBrush.MEDIUM -> R.string.image_erase_brush_medium
        EraseBrush.LARGE -> R.string.image_erase_brush_large
    },
)

@Composable
private fun modeLabel(mode: EraseMode): String = stringResource(
    when (mode) {
        EraseMode.AUTO -> R.string.image_erase_mode_auto
        EraseMode.COLOUR -> R.string.image_erase_mode_color
    },
)

private const val PAINT_ALPHA = 0.5f
private const val PAINT_MAX_HEIGHT_FRACTION = 0.55f
private const val MIN_ASPECT = 0.3f
private const val MAX_ASPECT = 3f
private const val MIN_STEP = 0.002f

/** The photo is decoded at this long side for painting and the eyedropper (sharp when zoomed in). */
private const val EDIT_PX = 1600
private const val SWATCH = 40
private const val PERCENT = 100f
private const val MIN_BLEND = 0.2f
private const val LOUPE_RADIUS = 52
private const val LOUPE_LIFT = 96
private const val LOUPE_MAGNIFY = 4f
private const val LOUPE_RING = 6f
private const val LOUPE_LINE = 2f
