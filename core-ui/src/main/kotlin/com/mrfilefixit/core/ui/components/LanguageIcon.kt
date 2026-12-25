package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.preview.ThemePreviews
import com.mrfilefixit.core.ui.theme.BrandColors
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme

/*
 * The bilingual language icon: an "EN" tile behind a "हि" tile, the common English / Hindi switch mark.
 *
 * The letters are outlines, not text: they were taken from Noto Sans Bold ("EN") and Noto Sans Devanagari Bold ("हि",
 * shaped with HarfBuzz so the i-matra sits before ह as it should), flattened into a 32 x 32 viewport. So they draw the
 * same on every phone, whatever fonts it has, and the Devanagari can never clip or fall back to boxes. Colours come
 * from [BrandColors]: the back tile uses the soft badge blend, the front tile the button blend, each with its
 * high-contrast glyph colour, in light and dark themes.
 */

private const val VIEWPORT = 32f

/** Back tile (x 1..21, y 1..17) and front tile (x 11..31, y 12..31), corner radius 4. */
private const val BACK_TILE = "M5,1H17A4,4 0,0 1,21 5V13A4,4 0,0 1,17 17H5A4,4 0,0 1,1 13V5A4,4 0,0 1,5 1Z"
private const val FRONT_TILE = "M15,12H27A4,4 0,0 1,31 16V27A4,4 0,0 1,27 31H15A4,4 0,0 1,11 27V16A4,4 0,0 1,15 12Z"

/** "EN", fitted into x 4..17, y 4..10.5 (above the front tile). */
private const val GLYPH_EN =
    "M8.81 10.5H5.07V4H8.81V5.13H6.44V6.56H8.65V7.69H6.44V9.36H8.81ZM15.93 10.5H14.18L11.35 5.58H11.31" +
        "Q11.33 6.05 11.36 6.51Q11.38 6.98 11.4 7.44V10.5H10.17V4H11.91L14.73 8.87H14.76" +
        "Q14.75 8.42 14.73 7.97Q14.71 7.52 14.69 7.08V4H15.93Z"

/** "हि", fitted into x 13.5..28.5, y 14.5..29 (inside the front tile). */
private const val GLYPH_HI =
    "M17.98 19.79V26.77H16.06V19.79H15.01V18.25H16.02Q15.86 17.95 15.75 17.61Q15.64 17.27 15.64 16.86" +
        "Q15.64 15.75 16.49 15.12Q17.34 14.5 18.82 14.5Q20.34 14.5 21.62 15Q22.9 15.5 23.9 16.37" +
        "Q24.9 17.24 25.58 18.35H23.7Q22.94 17.36 21.79 16.7Q20.64 16.03 19.27 16.03Q18.42 16.03 17.99 16.37" +
        "Q17.56 16.7 17.56 17.29Q17.56 17.57 17.64 17.8Q17.72 18.03 17.86 18.25H19.24V19.79ZM23.77 26.07" +
        "Q24.4 25.66 24.4 25.18Q24.4 24.86 24.12 24.65Q23.84 24.44 23.21 24.44Q22.47 24.44 22.08 24.72" +
        "Q21.69 25 21.69 25.49Q21.69 26.11 22.41 26.55Q23.13 26.99 24.7 27.51L23.9 29Q21.81 28.4 20.8 27.54" +
        "Q19.79 26.69 19.79 25.52Q19.79 24.95 19.99 24.52Q20.19 24.08 20.54 23.77Q19.77 23.1 19.77 22.29" +
        "Q19.77 21.46 20.39 21.02Q21.01 20.58 22.16 20.58H23.84V19.79H19.04V18.25H26.99V19.79H25.73V22.04" +
        "H22.44Q21.65 22.04 21.65 22.58Q21.65 22.87 21.94 23.11Q22.55 22.96 23.31 22.96" +
        "Q24.36 22.96 25.02 23.26Q25.68 23.55 25.98 24.04Q26.29 24.54 26.29 25.11Q26.29 25.65 26.07 26.1" +
        "Q25.84 26.55 25.33 26.97Z"

private const val RING_WIDTH = 1.5f

/** Gradient ends: the top-start and bottom-end corners of each tile. */
private val BACK_FROM = Offset(1f, 1f)
private val BACK_TO = Offset(21f, 17f)
private val FRONT_FROM = Offset(11f, 12f)
private val FRONT_TO = Offset(31f, 31f)

/** Builds the icon in [brand]'s colours; [ring] separates the overlapping tiles and should match the background. */
internal fun languageSwitchVector(brand: BrandColors, ring: Color): ImageVector {
    fun gradient(stops: List<Color>, from: Offset, to: Offset): Brush = Brush.linearGradient(stops, from, to)
    return ImageVector.Builder(
        name = "LanguageEnHi",
        defaultWidth = VIEWPORT.dp,
        defaultHeight = VIEWPORT.dp,
        viewportWidth = VIEWPORT,
        viewportHeight = VIEWPORT,
        autoMirror = false,
    ).apply {
        addPath(addPathNodes(BACK_TILE), fill = gradient(brand.badgeStops, BACK_FROM, BACK_TO))
        addPath(addPathNodes(GLYPH_EN), fill = SolidColor(brand.onBadge))
        addPath(
            addPathNodes(FRONT_TILE),
            fill = gradient(brand.buttonStops, FRONT_FROM, FRONT_TO),
            stroke = SolidColor(ring),
            strokeLineWidth = RING_WIDTH,
        )
        addPath(addPathNodes(GLYPH_HI), fill = SolidColor(brand.onButton))
    }.build()
}

/** The EN / हि icon in the current theme's brand colours, for [AnimatedIconButton] with `tint = Color.Unspecified`. */
@Composable
fun rememberLanguageSwitchIcon(): ImageVector {
    val brand = LocalBrandColors.current
    val ring = MaterialTheme.colorScheme.surface
    return remember(brand, ring) { languageSwitchVector(brand, ring) }
}

/** The icon as a decorative image at [size], for places that are not buttons (the walkthrough step). */
@Composable
fun LanguageSwitchIcon(modifier: Modifier = Modifier, size: Dp = LANGUAGE_ICON_SIZE) {
    Image(
        rememberVectorPainter(rememberLanguageSwitchIcon()),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

/** Default size of the language icon in the top bar. */
val LANGUAGE_ICON_SIZE = 32.dp

@ThemePreviews
@Composable
private fun LanguageSwitchIconPreview() {
    MffTheme(dynamicColor = false) {
        Row(
            Modifier.padding(Dimens.SpaceM),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        ) {
            LanguageSwitchIcon(size = 24.dp)
            LanguageSwitchIcon()
            LanguageSwitchIcon(size = 96.dp)
        }
    }
}
