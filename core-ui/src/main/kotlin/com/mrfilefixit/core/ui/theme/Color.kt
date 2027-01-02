package com.mrfilefixit.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * Brand tokens. Every primary control (Save, Share, Run, Become a Sponsor, active tab pill, links) takes its colour
 * from these through the Material colour scheme, so there is one blue in the app. Used whenever "Use wallpaper
 * colours" is off, which is the default.
 *
 * Contrast (WCAG 2.1, measured on the exact hex values):
 *   BrandBlue #1A5FD0 with white text                    5.9:1
 *   BrandBlueText #1A5FD0 on the light page #F7F9FC      5.5:1, on white cards 5.9:1
 *   BrandBlueOnDark #A8C8FF with #002F6C text            7.6:1
 *   BrandBlueOnDark as text/links on #121212             11.0:1, on dark cards #1E1E1E 9.8:1
 *   Outlined-button stroke #8D96A6 on dark cards          5.6:1
 */

/** The brand blue: filled buttons, the active navigation pill, switches and progress in the light theme. */
val BrandBlue = Color(0xFF1A5FD0)

/** Pressed / hovered fill for brand-blue buttons in the light theme. */
val BrandBluePressed = Color(0xFF1449A6)

/** Links and blue text on light surfaces (same hue as [BrandBlue], kept separate so it can be tuned alone). */
val BrandBlueText = BrandBlue

/**
 * The brand blue calibrated for dark surfaces: lighter and a little desaturated, so it neither vibrates on near-black
 * nor fails contrast. Fills use it with [OnBrandBlueDark] text; links and icons use it directly.
 */
val BrandBlueOnDark = Color(0xFFA8C8FF)

/** Label colour on [BrandBlueOnDark] fills. */
val OnBrandBlueDark = Color(0xFF002F6C)

/*
 * Light pink, the second brand colour. Blue + light pink blends are built from these and the blue tokens above in
 * [BrandColors] (Brand.kt); screens never mix them by hand.
 *
 * Contrast (WCAG 2.1):
 *   Light buttons: BrandBlue -> BrandPinkDeep, white text 5.9:1 at the blue end, 5.6:1 at the pink end,
 *   >= 6.4:1 in between
 *   Dark buttons: BrandBlueOnDark -> BrandPinkLight, #002F6C text 7.6:1 and 8.7:1
 *   Light icon badges: #D9E5FF -> BrandPinkLightContainer with BrandBluePressed glyphs 6.5:1 and 6.9:1
 *   Dark icon badges: #1F4A93 -> BrandPinkDarkContainer with #DAE5FF glyphs 6.8:1 and 8.4:1
 */

/** Light pink: the pink end of dark-theme buttons and the soft pink of every icon badge. */
val BrandPinkLight = Color(0xFFF9C6DC)

/** The pink end of light-theme buttons: the light pink deepened just enough to keep white labels above 4.5:1. */
val BrandPinkDeep = Color(0xFFB0397F)

/** Very light pink for icon badges on light surfaces (the light counterpart of the blue container). */
val BrandPinkLightContainer = Color(0xFFFCE4EF)

/** Deep plum for icon badges on dark surfaces. */
val BrandPinkDarkContainer = Color(0xFF5B2C5F)

internal val BrandBlueContainerLight = Color(0xFFD9E5FF)
internal val OnBrandBlueContainerLight = Color(0xFF00194A)
internal val BrandBlueContainerDark = Color(0xFF1F4A93)
internal val OnBrandBlueContainerDark = Color(0xFFDAE5FF)

/*
 * The violet between the blue and the pink of the logo, for tonal buttons, selected rows and small tags. Without it
 * they fell back to Material's default lavender grey. Contrast: light 11:1, dark 8:1.
 */
internal val BrandVioletContainerLight = Color(0xFFEADFF8)
internal val OnBrandVioletContainerLight = Color(0xFF2E1A52)
internal val BrandVioletContainerDark = Color(0xFF453272)
internal val OnBrandVioletContainerDark = Color(0xFFEBDFFF)

private val Slate40 = Color(0xFF545F71)
private val Slate80 = Color(0xFFBCC7DC)
private val Saffron40 = Color(0xFF8B5000)
private val Saffron80 = Color(0xFFFFB870)

/** Semantic colours for pass/fail that keep 4.5:1 contrast on surfaces in both themes. */
val PassLight = Color(0xFF1B6E2A)
val PassDark = Color(0xFF8CD99A)
val FailLight = Color(0xFFB3261E)
val FailDark = Color(0xFFF2B8B5)

// Light surfaces: a cool off-white page with pure white cards and a crisp grey stroke, so cards, inputs, sheets and
// dividers separate clearly without the default lavender tint of the Material baseline.
private val LightPage = Color(0xFFF7F9FC)
private val LightCard = Color(0xFFFFFFFF)
private val LightLow = Color(0xFFF1F4F9)
private val LightHigh = Color(0xFFE9EDF4)
private val LightHighest = Color(0xFFE2E7EF)
private val LightOnSurface = Color(0xFF181C22)
private val LightOnSurfaceVariant = Color(0xFF434A56)
private val LightOutline = Color(0xFF737B88)
private val LightOutlineVariant = Color(0xFFD3D9E3)

internal val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueContainerLight,
    onPrimaryContainer = OnBrandBlueContainerLight,
    inversePrimary = BrandBlueOnDark,
    secondary = Slate40,
    secondaryContainer = BrandVioletContainerLight,
    onSecondaryContainer = OnBrandVioletContainerLight,
    tertiary = Saffron40,
    background = LightPage,
    onBackground = LightOnSurface,
    surface = LightPage,
    onSurface = LightOnSurface,
    surfaceVariant = LightHigh,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightLow,
    surfaceContainer = LightCard,
    surfaceContainerHigh = LightHigh,
    surfaceContainerHighest = LightHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
)

// Dark surfaces: near-black base with lifted containers and a cool border stroke for cards.
private val Surface0 = Color(0xFF121212)
private val SurfaceLowest = Color(0xFF0D0D0D)
private val SurfaceLow = Color(0xFF1A1A1A)
private val Surface1 = Color(0xFF1E1E1E)
private val SurfaceHigh = Color(0xFF252830)
private val SurfaceHighest = Color(0xFF2E313A)
private val BorderStroke = Color(0xFF2A2E39)

/** Outlined (secondary) buttons on dark cards: a lighter stroke than card borders so they never look muddy. */
private val DarkOutline = Color(0xFF8D96A6)

internal val DarkColors = darkColorScheme(
    primary = BrandBlueOnDark,
    onPrimary = OnBrandBlueDark,
    primaryContainer = BrandBlueContainerDark,
    onPrimaryContainer = OnBrandBlueContainerDark,
    inversePrimary = BrandBlue,
    secondary = Slate80,
    secondaryContainer = BrandVioletContainerDark,
    onSecondaryContainer = OnBrandVioletContainerDark,
    tertiary = Saffron80,
    background = Surface0,
    surface = Surface0,
    surfaceVariant = BorderStroke,
    surfaceContainerLowest = SurfaceLowest,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = Surface1,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = DarkOutline,
    outlineVariant = BorderStroke,
)
