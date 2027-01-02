package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.preview.ThemePreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme

/**
 * The app's one selectable chip, a drop-in for Material's FilterChip: selected, it is filled with the logo gradient
 * ([LocalBrandColors], the same tokens as [BrandButton]) and its high-contrast label colour; unselected, it is an
 * outlined chip. Used by every tool, so a selected option looks the same everywhere.
 */
@Composable
fun BrandChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val brand = LocalBrandColors.current
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = Color.Transparent,
        contentColor = if (selected) brand.onButton else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outline),
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .semantics { role = Role.Checkbox },
    ) {
        Row(
            Modifier
                .then(if (selected) Modifier.background(brand.buttonBrush, shape) else Modifier)
                .defaultMinSize(minHeight = CHIP_HEIGHT.dp)
                .padding(horizontal = Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS, Alignment.CenterHorizontally),
        ) {
            leadingIcon?.invoke()
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.labelLarge, content = label)
        }
    }
}

private const val CHIP_HEIGHT = 32
private const val DISABLED_ALPHA = 0.38f

@ThemePreviews
@Composable
private fun BrandChipPreview() {
    MffTheme(dynamicColor = false) {
        Column(Modifier.padding(Dimens.SpaceM)) {
            BrandChip(selected = true, onClick = {}, label = { Text("Custom") })
            BrandChip(selected = false, onClick = {}, label = { Text("Passport") })
        }
    }
}
