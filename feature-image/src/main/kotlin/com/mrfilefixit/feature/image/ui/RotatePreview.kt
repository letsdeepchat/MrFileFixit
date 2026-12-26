package com.mrfilefixit.feature.image.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Length of the turn animation on the Rotate tab: quick enough to feel instant, long enough to read as a turn. */
private const val TURN_ANIMATION_MS = 180
private const val QUARTER_TURN = 90

/** True for 90 and 270: the picture's width and height trade places. */
internal fun isQuarterTurn(degrees: Int): Boolean = Math.floorMod(degrees / QUARTER_TURN, 2) == 1

/** The box aspect (width / height) that holds a picture of [imageAspect] once turned by [degrees]. */
internal fun turnedAspect(imageAspect: Float, degrees: Int): Float =
    if (isQuarterTurn(degrees)) 1f / imageAspect else imageAspect

/**
 * Largest scale at which a [childWidth] x [childHeight] box, turned by [angleDegrees], still fits inside
 * [boxWidth] x [boxHeight]. 1 at the resting angle the child was sized for; below 1 midway through a turn, so the
 * picture never spills past its frame while it animates.
 */
internal fun turnFitScale(
    angleDegrees: Float,
    childWidth: Int,
    childHeight: Int,
    boxWidth: Int,
    boxHeight: Int,
): Float {
    if (childWidth <= 0 || childHeight <= 0) return 1f
    val radians = Math.toRadians(angleDegrees.toDouble())
    val c = abs(cos(radians))
    val s = abs(sin(radians))
    val turnedWidth = childWidth * c + childHeight * s
    val turnedHeight = childWidth * s + childHeight * c
    return minOf(1.0, boxWidth / turnedWidth, boxHeight / turnedHeight).toFloat()
}

/**
 * Shows [content] turned clockwise by [degrees], as a live preview of the Rotate tool. Nothing is decoded or written:
 * the already-downsampled preview is turned on the GPU (a graphics layer), so the original file is untouched until
 * Process applies the same angle once.
 *
 * Give this the box of the turned picture (see [turnedAspect]). For 90 and 270 the content is laid out with width and
 * height swapped, so once turned it fills the box exactly instead of being clipped or letterboxed twice. The angle
 * animates for [TURN_ANIMATION_MS] ms with a matching scale so the picture stays inside the frame mid-turn.
 */
@Composable
internal fun TurnedPreview(degrees: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val angle by animateFloatAsState(degrees.toFloat(), tween(TURN_ANIMATION_MS), label = "rotate-preview")
    Layout(content = content, modifier = modifier.clipToBounds()) { measurables, constraints ->
        val boxWidth = constraints.maxWidth
        val boxHeight = constraints.maxHeight
        val (childWidth, childHeight) = if (isQuarterTurn(degrees)) boxHeight to boxWidth else boxWidth to boxHeight
        val placeables = measurables.map { it.measure(Constraints.fixed(childWidth, childHeight)) }
        layout(boxWidth, boxHeight) {
            placeables.forEach { placeable ->
                // Reading the animated angle only here re-runs placement and the layer, never composition.
                placeable.placeWithLayer((boxWidth - childWidth) / 2, (boxHeight - childHeight) / 2) {
                    val scale = turnFitScale(angle, childWidth, childHeight, boxWidth, boxHeight)
                    rotationZ = angle
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}
