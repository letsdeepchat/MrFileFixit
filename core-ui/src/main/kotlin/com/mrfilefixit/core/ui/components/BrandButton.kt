package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.R
import com.mrfilefixit.core.ui.preview.FontScalePreviews
import com.mrfilefixit.core.ui.preview.ThemePreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme

/**
 * The app's one filled button: the brand blue + light pink gradient ([LocalBrandColors]) with a high-contrast label,
 * 12 dp corners, the subtle press animation and the normal ripple. Drop-in for Material's `Button` (same parameters),
 * so every primary action (Save, Share, Start, Next, Retry, Start walkthrough, Open Google Play, sponsor emails) looks
 * the same. Disabled, it falls back to Material's neutral disabled fill so it never looks tappable.
 */
@Composable
fun BrandButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(Dimens.ButtonCorner),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val brand = LocalBrandColors.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            // The gradient is drawn behind a transparent container; the disabled colours stay Material's.
            containerColor = Color.Transparent,
            contentColor = brand.onButton,
        ),
        contentPadding = contentPadding,
        interactionSource = source,
        modifier = modifier
            .heightIn(min = Dimens.MinTouchTarget)
            .pressBounce(source, PressMotion.Subtle)
            .then(if (enabled) Modifier.background(brand.buttonBrush, shape) else Modifier),
        content = content,
    )
}

@ThemePreviews
@FontScalePreviews
@Composable
private fun BrandButtonPreview() {
    MffTheme(dynamicColor = false) {
        Column(
            Modifier.padding(Dimens.SpaceM),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        ) {
            BrandButton(onClick = {}) { Text(stringResource(R.string.action_retry)) }
            BrandButton(onClick = {}, enabled = false) { Text(stringResource(R.string.action_save)) }
        }
    }
}

/**
 * Draws the selected-tab pill (64 x 32 dp, fully rounded) in the brand blue + light pink badge blend behind an icon,
 * centred on it and extending past its bounds, so it replaces the navigation bar's own indicator without changing
 * layout. Pair it with a transparent indicator colour and [com.mrfilefixit.core.ui.theme.BrandColors.onBadge] as the
 * selected icon colour; unselected icons get no pill and the muted icon colour, so selection never relies on tint
 * alone.
 */
fun Modifier.brandSelectionPill(selected: Boolean): Modifier = if (!selected) {
    this
} else {
    composed {
        val brush = LocalBrandColors.current.badgeBrush
        drawBehind {
            val pill = Size(SelectionPillWidth.toPx(), SelectionPillHeight.toPx())
            drawRoundRect(
                brush = brush,
                topLeft = Offset((size.width - pill.width) / 2f, (size.height - pill.height) / 2f),
                size = pill,
                cornerRadius = CornerRadius(pill.height / 2f),
            )
        }
    }
}

private val SelectionPillWidth = 64.dp
private val SelectionPillHeight = 32.dp
