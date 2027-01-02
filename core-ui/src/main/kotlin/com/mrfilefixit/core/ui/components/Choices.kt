package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.preview.FontScalePreviews
import com.mrfilefixit.core.ui.preview.ThemePreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme

/**
 * Single choice laid out as an even grid ([columns] equal-width tiles per row), so an odd option never
 * sits alone at a different width. A short last row is padded with empty cells.
 */
@Composable
fun <T> ChoiceGrid(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    enabled: Boolean = true,
    tileModifier: (T) -> Modifier = { Modifier },
) {
    Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        options.chunked(columns).forEach { row ->
            // Tiles in a row share the tallest one's height, so a label that wraps (Hindi, large text) never
            // makes its neighbours look misaligned or overlap the next row.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            ) {
                row.forEach { option ->
                    ChoiceTile(
                        label(option),
                        option == selected,
                        { onSelect(option) },
                        tileModifier(option)
                            .weight(1f)
                            .fillMaxHeight(),
                        enabled,
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ChoiceTile(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val brand = LocalBrandColors.current
    val shape = RoundedCornerShape(Dimens.ButtonCorner)
    Surface(
        shape = shape,
        color = if (selected) Color.Transparent else colors.surfaceContainerLow,
        contentColor = if (selected) brand.onButton else colors.onSurface,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier
            // Selected: the logo gradient, like every primary button.
            .then(if (selected) Modifier.background(brand.buttonBrush, shape) else Modifier)
            .heightIn(min = Dimens.MinTouchTarget)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceS),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS, Alignment.CenterHorizontally),
        ) {
            if (selected) Icon(Icons.Filled.Check, contentDescription = null)
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Equal-width segmented control for two to four mutually exclusive options. */
@Composable
fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrandColors.current
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            val shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size)
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = shape,
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Color.Transparent,
                    activeContentColor = brand.onButton,
                ),
                modifier = Modifier
                    .heightIn(min = Dimens.MinTouchTarget)
                    .then(if (option == selected) Modifier.background(brand.buttonBrush, shape) else Modifier),
            ) { Text(label(option), textAlign = TextAlign.Center) }
        }
    }
}

/** Horizontally scrolling pills with a clear selected state; used for categories and tool switching. */
@Composable
fun <T> PillRow(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        contentPadding = PaddingValues(horizontal = Dimens.ScreenPadding),
    ) {
        items(options, key = { it.toString() }) { option ->
            val isSelected = option == selected
            BrandChip(
                selected = isSelected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Filled.Check, contentDescription = null) }
                } else {
                    null
                },
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
            )
        }
    }
}

/**
 * Label (and optional [supporting] line) with a switch, as one toggleable row: the whole row is the
 * touch target, the switch lines up with the label's centre, and TalkBack reads a single node.
 */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@ThemePreviews
@FontScalePreviews
@Composable
private fun ChoicesPreview() {
    MffTheme(dynamicColor = false) {
        Column(Modifier.padding(Dimens.SpaceM), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM)) {
            ChoiceGrid(listOf("A4", "Letter", "Legal", "Fit"), "A4", { it }, {})
            SegmentedChoice(listOf("Auto", "Portrait", "Landscape"), "Portrait", { it }, {})
            PillRow(listOf("All", "SSC", "UPSC", "Banking"), "All", { it }, {})
            SwitchRow("Keep aspect ratio", checked = true, onChecked = {}, supporting = "Height follows width")
        }
    }
}
