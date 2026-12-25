package com.mrfilefixit.core.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.collectLatest

/*
 * One press animation for every tappable icon: a quick squeeze while pressed, then a springy settle on release
 * (1.0 -> 0.88 -> 1.08 -> 1.0, about 220 ms in all). Only scale changes, through graphicsLayer, so it is drawn on the
 * GPU and never triggers layout or recomposition of the content. With animations turned off in the system settings
 * (Accessibility "Remove animations" or Developer options "Animator duration scale" = off) nothing moves.
 */

/** How deep the squeeze goes, and how far the settle overshoots. Large surfaces use [PressMotion.Subtle]. */
enum class PressMotion(val pressed: Float, val overshoot: Float) {
    /** Icons: 0.88 then 1.08. */
    Icon(pressed = 0.88f, overshoot = 1.08f),

    /** Buttons and cards: big shapes need far less movement to feel the same. */
    Subtle(pressed = 0.97f, overshoot = 1.01f),
}

private const val PRESS_MS = 70
private const val SETTLE_MS = 150
private const val OVERSHOOT_AT_MS = 70

/** True when the user turned animations off (system animator duration scale 0). Read once per composition. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Scales this element with [motion] while [interactionSource] reports a press. Pass the same interaction source as
 * the clickable that owns the press (IconButton, Card, Button).
 */
fun Modifier.pressBounce(
    interactionSource: InteractionSource,
    motion: PressMotion = PressMotion.Icon,
): Modifier = composed {
    val reduced = rememberReducedMotion()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, reduced) {
        if (reduced) return@LaunchedEffect
        interactionSource.interactions.collectLatest { interaction: Interaction ->
            when (interaction) {
                is PressInteraction.Press -> scale.animateTo(
                    motion.pressed,
                    tween(PRESS_MS, easing = FastOutSlowInEasing),
                )
                is PressInteraction.Release, is PressInteraction.Cancel -> scale.settle(motion)
            }
        }
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Plays the same squeeze-and-settle once every time [trigger] changes (not on first composition). For icons whose
 * press is owned by a component that does not expose its interaction source, such as navigation bar items: count taps
 * in the click handler and pass the count here.
 */
fun Modifier.bounceOnChange(trigger: Int, motion: PressMotion = PressMotion.Icon): Modifier = composed {
    val reduced = rememberReducedMotion()
    val scale = remember { Animatable(1f) }
    val first = remember { intArrayOf(trigger) }
    LaunchedEffect(trigger) {
        if (reduced || trigger == first[0]) return@LaunchedEffect
        scale.animateTo(motion.pressed, tween(PRESS_MS, easing = FastOutSlowInEasing))
        scale.settle(motion)
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

private suspend fun Animatable<Float, *>.settle(motion: PressMotion) {
    animateTo(
        1f,
        keyframes {
            durationMillis = SETTLE_MS
            motion.overshoot at OVERSHOOT_AT_MS
        },
    )
}

/**
 * An [IconButton] whose icon plays the press animation. Same 48 dp target and semantics as IconButton; use it for
 * every icon-only button (top bar actions, back, copy, share).
 */
@Composable
fun AnimatedIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
) {
    val interactionSource = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled, interactionSource = interactionSource) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.pressBounce(interactionSource),
        )
    }
}
