package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.domain.image.CropHandle
import com.mrfilefixit.core.domain.image.CropMath
import com.mrfilefixit.core.domain.image.NormalizedRect
import com.mrfilefixit.core.ui.R
import kotlin.math.abs

/**
 * The whole photo with a crop frame on top that is dragged by its corners and edges (or moved from inside). With
 * [lockAspect] null the frame is free-form ("Custom"); with an aspect (width / height of the result) corner drags
 * keep that shape and edge handles are hidden. [anchorTopLeft] pins the frame's top-left corner, for showing a
 * resize as a frame the user can drag from its bottom-right corner.
 *
 * [rect] is normalised to the upright photo; the frame and the touches are mapped through the rectangle the photo
 * is actually drawn in, so what is framed is exactly what is cut.
 */
@Suppress("LongParameterList")
@Composable
fun FreeCropBox(
    uri: String,
    imageAspect: Float,
    rect: NormalizedRect,
    onRectChange: (NormalizedRect) -> Unit,
    modifier: Modifier = Modifier,
    lockAspect: Float? = null,
    anchorTopLeft: Boolean = false,
    maxHeight: Dp = DEFAULT_MAX_HEIGHT.dp,
) {
    val current by rememberUpdatedState(rect)
    val emit by rememberUpdatedState(onRectChange)
    val lock by rememberUpdatedState(lockAspect)
    val description = stringResource(R.string.cd_crop_area)
    val frameColor = MaterialTheme.colorScheme.primary
    var active by remember { mutableStateOf<CropHandle?>(null) }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .clip(RoundedCornerShape(CANVAS_CORNER.dp))
            .background(CANVAS),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .aspectRatio(
                    imageAspect.coerceIn(MIN_ASPECT, MAX_ASPECT),
                    matchHeightConstraintsFirst = imageAspect < 1f,
                )
                .semantics { contentDescription = description }
                .testTag("free_crop_box"),
        ) {
            UriImage(uri, null)
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(imageAspect, anchorTopLeft) {
                        val slop = HANDLE_TOUCH.dp.toPx()
                        detectDragGestures(
                            onDragStart = { point ->
                                val image = fittedImageRect(boxSize(), imageAspect)
                                active = hitHandle(point, current.toFrame(image), slop, lock != null, anchorTopLeft)
                            },
                            onDragEnd = { active = null },
                            onDragCancel = { active = null },
                            onDrag = { change, drag ->
                                val handle = active ?: return@detectDragGestures
                                change.consume()
                                val image = fittedImageRect(boxSize(), imageAspect)
                                val dx = drag.x / image.width
                                val dy = drag.y / image.height
                                emit(CropMath.drag(current, handle, dx, dy, lock?.let { it / imageAspect }, MIN_SIDE))
                            },
                        )
                    },
            ) {
                val image = fittedImageRect(size, imageAspect)
                val frame = current.toFrame(image)
                // Dim everything outside the frame.
                val shade = Color.Black.copy(alpha = SHADE)
                drawRect(shade, Offset(image.left, image.top), Size(image.width, frame.top - image.top))
                drawRect(shade, Offset(image.left, frame.bottom), Size(image.width, image.bottom - frame.bottom))
                drawRect(shade, Offset(image.left, frame.top), Size(frame.left - image.left, frame.height))
                drawRect(shade, Offset(frame.right, frame.top), Size(image.right - frame.right, frame.height))
                // Rule of thirds and the frame.
                val thin = Stroke(width = 1.dp.toPx())
                for (i in 1..2) {
                    val x = frame.left + frame.width * i / THIRDS
                    val y = frame.top + frame.height * i / THIRDS
                    drawLine(Color.White.copy(alpha = GRID), Offset(x, frame.top), Offset(x, frame.bottom), thin.width)
                    drawLine(Color.White.copy(alpha = GRID), Offset(frame.left, y), Offset(frame.right, y), thin.width)
                }
                drawRect(frameColor, frame.topLeft, frame.size, style = Stroke(width = 2.dp.toPx()))
                val knob = HANDLE_DRAW.dp.toPx()
                handlePoints(frame, lockAspect != null, anchorTopLeft).forEach { (handle, at) ->
                    val radius = if (handle == active) knob * ACTIVE_GROWTH else knob
                    drawCircle(Color.White, radius, at)
                    drawCircle(frameColor, radius, at, style = Stroke(width = 2.dp.toPx()))
                }
            }
        }
    }
}

private fun PointerInputScope.boxSize() =
    Size(size.width.toFloat(), size.height.toFloat())

/** Where a picture of [aspect] (width / height) sits inside [box] when scaled to fit and centred. */
internal fun fittedImageRect(box: Size, aspect: Float): Rect {
    val w = box.width.coerceAtLeast(1f)
    val h = box.height.coerceAtLeast(1f)
    val safe = aspect.takeIf { it.isFinite() && it > 0f } ?: (w / h)
    return if (w / h > safe) {
        val drawn = h * safe
        Rect((w - drawn) / 2f, 0f, (w + drawn) / 2f, h)
    } else {
        val drawn = w / safe
        Rect(0f, (h - drawn) / 2f, w, (h + drawn) / 2f)
    }
}

private fun NormalizedRect.toFrame(image: Rect) = Rect(
    image.left + left * image.width,
    image.top + top * image.height,
    image.left + right * image.width,
    image.top + bottom * image.height,
)

private fun handlePoints(frame: Rect, locked: Boolean, anchored: Boolean): List<Pair<CropHandle, Offset>> {
    if (anchored) return listOf(CropHandle.BOTTOM_RIGHT to frame.bottomRight)
    val corners = listOf(
        CropHandle.TOP_LEFT to frame.topLeft,
        CropHandle.TOP_RIGHT to frame.topRight,
        CropHandle.BOTTOM_RIGHT to frame.bottomRight,
        CropHandle.BOTTOM_LEFT to frame.bottomLeft,
    )
    if (locked) return corners
    return corners + listOf(
        CropHandle.TOP to Offset(frame.center.x, frame.top),
        CropHandle.RIGHT to Offset(frame.right, frame.center.y),
        CropHandle.BOTTOM to Offset(frame.center.x, frame.bottom),
        CropHandle.LEFT to Offset(frame.left, frame.center.y),
    )
}

/** The nearest handle within [slop] of [point]; inside the frame otherwise moves it; outside does nothing. */
private fun hitHandle(point: Offset, frame: Rect, slop: Float, locked: Boolean, anchored: Boolean): CropHandle? {
    val nearest = handlePoints(frame, locked, anchored)
        .minByOrNull { (_, at) -> (at - point).getDistanceSquared() }
        ?.takeIf { (_, at) -> abs(at.x - point.x) <= slop && abs(at.y - point.y) <= slop }
    return nearest?.first ?: CropHandle.MOVE.takeIf { !anchored && frame.contains(point) }
}

private const val DEFAULT_MAX_HEIGHT = 480
private const val CANVAS_CORNER = 12
private val CANVAS = Color(0xFF1E1E1E)
private const val MIN_ASPECT = 0.25f
private const val MAX_ASPECT = 4f
private const val HANDLE_TOUCH = 28
private const val HANDLE_DRAW = 9
private const val ACTIVE_GROWTH = 1.4f
private const val SHADE = 0.55f
private const val GRID = 0.5f
private const val THIRDS = 3f
private const val MIN_SIDE = 0.05f
