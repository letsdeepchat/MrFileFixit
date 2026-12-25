package com.mrfilefixit.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * The one place the brand blue + light pink blend is defined. Every filled primary button ([BrandButton]), icon badge
 * ([IconBadge]), selected navigation pill, walkthrough hero and the EN / हि language icon reads its colours from here
 * through [LocalBrandColors], so no screen carries its own hex values.
 *
 * Gradients run diagonally from the top start (blue) to the bottom end (pink). [MffTheme] provides [BrandLight] or
 * [BrandDark]; with "Use wallpaper colours" on it provides solid colours from the wallpaper scheme instead, so that
 * choice is still respected.
 */
@Immutable
data class BrandColors(
    /** Fill of primary buttons. */
    val buttonBrush: Brush,
    /** Label and icon colour on [buttonBrush]. */
    val onButton: Color,
    /** Fill of icon badges, the selected tab pill and the walkthrough hero. */
    val badgeBrush: Brush,
    /** Glyph colour on [badgeBrush]. */
    val onBadge: Color,
    /** The two stops of [buttonBrush], for drawings that need plain colours (the language icon). */
    val buttonStops: List<Color>,
    /** The two stops of [badgeBrush]. */
    val badgeStops: List<Color>,
)

private fun brand(buttonStops: List<Color>, onButton: Color, badgeStops: List<Color>, onBadge: Color) = BrandColors(
    buttonBrush = Brush.linearGradient(buttonStops),
    onButton = onButton,
    badgeBrush = Brush.linearGradient(badgeStops),
    onBadge = onBadge,
    buttonStops = buttonStops,
    badgeStops = badgeStops,
)

/** Light theme: strong blue to deep pink buttons with white labels; soft blue to light pink badges. */
val BrandLight = brand(
    buttonStops = listOf(BrandBlue, BrandPinkDeep),
    onButton = Color.White,
    badgeStops = listOf(BrandBlueContainerLight, BrandPinkLightContainer),
    onBadge = BrandBluePressed,
)

/** Dark theme: light blue to light pink buttons with deep navy labels; deep blue to plum badges. */
val BrandDark = brand(
    buttonStops = listOf(BrandBlueOnDark, BrandPinkLight),
    onButton = OnBrandBlueDark,
    badgeStops = listOf(BrandBlueContainerDark, BrandPinkDarkContainer),
    onBadge = OnBrandBlueContainerDark,
)

/** Solid colours for "Use wallpaper colours": the wallpaper scheme's primary and primary container. */
fun solidBrand(primary: Color, onPrimary: Color, container: Color, onContainer: Color) = BrandColors(
    buttonBrush = SolidColor(primary),
    onButton = onPrimary,
    badgeBrush = SolidColor(container),
    onBadge = onContainer,
    buttonStops = listOf(primary, primary),
    badgeStops = listOf(container, container),
)

val LocalBrandColors = staticCompositionLocalOf { BrandLight }
