package com.mrfilefixit.app.walkthrough

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrfilefixit.app.R
import com.mrfilefixit.app.navigation.TopLevelDestination
import com.mrfilefixit.core.ui.components.LanguageSwitchIcon
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.windowHeight
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme
import kotlinx.coroutines.launch

/** The hero picture of a step: a Material icon in the brand badge, or the EN / हि language mark. */
private sealed interface StepArt {
    data class Symbol(val icon: ImageVector) : StepArt
    data object Language : StepArt
}

/**
 * One step. [tool] is the tool the step is about; its button leaves the walkthrough and opens it. The first four are
 * the tools; the last three are the language switch, data and privacy, and sponsorship.
 */
private enum class WalkthroughStep(
    @StringRes val title: Int,
    @StringRes val body: Int,
    val tool: TopLevelDestination?,
    private val symbol: ImageVector? = null,
) {
    WELCOME(R.string.walkthrough_welcome_title, R.string.walkthrough_welcome_body, null, Icons.Filled.AutoFixHigh),
    PHOTOS(R.string.walkthrough_photos_title, R.string.walkthrough_photos_body, TopLevelDestination.IMAGE),
    PDF(R.string.walkthrough_pdf_title, R.string.walkthrough_pdf_body, TopLevelDestination.PDF),
    SCAN(R.string.walkthrough_scan_title, R.string.walkthrough_scan_body, TopLevelDestination.SCAN),
    LANGUAGE(R.string.walkthrough_language_title, R.string.walkthrough_language_body, null),
    PRIVACY(R.string.walkthrough_privacy_title, R.string.walkthrough_privacy_body, null, Icons.Filled.Shield),
    SPONSOR(
        R.string.walkthrough_sponsor_title,
        R.string.walkthrough_sponsor_body,
        null,
        Icons.Filled.VolunteerActivism,
    ),
    ;

    val art: StepArt
        get() = when {
            this == LANGUAGE -> StepArt.Language
            else -> StepArt.Symbol(symbol ?: tool?.icon ?: Icons.Filled.AutoFixHigh)
        }
}

/**
 * Seven short steps for people new to the app, also reachable from Help: the four tools, then switching language,
 * how files stay on the phone, and sponsorship. Builds without the support screen ([showSponsor] false) leave the
 * sponsorship step out. The count, the dots and "Step x of y" all follow the list, so nothing assumes a number of
 * steps. Every step can be skipped, and a step about a tool can open that tool straight away. Back (the button or the
 * system gesture) goes to the previous step, and from the first one it skips.
 */
@Composable
internal fun WalkthroughScreen(
    onDone: () -> Unit,
    onOpenTool: (TopLevelDestination) -> Unit,
    showSponsor: Boolean = true,
) {
    val steps = remember(showSponsor) {
        WalkthroughStep.entries.filter { showSponsor || it != WalkthroughStep.SPONSOR }
    }
    val pagerState = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    val goTo: (Int) -> Unit = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
    BackHandler { if (pagerState.currentPage > 0) goTo(pagerState.currentPage - 1) else onDone() }
    Surface(
        Modifier
            .fillMaxSize()
            .semantics { testTagsAsResourceId = true }
            .testTag("walkthrough"),
    ) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TextButton(
                onClick = onDone,
                modifier = Modifier
                    .align(Alignment.End)
                    .heightIn(min = Dimens.MinTouchTarget)
                    .padding(horizontal = Dimens.SpaceS)
                    .testTag("walkthrough_skip"),
            ) { Text(stringResource(R.string.walkthrough_skip)) }
            HorizontalPager(pagerState, Modifier.weight(1f).fillMaxWidth()) { page ->
                StepPage(steps[page], onOpenTool)
            }
            Column(
                Modifier
                    .widthIn(max = CONTENT_WIDTH)
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StepDots(current = pagerState.currentPage, count = steps.size)
                val first = pagerState.currentPage == 0
                val last = pagerState.currentPage == steps.lastIndex
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!first) {
                        OutlinedButton(
                            onClick = { goTo(pagerState.currentPage - 1) },
                            shape = RoundedCornerShape(Dimens.ButtonCorner),
                            modifier = Modifier
                                .heightIn(min = Dimens.PrimaryButtonHeight)
                                .testTag("walkthrough_back"),
                        ) { Text(stringResource(R.string.walkthrough_back)) }
                    }
                    PrimaryActionButton(
                        text = stringResource(if (last) R.string.walkthrough_start else R.string.walkthrough_next),
                        onClick = { if (last) onDone() else goTo(pagerState.currentPage + 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("walkthrough_next"),
                    )
                }
            }
        }
    }
}

/** Centred when it fits; scrolls in landscape and with large text. */
@Composable
private fun StepPage(step: WalkthroughStep, onOpenTool: (TopLevelDestination) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .widthIn(max = CONTENT_WIDTH)
                .padding(Dimens.SpaceL),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // On a phone held sideways the height goes to the text and the button instead.
            if (windowHeight() >= MIN_HERO_HEIGHT) StepHero(step.art)
            Text(
                stringResource(step.title),
                // Long words (Tamil, Malayalam) would break in the middle at the largest text sizes.
                style = with(MaterialTheme.typography) {
                    if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) titleMedium else headlineSmall
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(step.body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            step.tool?.let { tool ->
                OutlinedButton(
                    onClick = { onOpenTool(tool) },
                    shape = RoundedCornerShape(Dimens.ButtonCorner),
                    modifier = Modifier
                        .heightIn(min = Dimens.MinTouchTarget)
                        .testTag("walkthrough_try_${tool.name.lowercase()}"),
                ) { Text(stringResource(R.string.walkthrough_try, stringResource(tool.label))) }
            }
        }
    }
}

@Composable
private fun StepHero(art: StepArt) {
    val brand = LocalBrandColors.current
    Box(
        Modifier
            .size(HERO_SIZE)
            .clip(CircleShape)
            .background(brand.badgeBrush),
        contentAlignment = Alignment.Center,
    ) {
        when (art) {
            is StepArt.Symbol -> Icon(
                art.icon,
                contentDescription = null,
                tint = brand.onBadge,
                modifier = Modifier.size(HERO_ICON),
            )
            StepArt.Language -> LanguageSwitchIcon(size = HERO_LANGUAGE_ICON)
        }
    }
}

/** "Step 3 of 7" over a row of dots; both come from the number of steps. Read out once, as the text. */
@Composable
private fun StepDots(current: Int, count: Int) {
    val position = stringResource(R.string.walkthrough_step_of, current + 1, count)
    Text(
        position,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("walkthrough_position"),
    )
    Row(
        Modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        repeat(count) { index ->
            val color = with(MaterialTheme.colorScheme) { if (index == current) primary else outlineVariant }
            Box(
                Modifier
                    .size(Dimens.SpaceS)
                    .background(color, CircleShape),
            )
        }
    }
}

private val CONTENT_WIDTH = 480.dp
private val HERO_SIZE = 112.dp
private val HERO_ICON = 56.dp
private val HERO_LANGUAGE_ICON = 64.dp
private val MIN_HERO_HEIGHT = 480.dp
private const val LARGE_FONT_SCALE = 1.3f

@AllPreviews
@Composable
private fun WalkthroughPreview() {
    MffTheme(dynamicColor = false) { WalkthroughScreen(onDone = {}, onOpenTool = {}) }
}
