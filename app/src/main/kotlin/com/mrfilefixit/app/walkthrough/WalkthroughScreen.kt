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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrfilefixit.app.R
import com.mrfilefixit.app.navigation.TopLevelDestination
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.windowHeight
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme
import kotlinx.coroutines.launch

/** One step. [tool] is the tool the step is about; its button leaves the walkthrough and opens it. */
private enum class WalkthroughStep(
    @StringRes val title: Int,
    @StringRes val body: Int,
    val tool: TopLevelDestination?,
) {
    WELCOME(R.string.walkthrough_welcome_title, R.string.walkthrough_welcome_body, null),
    PHOTOS(R.string.walkthrough_photos_title, R.string.walkthrough_photos_body, TopLevelDestination.IMAGE),
    PDF(R.string.walkthrough_pdf_title, R.string.walkthrough_pdf_body, TopLevelDestination.PDF),
    SCAN(R.string.walkthrough_scan_title, R.string.walkthrough_scan_body, TopLevelDestination.SCAN),
    ;

    val icon: ImageVector get() = tool?.icon ?: Icons.Filled.AutoFixHigh
}

/**
 * Four short steps for people new to the app, also reachable from Help. Every step can be skipped, and a step about a
 * tool can open that tool straight away. Back goes to the previous step, and from the first one it skips.
 */
@Composable
internal fun WalkthroughScreen(onDone: () -> Unit, onOpenTool: (TopLevelDestination) -> Unit) {
    val steps = WalkthroughStep.entries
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
                val last = pagerState.currentPage == steps.lastIndex
                PrimaryActionButton(
                    text = stringResource(if (last) R.string.walkthrough_start else R.string.walkthrough_next),
                    onClick = { if (last) onDone() else goTo(pagerState.currentPage + 1) },
                    modifier = Modifier.testTag("walkthrough_next"),
                )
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
            if (windowHeight() >= MIN_HERO_HEIGHT) StepHero(step.icon)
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
private fun StepHero(icon: ImageVector) {
    Box(
        Modifier
            .size(HERO_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(HERO_ICON),
        )
    }
}

@Composable
private fun StepDots(current: Int, count: Int) {
    val position = stringResource(CoreR.string.preview_page_of, current + 1, count)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = position },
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
private val MIN_HERO_HEIGHT = 480.dp
private const val LARGE_FONT_SCALE = 1.3f

@AllPreviews
@Composable
private fun WalkthroughPreview() {
    MffTheme(dynamicColor = false) { WalkthroughScreen(onDone = {}, onOpenTool = {}) }
}
