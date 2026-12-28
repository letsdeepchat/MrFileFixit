@file:Suppress("MagicNumber") // Thumbnail proportions of the design sketches.

package com.mrfilefixit.feature.resume.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.domain.resume.ResumeDesign
import com.mrfilefixit.core.domain.resume.ResumeDesigner
import com.mrfilefixit.core.domain.resume.ResumeEntry
import com.mrfilefixit.core.domain.resume.ResumeRenderer
import com.mrfilefixit.core.domain.resume.ResumeSection
import com.mrfilefixit.core.domain.resume.ResumeStyle
import com.mrfilefixit.core.domain.resume.ResumeTemplate
import com.mrfilefixit.core.domain.resume.SectionColumn
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.SwitchRow
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.resume.R

/**
 * The page design: a row of sketches to pick from, and for designs with a photo, round or rounded. Every
 * design takes the same details, so switching never loses text.
 */
@Composable
internal fun DesignCard(style: ResumeStyle, actions: ResumeEditorActions, modifier: Modifier = Modifier) {
    fun update(transform: (ResumeStyle) -> ResumeStyle) = actions.onEdit { it.copy(style = transform(it.style)) }
    SectionCard(modifier.testTag("resume_design")) {
        SectionHeader(stringResource(R.string.resume_design))
        Text(
            stringResource(R.string.resume_design_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            modifier = Modifier.selectableGroup(),
        ) {
            items(ResumeDesign.entries, key = { it.name }) { design ->
                val selected = design == style.design
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs),
                    modifier = Modifier
                        .width(DESIGN_WIDTH.dp)
                        .selectable(selected, role = Role.RadioButton) { update { it.copy(design = design) } }
                        .padding(Dimens.SpaceXs)
                        .testTag("resume_design_${design.name.lowercase()}"),
                ) {
                    DesignSketch(
                        design,
                        style.accentArgb,
                        Modifier.border(
                            BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            RoundedCornerShape(4.dp),
                        ),
                    )
                    Text(
                        stringResource(TemplateText.design(design)),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
        if (style.design != ResumeDesign.CLASSIC) {
            SwitchRow(
                label = stringResource(R.string.resume_round_photo),
                checked = style.roundPhoto,
                onChecked = { on -> update { it.copy(roundPhoto = on) } },
                modifier = Modifier.testTag("resume_round_photo"),
            )
        }
    }
}

/** For two-column designs: whether this section goes in the side column. */
@Composable
internal fun SideColumnSwitch(section: ResumeSection, design: ResumeDesign, onSet: (SectionColumn) -> Unit) {
    if (!design.twoColumn) return
    val inSide = ResumeDesigner.inSide(section, design)
    SwitchRow(
        label = stringResource(R.string.resume_side_column),
        checked = inSide,
        onChecked = { on -> onSet(if (on) SectionColumn.SIDE else SectionColumn.MAIN) },
        modifier = Modifier.testTag("resume_side_${section.kind.name.lowercase()}"),
    )
}

/** Five stars for a language level; tapping the current level again clears it. */
@Composable
internal fun RatingPicker(rating: Int, onRating: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
        Text(stringResource(R.string.resume_rating), style = MaterialTheme.typography.labelLarge)
        Row {
            for (level in 1..ResumeEntry.MAX_RATING) {
                IconToggleButton(
                    checked = level <= rating,
                    onCheckedChange = { onRating(if (level == rating) 0 else level) },
                ) {
                    Icon(
                        if (level <= rating) Icons.Filled.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(
                            R.string.resume_rating_level,
                            level,
                            ResumeEntry.MAX_RATING,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/**
 * A page-shaped sketch of [design] in [accentArgb]: where the side column, banner and photo go. CLASSIC falls
 * back to the field template's own sketch when [template] is given. Decorative; the label names the design.
 */
@Composable
internal fun DesignSketch(
    design: ResumeDesign,
    accentArgb: Int,
    modifier: Modifier = Modifier,
    template: ResumeTemplate? = null,
) {
    if (design == ResumeDesign.CLASSIC && template != null) {
        TemplateSketch(template, modifier)
        return
    }
    val accent = Color(accentArgb)
    val dark = Color(ResumeDesigner.shade(accentArgb, DARK_SHADE))
    val soft = Color(ResumeRenderer.tint(accentArgb, SOFT_TINT))
    val ink = Color(INK)
    Canvas(modifier.aspectRatio(PAGE_ASPECT)) {
        drawRoundRect(Color.White, cornerRadius = CornerRadius(4.dp.toPx()))
        val w = size.width
        val h = size.height
        val pad = w * PAD
        when (design) {
            ResumeDesign.EXECUTIVE -> {
                val sideX = w * (1 - SIDE)
                drawRect(dark, Offset(sideX, 0f), Size(w * SIDE, h))
                drawCircle(
                    Color.White.copy(alpha = PHOTO_ALPHA),
                    w * PHOTO_R,
                    Offset(sideX + w * SIDE / 2, pad + w * PHOTO_R),
                )
                bar(accent, pad, pad, w * NAME_W, thick = true)
                textBlock(ink, pad, pad + h * HEADER_H, sideX - 2 * pad, h, rules = Color.LightGray)
                textBlock(
                    Color.White,
                    sideX + pad / 2,
                    pad + w * PHOTO_R * 2 + h * GAP,
                    w * SIDE - pad,
                    h,
                    rules = null,
                )
            }
            ResumeDesign.MODERN -> {
                val sideW = w * SIDE
                drawRect(accent, Offset.Zero, Size(sideW, h))
                drawRoundRect(
                    Color.White.copy(alpha = PHOTO_ALPHA),
                    Offset(sideW / 2 - w * PHOTO_R, pad),
                    Size(w * PHOTO_R * 2, w * PHOTO_R * 2.5f),
                    CornerRadius(4f),
                )
                bar(accent, sideW + pad, pad, w * NAME_W * 0.8f, thick = true)
                textBlock(ink, sideW + pad, pad + h * HEADER_H, w - sideW - 2 * pad, h, rules = accent)
                textBlock(Color.White, pad / 2, pad + w * PHOTO_R * 2.5f + h * GAP, sideW - pad, h, rules = null)
            }
            ResumeDesign.PROFESSIONAL, ResumeDesign.CREATIVE -> {
                val sideX = w * (1 - SIDE)
                if (design == ResumeDesign.CREATIVE) drawRect(soft, Offset(sideX, 0f), Size(w * SIDE, h))
                bar(if (design == ResumeDesign.CREATIVE) accent else ink, pad, pad * 1.5f, w * NAME_W, thick = true)
                bar(accent, pad, pad * 1.5f + h * LINE, w * NAME_W * 0.8f)
                val r = w * PHOTO_R * 0.9f
                drawCircle(accent.copy(alpha = PHOTO_ALPHA), r, Offset(w - pad - r, pad + r))
                if (design == ResumeDesign.CREATIVE) {
                    drawCircle(
                        accent,
                        r,
                        Offset(w - pad - r, pad + r),
                        style = Stroke(2f),
                    )
                }
                val top = pad + h * HEADER_H + r
                textBlock(
                    ink,
                    pad,
                    top,
                    sideX - 2 * pad,
                    h,
                    rules = if (design == ResumeDesign.CREATIVE) accent else ink,
                )
                textBlock(
                    ink,
                    sideX + pad / 2,
                    top,
                    w * SIDE - pad,
                    h,
                    rules = if (design == ResumeDesign.CREATIVE) accent else ink,
                )
            }
            ResumeDesign.SPOTLIGHT -> {
                val band = h * BAND
                drawRect(accent, Offset.Zero, Size(w, band))
                val r = band * 0.32f
                drawCircle(Color.White, r, Offset(pad + r, band / 2))
                bar(Color.White, pad * 1.5f + 2 * r, band / 2 - h * LINE / 2, w * NAME_W * 0.8f, thick = true)
                bar(Color.White.copy(alpha = 0.8f), pad * 1.5f + 2 * r, band / 2 + h * LINE / 2, w * NAME_W * 0.6f)
                textBlock(ink, pad, band + pad, w - 2 * pad, h, rules = accent)
            }
            ResumeDesign.MINIMAL, ResumeDesign.CLASSIC -> {
                bar(ink, pad, pad * 1.4f, w * NAME_W, thick = true)
                drawRect(Color.LightGray, Offset(pad, pad * 1.4f + h * LINE), Size(w - 2 * pad, 1f))
                textBlock(
                    ink,
                    pad,
                    pad + h * HEADER_H,
                    w - 2 * pad,
                    h,
                    rules = if (design == ResumeDesign.CLASSIC) accent else null,
                )
            }
        }
    }
}

private fun DrawScope.bar(color: Color, x: Float, y: Float, width: Float, thick: Boolean = false) {
    val height = if (thick) STROKE * 2 else STROKE
    drawRoundRect(color, Offset(x, y - height / 2), Size(width, height), CornerRadius(height / 2))
}

/** Headings (with an optional rule) and text lines from [top] to the bottom of the page. */
private fun DrawScope.textBlock(ink: Color, x: Float, top: Float, width: Float, h: Float, rules: Color?) {
    var y = top
    while (y < h - h * PAD_BOTTOM) {
        bar(ink, x, y, width * HEADING_W, thick = true)
        rules?.let { drawRect(it, Offset(x, y + STROKE * 2), Size(width, 1f)) }
        y += h * LINE * 1.4f
        repeat(TEXT_LINES) { i ->
            if (y < h - h * PAD_BOTTOM) bar(ink.copy(alpha = TEXT_ALPHA), x, y, width * (1f - i * SHRINK))
            y += h * LINE
        }
        y += h * LINE
    }
}

private const val DESIGN_WIDTH = 92
private const val PAGE_ASPECT = 210f / 297f
private const val INK = 0xFF3A3A3A
private const val PAD = 0.08f
private const val PAD_BOTTOM = 0.06f
private const val SIDE = 0.34f
private const val PHOTO_R = 0.1f
private const val PHOTO_ALPHA = 0.55f
private const val NAME_W = 0.42f
private const val HEADER_H = 0.12f
private const val HEADING_W = 0.45f
private const val GAP = 0.04f
private const val BAND = 0.2f
private const val LINE = 0.04f
private const val STROKE = 2f
private const val TEXT_LINES = 3
private const val TEXT_ALPHA = 0.4f
private const val SHRINK = 0.15f
private const val DARK_SHADE = 0.45f
private const val SOFT_TINT = 0.12f
