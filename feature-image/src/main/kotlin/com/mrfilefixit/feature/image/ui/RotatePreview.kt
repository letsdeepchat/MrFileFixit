package com.mrfilefixit.feature.image.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import com.mrfilefixit.core.ui.components.BrandChip
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.image.R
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
internal fun TurnedPreview(
    degrees: Int,
    modifier: Modifier = Modifier,
    mirror: Boolean = false,
    content: @Composable () -> Unit,
) {
    val angle by animateFloatAsState(degrees.toFloat(), tween(TURN_ANIMATION_MS), label = "rotate-preview")
    // Mirror flips the already turned picture in its box (the box keeps its shape), like the saved file: turn first,
    // then mirror. Animated through 0 so it reads as a flip.
    val flip by animateFloatAsState(if (mirror) -1f else 1f, tween(TURN_ANIMATION_MS), label = "mirror-preview")
    val flipped = modifier.clipToBounds().graphicsLayer { scaleX = flip }
    Layout(content = content, modifier = flipped) { measurables, constraints ->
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

private val ANGLES = listOf(90, 180, 270)

/**
 * The Rotate choices: 90, 180 and 270 degrees and, as the fourth option in the same row, Mirror (left to right). An
 * angle tapped again goes back to upright, so Mirror can also be used on its own. "Flip upside down" is Mirror's
 * secondary action on the line below, so the four main options stay one row on a phone.
 */
@Composable
internal fun RotateChoices(options: ImageOptions, onOptions: ((ImageOptions) -> ImageOptions) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        ANGLES.forEach { angle ->
            BrandChip(
                selected = options.degrees == angle,
                onClick = { onOptions { it.copy(degrees = if (it.degrees == angle) 0 else angle) } },
                label = { Text("$angle°") },
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
            )
        }
        BrandChip(
            selected = options.mirror,
            onClick = { onOptions { it.copy(mirror = !it.mirror) } },
            label = { Text(stringResource(R.string.image_rotate_mirror)) },
            leadingIcon = { Icon(Icons.Filled.Flip, contentDescription = null) },
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("image_rotate_mirror"),
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        BrandChip(
            selected = options.flipVertical,
            onClick = { onOptions { it.copy(flipVertical = !it.flipVertical) } },
            label = { Text(stringResource(R.string.image_rotate_flip_vertical)) },
            leadingIcon = {
                Icon(Icons.Filled.Flip, contentDescription = null, modifier = Modifier.rotate(QUARTER_TURN.toFloat()))
            },
            modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("image_rotate_flip_vertical"),
        )
    }
}
