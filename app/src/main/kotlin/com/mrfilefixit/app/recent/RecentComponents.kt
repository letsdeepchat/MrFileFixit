package com.mrfilefixit.app.recent

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.recent.RecentAction
import com.mrfilefixit.core.domain.recent.RecentEntry
import com.mrfilefixit.core.domain.recent.RecentFeature
import com.mrfilefixit.core.domain.recent.RecentPolicy
import com.mrfilefixit.core.ui.components.IconBadge
import com.mrfilefixit.core.ui.components.pressBounce
import com.mrfilefixit.core.ui.theme.Dimens

/**
 * The top of Home: the [RecentPolicy.INITIAL_RECENT_VISIBLE_COUNT] newest saved or shared files, then "More" for the
 * full history. A new user sees one compact placeholder card of about the same height, so Home does not jump when the
 * first file arrives. "More" only shows when there is more to see.
 */
@Composable
internal fun RecentSection(
    entries: List<RecentEntry>,
    onOpen: (String) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("home_recent"), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        Text(
            stringResource(R.string.home_recent_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (entries.isEmpty()) {
            RecentEmptyCard(stringResource(R.string.home_recent_empty))
        } else {
            entries.take(RecentPolicy.INITIAL_RECENT_VISIBLE_COUNT).forEach { entry ->
                RecentRow(entry, onClick = { onOpen(entry.id) })
            }
            if (entries.size > RecentPolicy.INITIAL_RECENT_VISIBLE_COUNT) {
                TextButton(
                    onClick = onMore,
                    modifier = Modifier
                        .heightIn(min = Dimens.MinTouchTarget)
                        .testTag("home_recent_more"),
                ) { Text(stringResource(R.string.home_recent_more)) }
            }
        }
    }
}

@Composable
internal fun RecentEmptyCard(text: String, modifier: Modifier = Modifier) {
    OutlinedCard(
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .testTag("recent_empty"),
    ) {
        Row(
            Modifier.padding(Dimens.SectionPadding),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One recent file: tool badge, name, "PDF · Saved · 2 min ago" and where it went. Read as one item by TalkBack. */
@Composable
internal fun RecentRow(entry: RecentEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    OutlinedCard(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .testTag("recent_item"),
    ) {
        Row(
            Modifier.padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceS + Dimens.SpaceXs),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(featureIcon(entry.feature), pressSource = interaction)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    recentMeta(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    recentWhere(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

/** "PDF · Saved · 2 min ago". */
@Composable
internal fun recentMeta(entry: RecentEntry): String = stringResource(
    R.string.recent_meta,
    entry.fileFormat,
    stringResource(if (entry.action == RecentAction.SAVED) R.string.recent_saved else R.string.recent_shared),
    relativeTime(LocalContext.current, entry.timestampMillis),
)

/** Where the file is: "Image tools · In Download/Mr File Fixit", "… · In the folder you chose", or shared only. */
@Composable
internal fun recentWhere(entry: RecentEntry): String {
    val place = when {
        !entry.folderLabel.isNullOrBlank() -> stringResource(R.string.recent_where_folder, entry.folderLabel.orEmpty())
        entry.savedUri != null -> stringResource(R.string.recent_where_picked)
        else -> stringResource(R.string.recent_where_shared)
    }
    return stringResource(R.string.recent_feature_place, stringResource(featureLabel(entry.feature)), place)
}

internal fun featureIcon(feature: RecentFeature): ImageVector = when (feature) {
    RecentFeature.SCAN -> Icons.Filled.DocumentScanner
    RecentFeature.IMAGE -> Icons.Filled.Image
    RecentFeature.PDF -> Icons.Filled.PictureAsPdf
    RecentFeature.RESUME -> Icons.Filled.Description
    RecentFeature.EXAM -> Icons.Filled.Badge
    RecentFeature.OCR -> Icons.Filled.TextFields
}

internal fun featureLabel(feature: RecentFeature): Int = when (feature) {
    RecentFeature.SCAN -> R.string.nav_scan
    RecentFeature.IMAGE -> R.string.nav_image
    RecentFeature.PDF -> R.string.nav_pdf
    RecentFeature.RESUME -> R.string.nav_resume
    RecentFeature.EXAM -> R.string.nav_exam
    RecentFeature.OCR -> R.string.recent_feature_ocr
}

/** "Just now", "12 min ago", "Today, 4:15 PM", then the date (and time), in the phone's language and clock format. */
internal fun relativeTime(context: Context, millis: Long, now: Long = System.currentTimeMillis()): String {
    val age = now - millis
    return when {
        age in 0 until DateUtils.MINUTE_IN_MILLIS -> context.getString(R.string.recent_just_now)
        age in 0 until DateUtils.HOUR_IN_MILLIS -> DateUtils.getRelativeTimeSpanString(
            millis,
            now,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
        DateUtils.isToday(millis) -> context.getString(
            R.string.recent_today,
            DateFormat.getTimeFormat(context).format(millis),
        )
        else -> DateUtils.formatDateTime(
            context,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
        )
    }
}

/** A tappable icon row on More and similar lists: badge, title, one line of detail, chevron. */
@Composable
internal fun NavigationRow(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val content: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget + Dimens.SpaceS)
                .padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceS),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.pressBounce(interaction),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
    val colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val shape = RoundedCornerShape(Dimens.CardCorner)
    if (onClick != null) {
        OutlinedCard(
            onClick = onClick,
            interactionSource = interaction,
            shape = shape,
            border = border,
            colors = colors,
            modifier = modifier.fillMaxWidth(),
        ) { content() }
    } else {
        OutlinedCard(shape = shape, border = border, colors = colors, modifier = modifier.fillMaxWidth()) { content() }
    }
}
