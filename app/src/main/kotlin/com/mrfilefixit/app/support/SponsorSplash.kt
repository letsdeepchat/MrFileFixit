package com.mrfilefixit.app.support

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.support.Sponsor
import com.mrfilefixit.core.domain.support.Sponsorship
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme

/*
 * The sponsor launch credit: Mr File Fixit's logo and name on the brand violet-pink gradient, with "Sponsored by" and
 * the sponsor's logo (or monogram) and name below. One composable serves both places it can appear:
 *
 *  - the "Preview sponsor experience" demo on Become a Sponsor ([SponsorPreviewOverlay]), with the sample brand
 *    [Sponsorship.DEMO_SPONSOR_NAME], a "Demo preview" label and a close button;
 *  - the real launch credit ([LaunchSponsorCredit]), shown once per start only when [Sponsorship.launchSponsor] is
 *    set. It is null for now, so the real launch stays sponsor-free and that path draws nothing.
 *
 * The colours are fixed, the same stops as the launcher icon, so the credit looks the same in light and dark mode and
 * with wallpaper colours. White text on every stop is above 4.5:1.
 */

/** A sponsor as the launch credit shows it: a name and an optional bundled logo. */
internal data class SponsorCredit(val name: String, val logo: Int? = null)

internal fun Sponsor.toCredit() = SponsorCredit(name, SponsorLogos.logos[logoKey])

/**
 * Full-screen demo of the sponsor launch credit. Returns by itself after a few seconds (longer if the user has asked
 * Android for more time to act), with the close button, or with Back.
 */
@Composable
internal fun SponsorPreviewOverlay(onDismiss: () -> Unit) {
    SplashDialog(onDismiss) {
        SponsorSplash(
            credit = SponsorCredit(Sponsorship.DEMO_SPONSOR_NAME),
            onClose = onDismiss,
            demo = true,
            autoReturnMillis = PREVIEW_MILLIS,
            onTimeout = onDismiss,
            modifier = Modifier.testTag("sponsor_preview"),
        )
    }
}

/**
 * The real launch credit, shown over the app once per start when [Sponsorship.launchSponsor] is set. Draws nothing
 * while it is null, which is the case until there is a real sponsor.
 */
@Composable
internal fun LaunchSponsorCredit(sponsor: Sponsor? = Sponsorship.launchSponsor) {
    if (sponsor == null) return
    var showing by rememberSaveable { mutableStateOf(true) }
    if (!showing) return
    SplashDialog(onDismiss = { showing = false }) {
        SponsorSplash(
            credit = sponsor.toCredit(),
            onClose = { showing = false },
            demo = false,
            autoReturnMillis = LAUNCH_MILLIS,
            onTimeout = { showing = false },
            modifier = Modifier.testTag("launch_sponsor"),
        )
    }
}

@Composable
private fun SplashDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        content = content,
    )
}

/**
 * The launch credit itself. [autoReturnMillis] is the time before [onTimeout]; the progress line along the bottom
 * shows it running out. The time is stretched to the user's accessibility timeout setting, if any.
 */
@Composable
internal fun SponsorSplash(
    credit: SponsorCredit,
    onClose: () -> Unit,
    demo: Boolean,
    modifier: Modifier = Modifier,
    autoReturnMillis: Long? = null,
    onTimeout: () -> Unit = {},
) {
    val accessibility = LocalAccessibilityManager.current
    val timeout = remember(autoReturnMillis, accessibility) {
        autoReturnMillis?.let {
            accessibility?.calculateRecommendedTimeoutMillis(
                it,
                containsIcons = true,
                containsText = true,
                containsControls = true,
            ) ?: it
        }
    }
    val progress = remember { Animatable(0f) }
    if (timeout != null && timeout < Long.MAX_VALUE) {
        LaunchedEffect(timeout) {
            progress.animateTo(1f, tween(timeout.toInt(), easing = LinearEasing))
            onTimeout()
        }
    }
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.linearGradient(SplashStops)),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(Dimens.ScreenPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopRow(demo = demo, onClose = onClose)
            // Logo in the middle, credit below (side by side on wide, short screens such as landscape phones);
            // scrolls instead of clipping at 200% font.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val logo: @Composable () -> Unit = {
                    androidx.compose.animation.AnimatedVisibility(
                        visibleState = appear,
                        enter = fadeIn(tween(ENTER_MILLIS)) + scaleIn(tween(ENTER_MILLIS), LOGO_START),
                    ) {
                        AppMark()
                    }
                }
                val creditCard: @Composable () -> Unit = {
                    androidx.compose.animation.AnimatedVisibility(
                        visibleState = appear,
                        enter = fadeIn(tween(ENTER_MILLIS, CREDIT_DELAY)) +
                            slideInVertically(tween(ENTER_MILLIS, CREDIT_DELAY)) { it / 2 },
                    ) {
                        CreditCard(credit)
                    }
                }
                if (maxWidth > maxHeight && maxWidth >= WIDE_MIN.dp) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceXl, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { logo() }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { creditCard() }
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        logo()
                        creditCard()
                    }
                }
            }
            if (timeout != null && timeout < Long.MAX_VALUE) {
                val returning = stringResource(R.string.sponsor_preview_returning)
                LinearProgressIndicator(
                    progress = { progress.value },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = TRACK_ALPHA),
                    drawStopIndicator = {},
                    modifier = Modifier
                        .padding(top = Dimens.SpaceM)
                        .widthIn(max = PROGRESS_WIDTH.dp)
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .semantics { contentDescription = returning },
                )
            }
        }
    }
}

@Composable
private fun TopRow(demo: Boolean, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (demo) {
            Text(
                stringResource(R.string.sponsor_preview_badge),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = GLASS_ALPHA))
                    .border(1.dp, Color.White.copy(alpha = EDGE_ALPHA), CircleShape)
                    .padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceS)
                    .testTag("sponsor_preview_badge"),
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = onClose,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.White.copy(alpha = GLASS_ALPHA),
                contentColor = Color.White,
            ),
            modifier = Modifier
                .size(Dimens.MinTouchTarget)
                .testTag("sponsor_preview_close"),
        ) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.sponsor_preview_close))
        }
    }
}

/** The app's own logo (white wand disc, as on the launch screen) and name, with a short line under it. */
@Composable
private fun AppMark() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(
            Modifier
                .size(LOGO_DISC.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = GLASS_ALPHA))
                .border(2.dp, Color.White.copy(alpha = EDGE_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.AutoFixHigh,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(LOGO_GLYPH.dp),
            )
        }
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(textDirection = TextDirection.Ltr),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.sponsor_preview_tagline),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = SOFT_TEXT),
            textAlign = TextAlign.Center,
        )
    }
}

/** "Sponsored by" with the sponsor's logo (or initials) and name, on a frosted card. */
@Composable
private fun CreditCard(credit: SponsorCredit) {
    val shape = RoundedCornerShape(Dimens.CardCorner)
    Column(
        Modifier
            .padding(bottom = Dimens.SpaceS)
            .widthIn(max = CREDIT_WIDTH.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = GLASS_ALPHA))
            .border(1.dp, Color.White.copy(alpha = EDGE_ALPHA), shape)
            .padding(Dimens.SectionPadding)
            .semantics(mergeDescendants = true) {}
            .testTag("sponsor_credit"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        Text(
            stringResource(R.string.sponsors_featured),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = SOFT_TEXT),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SponsorMark(credit)
            Text(
                credit.name,
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.height(Dimens.SpaceXs))
    }
}

/** The sponsor's bundled logo, or its initials in a white disc while there is none (the demo brand has none). */
@Composable
private fun SponsorMark(credit: SponsorCredit) {
    Box(
        Modifier
            .size(SPONSOR_MARK.dp)
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        if (credit.logo != null) {
            Image(painterResource(credit.logo), contentDescription = null, modifier = Modifier.size(SPONSOR_MARK.dp))
        } else {
            Text(
                initials(credit.name),
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                fontWeight = FontWeight.ExtraBold,
                color = SplashStops[1],
            )
        }
    }
}

/** "Lokira Labs" -> "LL": the first letter of the first two words. */
internal fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

/** The launcher icon's gradient: blue, violet, pink (ic_launcher_background.xml). */
private val SplashStops = listOf(Color(0xFF2A6BE0), Color(0xFF4A4FC8), Color(0xFFB0397F))

/** How long the demo stays before it returns to Become a Sponsor, and how long a real launch credit stays. */
internal const val PREVIEW_MILLIS = 6_000L
internal const val LAUNCH_MILLIS = 1_500L

private const val ENTER_MILLIS = 600
private const val CREDIT_DELAY = 350
private const val LOGO_START = 0.8f
private const val LOGO_DISC = 112
private const val LOGO_GLYPH = 56
private const val SPONSOR_MARK = 44
private const val CREDIT_WIDTH = 420
private const val PROGRESS_WIDTH = 240
private const val WIDE_MIN = 600
private const val GLASS_ALPHA = 0.16f
private const val EDGE_ALPHA = 0.35f
private const val TRACK_ALPHA = 0.3f
private const val SOFT_TEXT = 0.88f

@AllPreviews
@Composable
private fun SponsorSplashPreview() {
    MffTheme(dynamicColor = false) {
        SponsorSplash(credit = SponsorCredit(Sponsorship.DEMO_SPONSOR_NAME), onClose = {}, demo = true)
    }
}
