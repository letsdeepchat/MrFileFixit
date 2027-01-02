package com.mrfilefixit.app.support

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.sp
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

/** A sponsor as the launch credit shows it: a name, an optional bundled logo and an optional tagline. */
internal data class SponsorCredit(val name: String, val logo: Int? = null, val tagline: String? = null)

internal fun Sponsor.toCredit() = SponsorCredit(name, SponsorLogos.logos[logoKey], tagline)

/**
 * Full-screen demo of the sponsor launch credit. Returns by itself after a few seconds (longer if the user has asked
 * Android for more time to act), with the close button, or with Back.
 */
@Composable
internal fun SponsorPreviewOverlay(onDismiss: () -> Unit) {
    SplashDialog(onDismiss) {
        SponsorSplash(
            credit = Sponsorship.demoSponsor.toCredit(),
            onClose = onDismiss,
            demo = true,
            autoReturnMillis = PREVIEW_MILLIS,
            onTimeout = onDismiss,
            modifier = Modifier.testTag("sponsor_preview"),
        )
    }
}

/**
 * The real launch credit, shown over the app once per start when [Sponsorship.launchSponsor] is set and switched on.
 * Draws nothing while it is null, which is the case until there is a real sponsor.
 */
@Composable
internal fun LaunchSponsorCredit(sponsor: Sponsor? = Sponsorship.activeLaunchSponsor) {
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
    val motion = rememberInfiniteTransition(label = "sponsor_motion")
    val glow by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(GLOW_MILLIS, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    val drift by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DRIFT_MILLIS, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    val sheen = remember { Animatable(0f) }
    LaunchedEffect(Unit) { sheen.animateTo(1f, tween(SHEEN_MILLIS, SHEEN_DELAY, FastOutSlowInEasing)) }
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.linearGradient(PageStops)),
    ) {
        Aurora(drift)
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
                        enter = fadeIn(tween(ENTER_MILLIS)) +
                            scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), LOGO_START),
                    ) {
                        AppMark(glow)
                    }
                }
                val creditCard: @Composable () -> Unit = {
                    androidx.compose.animation.AnimatedVisibility(
                        visibleState = appear,
                        enter = fadeIn(tween(ENTER_MILLIS, CREDIT_DELAY)) +
                            slideInVertically(tween(ENTER_MILLIS, CREDIT_DELAY)) { it / 2 },
                    ) {
                        CreditCard(credit, sheen.value)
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

/** The app's own launch logo (the wand disc of the launch screen), with a slow glow behind it, name and tagline. */
@Composable
private fun AppMark(glow: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.size(LOGO_HALO.dp), contentAlignment = Alignment.Center) {
            // Soft light behind the logo that breathes with [glow].
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = HALO_MIN + (1f - HALO_MIN) * glow
                        scaleY = scaleX
                        alpha = HALO_ALPHA_MIN + (HALO_ALPHA_MAX - HALO_ALPHA_MIN) * glow
                    }
                    .background(
                        Brush.radialGradient(listOf(Color.White.copy(alpha = HALO_CORE), Color.Transparent)),
                        CircleShape,
                    ),
            )
            Box(
                Modifier
                    .size(LOGO_DISC.dp)
                    .shadow(LOGO_SHADOW.dp, CircleShape, ambientColor = Glow, spotColor = Glow)
                    .clip(CircleShape)
                    .border(RING.dp, Brush.linearGradient(RingStops), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                // splash_logo is drawn on a 108 canvas with the disc in its middle two thirds.
                Image(
                    painterResource(R.drawable.splash_logo),
                    contentDescription = null,
                    modifier = Modifier.requiredSize((LOGO_DISC * SPLASH_CANVAS_SCALE).dp),
                )
            }
        }
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(
                textDirection = TextDirection.Ltr,
                shadow = Shadow(Color.Black.copy(alpha = TEXT_SHADOW), blurRadius = TEXT_SHADOW_BLUR),
            ),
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

/**
 * "Sponsored by" between two fading rules, then the sponsor's logo on a dark glass tile with a lit edge, the name in
 * the sponsor gradient and an optional tagline, on a frosted card a light sheen sweeps across once.
 */
@Composable
private fun CreditCard(credit: SponsorCredit, sheen: Float) {
    val shape = RoundedCornerShape(CREDIT_CORNER.dp)
    Column(
        Modifier
            .padding(bottom = Dimens.SpaceS)
            .widthIn(max = CREDIT_WIDTH.dp)
            .fillMaxWidth()
            .shadow(CREDIT_SHADOW.dp, shape, ambientColor = Glow, spotColor = Glow)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassTop, GlassBottom)))
            .drawWithContent {
                drawContent()
                // One diagonal sheen that crosses the card as [sheen] goes from 0 to 1.
                val x = -size.width + sheen * size.width * 2f
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = SHEEN_ALPHA), Color.Transparent),
                        start = Offset(x, 0f),
                        end = Offset(x + size.width * SHEEN_WIDTH, size.height),
                    ),
                )
            }
            .border(1.dp, Brush.linearGradient(RingStops.map { it.copy(alpha = EDGE_ALPHA) }), shape)
            .padding(horizontal = Dimens.SectionPadding, vertical = Dimens.SpaceL)
            .semantics(mergeDescendants = true) {}
            .testTag("sponsor_credit"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        ) {
            Rule(Modifier.weight(1f), fadeToStart = true)
            Text(
                stringResource(R.string.sponsors_featured),
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = LABEL_SPACING.sp),
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = SOFT_TEXT),
            )
            Rule(Modifier.weight(1f), fadeToStart = false)
        }
        SponsorMark(credit)
        Text(
            credit.name,
            style = MaterialTheme.typography.headlineMedium.copy(
                textDirection = TextDirection.Ltr,
                brush = Brush.linearGradient(NameStops),
                shadow = Shadow(Color.Black.copy(alpha = TEXT_SHADOW), blurRadius = TEXT_SHADOW_BLUR),
            ),
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        credit.tagline?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = SOFT_TEXT),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A thin line that fades out away from the label between two of them. */
@Composable
private fun Rule(modifier: Modifier, fadeToStart: Boolean) {
    val stops = listOf(Color.Transparent, Color.White.copy(alpha = EDGE_ALPHA))
    Box(
        modifier
            .widthIn(max = RULE_WIDTH.dp)
            .height(1.dp)
            .background(Brush.horizontalGradient(if (fadeToStart) stops else stops.reversed())),
    )
}

/**
 * The sponsor's bundled logo on a dark rounded tile (logos such as Lokira Labs' are made for dark backgrounds), or
 * its initials in a white disc when it has none.
 */
@Composable
private fun SponsorMark(credit: SponsorCredit) {
    if (credit.logo != null) {
        val tile = RoundedCornerShape(TILE_CORNER.dp)
        Box(
            Modifier
                .size(SPONSOR_TILE.dp)
                .shadow(TILE_SHADOW.dp, tile, ambientColor = Glow, spotColor = Glow)
                .clip(tile)
                .background(Brush.radialGradient(listOf(TileCenter, TileEdge)))
                .border(1.dp, Brush.linearGradient(NameStops.map { it.copy(alpha = EDGE_ALPHA) }), tile)
                .testTag("sponsor_logo"),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(credit.logo),
                contentDescription = null,
                modifier = Modifier.size((SPONSOR_TILE * LOGO_IN_TILE).dp),
            )
        }
    } else {
        Box(
            Modifier
                .size(SPONSOR_MARK.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                initials(credit.name),
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                fontWeight = FontWeight.ExtraBold,
                color = SplashStops[1],
            )
        }
    }
}

/** Three big soft lights drifting slowly over the gradient: the "aurora" behind everything. */
@Composable
private fun Aurora(drift: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * AURORA_RADIUS
        fun light(color: Color, x: Float, y: Float) = drawCircle(
            Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(x, y), radius = r),
            radius = r,
            center = Offset(x, y),
        )
        light(AuroraPink, w * (AURORA_A + AURORA_SWING * drift), h * AURORA_LOW)
        light(AuroraTeal, w * (1f - AURORA_A - AURORA_SWING * drift), h * AURORA_HIGH)
        light(AuroraViolet, w * HALF, h * (HALF + AURORA_SWING * (drift - HALF)))
        // A few fixed sparkles.
        Sparkles.forEach { (fx, fy, fr) ->
            val alpha = SPARKLE_ALPHA * (HALF + drift * HALF)
            drawCircle(Color.White.copy(alpha = alpha), fr.dp.toPx(), Offset(w * fx, h * fy))
        }
    }
}

/** "Lokira Labs" -> "LL": the first letter of the first two words. */
internal fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

/** The launcher icon's gradient: blue, violet, pink (ic_launcher_background.xml); used for the initials disc. */
private val SplashStops = listOf(Color(0xFF2A6BE0), Color(0xFF4A4FC8), Color(0xFFB0397F))

/**
 * The page: deep night indigo into the brand violet and pink, so a dark sponsor logo and white text both stand out.
 * White text on every stop is above 4.5:1.
 */
private val PageStops = listOf(Color(0xFF140C3A), Color(0xFF3A2A9E), Color(0xFF7A2E9A), Color(0xFFB0397F))
private val RingStops = listOf(Color(0xFF8FD3FF), Color(0xFFFFFFFF), Color(0xFFFF9AD0))
private val NameStops = listOf(Color(0xFFB5F5FF), Color(0xFFE3D6FF), Color(0xFFFFC2E6))
private val Glow = Color(0xFF7B5CFF)
private val GlassTop = Color.White.copy(alpha = 0.18f)
private val GlassBottom = Color.White.copy(alpha = 0.07f)
private val TileCenter = Color(0xFF2B2170)
private val TileEdge = Color(0xFF120B36)
private val AuroraPink = Color(0x66FF5FB0)
private val AuroraTeal = Color(0x5546E0E0)
private val AuroraViolet = Color(0x447B5CFF)

/** Sparkles as (x fraction, y fraction, radius dp). */
private val Sparkles = listOf(
    Triple(0.12f, 0.18f, 1.5f),
    Triple(0.86f, 0.12f, 2f),
    Triple(0.78f, 0.36f, 1.2f),
    Triple(0.2f, 0.52f, 1.8f),
    Triple(0.9f, 0.64f, 1.4f),
    Triple(0.1f, 0.82f, 1.2f),
    Triple(0.66f, 0.9f, 1.6f),
)

/** How long the demo stays before it returns to Become a Sponsor, and how long a real launch credit stays. */
internal const val PREVIEW_MILLIS = 6_000L
internal const val LAUNCH_MILLIS = 1_500L

private const val ENTER_MILLIS = 700
private const val CREDIT_DELAY = 400
private const val SHEEN_DELAY = 900
private const val SHEEN_MILLIS = 1_400
private const val GLOW_MILLIS = 2_400
private const val DRIFT_MILLIS = 7_000
private const val LOGO_START = 0.6f
private const val LOGO_DISC = 112
private const val LOGO_HALO = 180
private const val LOGO_SHADOW = 24
private const val RING = 3
private const val SPLASH_CANVAS_SCALE = 1.5f
private const val HALO_MIN = 0.85f
private const val HALO_ALPHA_MIN = 0.35f
private const val HALO_ALPHA_MAX = 0.75f
private const val HALO_CORE = 0.35f
private const val SPONSOR_MARK = 44
private const val SPONSOR_TILE = 112
private const val LOGO_IN_TILE = 0.86f
private const val TILE_CORNER = 28
private const val TILE_SHADOW = 16
private const val CREDIT_WIDTH = 420
private const val CREDIT_CORNER = 28
private const val CREDIT_SHADOW = 20
private const val RULE_WIDTH = 72
private const val LABEL_SPACING = 2
private const val PROGRESS_WIDTH = 240
private const val WIDE_MIN = 600
private const val GLASS_ALPHA = 0.16f
private const val EDGE_ALPHA = 0.45f
private const val TRACK_ALPHA = 0.3f
private const val SOFT_TEXT = 0.9f
private const val SHEEN_ALPHA = 0.22f
private const val SHEEN_WIDTH = 0.6f
private const val TEXT_SHADOW = 0.35f
private const val TEXT_SHADOW_BLUR = 12f
private const val AURORA_RADIUS = 0.55f
private const val AURORA_A = 0.15f
private const val AURORA_SWING = 0.12f
private const val AURORA_LOW = 0.85f
private const val AURORA_HIGH = 0.2f
private const val SPARKLE_ALPHA = 0.7f
private const val HALF = 0.5f

@AllPreviews
@Composable
private fun SponsorSplashPreview() {
    MffTheme(dynamicColor = false) {
        SponsorSplash(credit = Sponsorship.demoSponsor.toCredit(), onClose = {}, demo = true)
    }
}
