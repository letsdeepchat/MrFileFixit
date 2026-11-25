package com.mrfilefixit.feature.image.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import com.mrfilefixit.core.domain.image.EraseStroke
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.SegmentedChoice
import com.mrfilefixit.core.ui.components.UriImage
import com.mrfilefixit.core.ui.components.windowHeight
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.image.R
import kotlin.math.hypot
import kotlin.math.min

/**
 * Erase object: the photo with a paint layer on top. Painting marks what should go (shown in red); the live
 * preview above shows the photo with it filled in from the surroundings. Everything runs on the phone.
 */
@Composable
internal fun EraseOptionsCard(state: ImageToolUiState, actions: ImageToolActions, modifier: Modifier = Modifier) {
    val erase = state.options.erase
    val file = state.files.firstOrNull()
    val info = state.firstInfo
    SectionCard(modifier) {
        SectionHeader(stringResource(R.string.image_erase_title))
        Text(stringResource(R.string.image_erase_hint), style = MaterialTheme.typography.bodyMedium)
        if (state.files.size > 1) {
            Text(stringResource(R.string.image_erase_single_only), color = MaterialTheme.colorScheme.error)
        } else if (file != null && info != null) {
            PaintArea(
                uri = file.uri,
                aspect = info.width.toFloat() / info.height.coerceAtLeast(1),
                strokes = erase.strokes,
                radius = erase.brush.radius,
                onStroke = { stroke -> actions.editErase { it.copy(strokes = it.strokes + stroke) } },
            )
            Text(stringResource(R.string.image_erase_brush), style = MaterialTheme.typography.labelLarge)
            SegmentedChoice(
                options = EraseBrush.entries,
                selected = erase.brush,
                label = { brushLabel(it) },
                onSelect = { brush -> actions.editErase { it.copy(brush = brush) } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                OutlinedButton(
                    onClick = { actions.editErase { it.copy(strokes = it.strokes.dropLast(1)) } },
                    enabled = erase.strokes.isNotEmpty(),
                    modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_undo"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null)
                    Text(stringResource(R.string.image_erase_undo), Modifier.padding(start = Dimens.SpaceS))
                }
                OutlinedButton(
                    onClick = { actions.editErase { it.copy(strokes = emptyList()) } },
                    enabled = erase.strokes.isNotEmpty(),
                    modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("erase_clear"),
                ) {
                    Icon(Icons.Filled.Clear, contentDescription = null)
                    Text(stringResource(CoreR.string.action_clear_all), Modifier.padding(start = Dimens.SpaceS))
                }
            }
            Text(
                stringResource(R.string.image_erase_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The photo with the strokes on top. Touches are mapped through the rectangle the photo is actually drawn in
 * ([fittedRect], the same maths as ContentScale.Fit), not through the canvas box, so the mask lands exactly where
 * the finger was even for panoramas or tall screenshots whose shape the box cannot match.
 */
@Composable
private fun PaintArea(
    uri: String,
    aspect: Float,
    strokes: List<EraseStroke>,
    radius: Float,
    onStroke: (EraseStroke) -> Unit,
) {
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val currentRadius by rememberUpdatedState(radius)
    val currentAspect by rememberUpdatedState(aspect)
    val emit by rememberUpdatedState(onStroke)
    val paint = MaterialTheme.colorScheme.error.copy(alpha = PAINT_ALPHA)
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
            UriImage(uri, stringResource(CoreR.string.preview_original))
            Canvas(
                Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures { point ->
                            val at = normalised(point, fittedRect(size, currentAspect))
                            emit(EraseStroke(listOf(at.x, at.y), currentRadius))
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { point ->
                                current = listOf(normalised(point, fittedRect(size, currentAspect)))
                            },
                            onDrag = { change, _ ->
                                val next = normalised(change.position, fittedRect(size, currentAspect))
                                val last = current.lastOrNull()
                                if (last == null || hypot(next.x - last.x, next.y - last.y) > MIN_STEP) {
                                    current = current + next
                                }
                                change.consume()
                            },
                            onDragEnd = {
                                if (current.isNotEmpty()) {
                                    emit(EraseStroke(current.flatMap { listOf(it.x, it.y) }, currentRadius))
                                }
                                current = emptyList()
                            },
                            onDragCancel = { current = emptyList() },
                        )
                    },
            ) {
                val image = fittedRect(IntSize(size.width.toInt(), size.height.toInt()), aspect)
                clipRect(image.left, image.top, image.right, image.bottom) {
                    strokes.forEach { stroke ->
                        val points = stroke.points.chunked(2).filter { it.size == 2 }.map { Offset(it[0], it[1]) }
                        drawStroke(points, stroke.radius, paint, image)
                    }
                    if (current.isNotEmpty()) drawStroke(current, radius, paint, image)
                }
            }
        }
    }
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

private const val PAINT_ALPHA = 0.5f
private const val PAINT_MAX_HEIGHT_FRACTION = 0.55f
private const val MIN_ASPECT = 0.3f
private const val MAX_ASPECT = 3f
private const val MIN_STEP = 0.004f
