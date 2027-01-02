package com.mrfilefixit.app.home

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.app.R
import com.mrfilefixit.app.navigation.MoreTool
import com.mrfilefixit.app.navigation.TopLevelDestination
import com.mrfilefixit.app.recent.LocalRecentServices
import com.mrfilefixit.app.recent.RecentSection
import com.mrfilefixit.app.settings.LanguageMenuButton
import com.mrfilefixit.core.ui.components.AnimatedIconButton
import com.mrfilefixit.core.ui.components.IconBadge
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.files.R as FilesR
import com.mrfilefixit.feature.files.manager.FileManagerHero
import com.mrfilefixit.feature.files.manager.FileManagerRoute
import kotlinx.coroutines.Dispatchers

/**
 * The tools grid under the File Manager card, in the owner's order: Scan, Images and PDF (the same screens as the
 * bottom tabs), the two players, then the rest.
 */
enum class HomeTool(val icon: ImageVector, @StringRes val label: Int, @StringRes val body: Int) {
    SCAN(TopLevelDestination.SCAN.icon, R.string.nav_scan, R.string.home_scan_body),
    IMAGE(TopLevelDestination.IMAGE.icon, R.string.nav_image_short, R.string.home_image_body),
    PDF(TopLevelDestination.PDF.icon, R.string.nav_pdf_short, R.string.home_pdf_body),
    VIDEO(Icons.Filled.VideoLibrary, R.string.home_video_title, R.string.home_video_body),
    MUSIC(Icons.Filled.LibraryMusic, R.string.home_music_title, R.string.home_music_body),
    VIEWER(Icons.Filled.FileOpen, R.string.more_viewer_title, R.string.more_viewer_body),
    ZIP(MoreTool.ZIP.icon, FilesR.string.zip_title, FilesR.string.zip_body),
    RESUME(MoreTool.RESUME.icon, R.string.nav_resume, R.string.home_resume_body),
    EXAM(MoreTool.EXAM.icon, R.string.nav_exam, R.string.home_exam_body),
}

/**
 * Home: the File Manager card (live storage bar and category shortcuts) first, then the tools grid, Recent Changes
 * and Support. Scan, Images and PDF are in the grid too and open their own bottom tabs.
 */
@Suppress("LongParameterList")
@Composable
fun HomeScreen(
    onOpen: (HomeTool) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSupport: (() -> Unit)?,
    onOpenRecent: (String) -> Unit = {},
    onOpenRecentHistory: () -> Unit = {},
    onOpenFiles: (FileManagerRoute) -> Unit = {},
) {
    val recent by LocalRecentServices.current.recent.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    ToolScaffold(
        title = stringResource(R.string.app_name),
        modifier = Modifier.testTag("home"),
        titleContent = { BrandTitle() },
        actions = {
            LanguageMenuButton()
            AnimatedIconButton(
                icon = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.nav_settings),
                onClick = onOpenSettings,
                modifier = Modifier.testTag("home_settings"),
            )
        },
    ) { padding ->
        // Adaptive grid: two tool tiles a row on phones, more on tablets and in landscape.
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = TILE_MIN.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("home_grid"),
            contentPadding = PaddingValues(Dimens.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        ) {
            item(key = "files", span = { GridItemSpan(maxLineSpan) }) {
                FileManagerHero(onOpen = onOpenFiles)
            }
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.padding(top = Dimens.SpaceS),
                    verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs),
                ) {
                    Text(
                        stringResource(R.string.home_tools_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.home_offline_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(HomeTool.entries, key = { it.name }) { tool ->
                ToolTile(
                    icon = tool.icon,
                    title = stringResource(tool.label),
                    body = stringResource(tool.body),
                    onClick = { onOpen(tool) },
                    modifier = Modifier.testTag("home_${tool.name.lowercase()}"),
                )
            }
            item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
                RecentSection(recent, onOpen = onOpenRecent, onMore = onOpenRecentHistory)
            }
            if (onOpenSupport != null) {
                item(key = "support", span = { GridItemSpan(maxLineSpan) }) {
                    ToolCard(
                        icon = Icons.Filled.VolunteerActivism,
                        title = stringResource(R.string.home_support_title),
                        body = stringResource(R.string.home_support_body),
                        onClick = onOpenSupport,
                        modifier = Modifier.testTag("home_support"),
                        highlighted = true,
                    )
                }
            }
        }
    }
}

/**
 * Brand mark: a brand blue + light pink emblem next to "Mr File Fixit" in extra-bold, tightly tracked type, with
 * "Fixit" picked out in the brand colour so the name reads as a logo rather than a screen title.
 */
@Composable
private fun BrandTitle() {
    val colors = MaterialTheme.colorScheme
    val brand = LocalBrandColors.current
    val name = stringResource(R.string.app_name)
    val accent = stringResource(R.string.brand_accent)
    val accentStart = name.lastIndexOf(accent).takeIf { it >= 0 } ?: name.length
    Row(
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(BRAND_EMBLEM.dp)
                .clip(RoundedCornerShape(Dimens.ButtonCorner))
                .background(brand.buttonBrush),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = brand.onButton)
        }
        Text(
            buildAnnotatedString {
                append(name.substring(0, accentStart))
                withStyle(SpanStyle(color = colors.primary)) { append(name.substring(accentStart)) }
            },
            style = BrandStyle.copy(color = colors.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val BrandStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
private const val BRAND_EMBLEM = 36

@Composable
private fun ToolCard(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    OutlinedCard(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, if (highlighted) colors.primary else colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget),
    ) {
        Row(
            Modifier.padding(Dimens.SectionPadding),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(icon, pressSource = interaction)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

/**
 * A compact tool tile: badge, title and a two-line description. Every tile has exactly the same height, whatever its
 * text: room for the badge, one title line and two description lines, growing with the font size. A title that needs
 * two lines takes its second line from the description, which then ends with an ellipsis.
 */
@Composable
private fun ToolTile(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val textHeight = with(LocalDensity.current) { TILE_TEXT_SP.sp.toDp() }
    OutlinedCard(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .height(TILE_FIXED.dp + textHeight),
    ) {
        Column(Modifier.padding(Dimens.SpaceM), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            IconBadge(icon, pressSource = interaction, size = TILE_BADGE.dp)
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

private const val TILE_MIN = 150

private const val TILE_BADGE = 48

/** Padding, badge and gaps of a tile; the text below it scales with the font size. */
private const val TILE_FIXED = 98

/** One 20 sp title line and two 16 sp description lines, with a little air. */
private const val TILE_TEXT_SP = 54

@AllPreviews
@Composable
private fun HomePreview() {
    MffTheme(dynamicColor = false) {
        HomeScreen(onOpen = {}, onOpenSettings = {}, onOpenSupport = {})
    }
}
