package com.mrfilefixit.feature.player.trim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import kotlin.math.abs

/** What is being dragged on the timeline. */
internal enum class TrimGrip { START, END, PLAYHEAD }

/**
 * The whole file from left to right, as loudness [bars] (music) or [frames] (video), with the chosen part lit and
 * framed in the logo gradient between two handles. A touch takes the nearest handle; between them it moves the
 * playhead. Time always runs left to right, in every language.
 */
@Composable
internal fun TrimTimeline(
    range: TrimRange,
    positionMs: Long,
    bars: List<Float>?,
    frames: List<ImageBitmap?>,
    onGrip: (TrimGrip) -> Unit,
    onDrag: (TrimGrip, Long) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrandColors.current
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val idle = MaterialTheme.colorScheme.outline
    val shade = MaterialTheme.colorScheme.surface.copy(alpha = SHADE)
    val playhead = MaterialTheme.colorScheme.onSurface
    val current by rememberUpdatedState(range)
    val grab by rememberUpdatedState(onGrip)
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(HEIGHT)
            .testTag("trim_timeline")
            .pointerInput(range.durationMs) {
                val inset = HANDLE.toPx()
                fun timeAt(x: Float): Long {
                    val part = (x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)
                    return (part.coerceIn(0f, 1f) * current.durationMs).toLong()
                }
                fun placeOf(ms: Long): Float =
                    inset + (size.width - 2 * inset) * ms / current.durationMs.coerceAtLeast(1)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // The handles sit just outside the chosen part, so aim at their middles.
                    val toStart = abs(down.position.x - (placeOf(current.startMs) - inset / 2))
                    val toEnd = abs(down.position.x - (placeOf(current.endMs) + inset / 2))
                    val grip = when {
                        minOf(toStart, toEnd) > REACH.toPx() -> TrimGrip.PLAYHEAD
                        toStart < toEnd -> TrimGrip.START
                        else -> TrimGrip.END
                    }
                    grab(grip)
                    // A handle moves with the finger from where it was, not to the finger.
                    val offset = when (grip) {
                        TrimGrip.START -> placeOf(current.startMs) - down.position.x
                        TrimGrip.END -> placeOf(current.endMs) - down.position.x
                        TrimGrip.PLAYHEAD -> 0f
                    }
                    if (grip == TrimGrip.PLAYHEAD) drag(grip, timeAt(down.position.x))
                    horizontalDrag(down.id) {
                        it.consume()
                        drag(grip, timeAt(it.position.x + offset))
                    }
                    release()
                }
            },
    ) {
        val inset = HANDLE.toPx()
        val inner = size.width - 2 * inset
        val duration = range.durationMs.coerceAtLeast(1)
        val from = inset + inner * range.startMs / duration
        val to = inset + inner * range.endMs / duration
        val corner = CORNER.toPx()
        val outline = Path().apply {
            addRoundRect(RoundRect(Rect(inset, 0f, size.width - inset, size.height), CornerRadius(corner)))
        }
        clipPath(outline) {
            drawRect(track)
            if (bars != null) {
                drawBars(bars, inset, inner, from, to, brand.buttonBrush, idle)
            } else {
                drawFrames(frames, inset, inner)
                drawRect(shade, Offset(inset, 0f), Size(from - inset, size.height))
                drawRect(shade, Offset(to, 0f), Size(size.width - inset - to, size.height))
            }
        }
        val line = LINE.toPx()
        drawRoundRect(
            brand.buttonBrush,
            Offset(from - inset + line / 2, line / 2),
            Size(to - from + 2 * inset - line, size.height - line),
            CornerRadius(corner),
            style = Stroke(line),
        )
        drawHandle(from - inset, inset, corner, brand.buttonBrush, brand.onButton)
        drawHandle(to, inset, corner, brand.buttonBrush, brand.onButton)
        val now = inset + inner * positionMs.coerceIn(0, duration) / duration
        drawLine(playhead, Offset(now, 0f), Offset(now, size.height), LINE.toPx())
    }
}

@Suppress("LongParameterList")
private fun DrawScope.drawBars(
    bars: List<Float>,
    left: Float,
    width: Float,
    from: Float,
    to: Float,
    chosen: Brush,
    idle: Color,
) {
    val step = width / bars.size
    val path = Path()
    val rest = Path()
    bars.forEachIndexed { i, bar ->
        val x = left + step * i
        val height = size.height * (MIN_BAR + (MAX_BAR - MIN_BAR) * bar)
        val shape = RoundRect(
            Rect(Offset(x + step * BAR_GAP, (size.height - height) / 2), Size(step * (1 - 2 * BAR_GAP), height)),
            CornerRadius(step / 2),
        )
        (if (x + step / 2 in from..to) path else rest).addRoundRect(shape)
    }
    drawPath(rest, idle)
    drawPath(path, chosen)
}

private fun DrawScope.drawFrames(frames: List<ImageBitmap?>, left: Float, width: Float) {
    val step = width / frames.size
    frames.forEachIndexed { i, frame ->
        if (frame == null) return@forEachIndexed
        // Cropped to the tile's shape, from the middle of the frame.
        val scale = maxOf(step / frame.width, size.height / frame.height)
        val crop = IntSize(
            (step / scale).toInt().coerceIn(1, frame.width),
            (size.height / scale).toInt().coerceIn(1, frame.height),
        )
        drawImage(
            frame,
            srcOffset = IntOffset((frame.width - crop.width) / 2, (frame.height - crop.height) / 2),
            srcSize = crop,
            dstOffset = IntOffset((left + step * i).toInt(), 0),
            dstSize = IntSize(step.toInt() + 1, size.height.toInt()),
        )
    }
}

private fun DrawScope.drawHandle(x: Float, width: Float, corner: Float, fill: Brush, grip: Color) {
    drawRoundRect(fill, Offset(x, 0f), Size(width, size.height), CornerRadius(corner / 2))
    val middle = x + width / 2
    drawLine(
        grip,
        Offset(middle, size.height * GRIP_TOP),
        Offset(middle, size.height * (1 - GRIP_TOP)),
        LINE.toPx(),
    )
}

private val HEIGHT = 72.dp
private val HANDLE = 18.dp
private val REACH = 32.dp
private val CORNER = 12.dp
private val LINE = 2.dp
private const val SHADE = 0.65f
private const val MIN_BAR = 0.06f
private const val MAX_BAR = 0.86f
private const val BAR_GAP = 0.18f
private const val GRIP_TOP = 0.35f
