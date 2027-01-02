package com.mrfilefixit.app.support

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.support.SponsorRecognition
import com.mrfilefixit.core.domain.support.SponsorTier
import com.mrfilefixit.core.domain.support.Sponsorship
import com.mrfilefixit.core.domain.support.emailBody
import com.mrfilefixit.core.ui.components.IconBadge
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.core.ui.theme.MffTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Become a Sponsor. A mission note, the two tiers from [Sponsorship] with exactly what is and is not included, the
 * compliance and independence notice, and a way to get in touch: an email draft or the copied address. There is no
 * payment in the app (see the policy note in [Sponsorship]); every user gets the same app either way.
 */
@Composable
internal fun SponsorScreen(onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var previewing by rememberSaveable { mutableStateOf(false) }
    if (previewing) SponsorPreviewOverlay(onDismiss = { previewing = false })
    ToolScaffold(
        title = stringResource(R.string.sponsor_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.testTag("sponsor"),
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM)) {
                    Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.sponsor_mission), style = MaterialTheme.typography.bodyLarge)
                }
                PreviewCard(onPreview = { previewing = true })
                Sponsorship.tiers.forEach { TierCard(it) }
                IndependenceNotice()
                ContactCard(snackbar, scope)
                SponsorsCard(Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * "Preview sponsor experience": opens [SponsorPreviewOverlay], a full-screen demo of the launch credit with the
 * sample brand. Styled like the first-sponsor card (brand gradient border and tint) so it stands out on the screen.
 */
@Composable
private fun PreviewCard(onPreview: () -> Unit) {
    val brand = LocalBrandColors.current
    val shape = RoundedCornerShape(Dimens.CardCorner)
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sponsor_preview_card")
            .border(BorderStroke(FIRST_BORDER.dp, brand.buttonBrush), shape),
        shape = shape,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = FIRST_ELEVATION.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(brand.badgeBrush, alpha = FIRST_TINT)
                .padding(Dimens.SectionPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                IconBadge(Icons.Filled.Visibility, size = Dimens.IconBadgeSmall)
                Text(
                    stringResource(R.string.sponsor_preview_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
            Text(
                stringResource(R.string.sponsor_preview_body, Sponsorship.DEMO_SPONSOR_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PrimaryActionButton(
                text = stringResource(R.string.sponsor_preview_button),
                onClick = onPreview,
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.testTag("sponsor_preview_button"),
            )
        }
    }
}

@Composable
private fun TierCard(tier: SponsorTier) {
    val featured = tier.recognition == SponsorRecognition.FEATURED_WITH_LOGO
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(if (featured) 2.dp else 1.dp, if (featured) colors.primary else colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sponsor_tier_${tier.id}"),
    ) {
        Column(Modifier.padding(Dimens.SectionPadding), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (featured) Icon(Icons.Filled.Star, contentDescription = null, tint = colors.primary)
                Text(
                    stringResource(if (featured) R.string.sponsor_tier_featured else R.string.sponsor_tier_community),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                Sponsorship.formatInr(tier.amountInr),
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
                fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
            Text(
                stringResource(
                    if (tier.durationMonths >= YEAR) R.string.sponsor_annual else R.string.sponsor_quarterly,
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            SectionHeader(stringResource(R.string.sponsor_includes))
            Point(
                Icons.Filled.Check,
                stringResource(if (featured) R.string.sponsor_benefit_featured else R.string.sponsor_benefit_name),
            )
            Point(Icons.Filled.Check, stringResource(R.string.sponsor_benefit_duration))
            SectionHeader(stringResource(R.string.sponsor_excludes))
            Point(Icons.Filled.Close, stringResource(R.string.sponsor_not_features), muted = true)
            Point(Icons.Filled.Close, stringResource(R.string.sponsor_not_control), muted = true)
            Point(Icons.Filled.Close, stringResource(R.string.sponsor_not_data), muted = true)
        }
    }
}

@Composable
private fun IndependenceNotice() {
    SectionCard(Modifier.fillMaxWidth().testTag("sponsor_notice")) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.sponsor_notice_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(stringResource(R.string.sponsor_notice_voluntary), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.sponsor_notice_no_features), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.sponsor_notice_no_control), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ContactCard(snackbar: SnackbarHostState, scope: CoroutineScope) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val copied = stringResource(R.string.sponsor_email_copied)
    val noEmailApp = stringResource(R.string.sponsor_no_email_app)
    val copy: (String) -> Unit = { message ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Email", Sponsorship.CONTACT_EMAIL)))
            snackbar.showSnackbar(message)
        }
    }
    SectionCard(Modifier.fillMaxWidth().testTag("sponsor_contact")) {
        SectionHeader(stringResource(R.string.sponsor_contact_title))
        Text(stringResource(R.string.sponsor_contact_body), style = MaterialTheme.typography.bodyMedium)
        SelectionContainer {
            Text(
                Sponsorship.CONTACT_EMAIL,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("sponsor_email"),
            )
        }
        PrimaryActionButton(
            text = stringResource(R.string.sponsor_contact_button),
            onClick = { if (!context.emailSponsorship()) copy(noEmailApp) },
            icon = Icons.Filled.Email,
            modifier = Modifier.testTag("sponsor_contact_button"),
        )
        OutlinedButton(
            onClick = { copy(copied) },
            shape = RoundedCornerShape(Dimens.ButtonCorner),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag("sponsor_copy_email"),
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null)
            Text(stringResource(R.string.sponsor_copy_email), Modifier.padding(start = Dimens.SpaceS))
        }
    }
}

/**
 * The Sponsors acknowledgment, shown on Support the developer and on Become a Sponsor. Featured sponsors come first
 * with their logo; until there is a real sponsor it shows the "Be the first sponsor" invitation ([FirstSponsorCard]).
 * Nothing is ever made up. [onBecomeSponsor] adds a button that opens Become a Sponsor (Support screen only).
 */
@Composable
internal fun SponsorsCard(modifier: Modifier = Modifier, onBecomeSponsor: (() -> Unit)? = null) {
    val sponsors = Sponsorship.currentSponsors
    if (sponsors.isEmpty()) {
        FirstSponsorCard(modifier, onBecomeSponsor)
        return
    }
    val tiers = Sponsorship.tiers.associateBy { it.id }
    SectionCard(modifier.testTag("sponsors")) {
        SectionHeader(stringResource(R.string.sponsors_title))
        val (featured, community) = sponsors.partition {
            tiers[it.tierId]?.recognition == SponsorRecognition.FEATURED_WITH_LOGO
        }
        featured.forEach { sponsor ->
            Text(stringResource(R.string.sponsors_featured), style = MaterialTheme.typography.labelLarge)
            Row(
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SponsorLogos.logos[sponsor.logoKey]?.let { logo ->
                    Image(painterResource(logo), contentDescription = null, modifier = Modifier.size(LOGO.dp))
                }
                Text(sponsor.name, style = MaterialTheme.typography.titleMedium)
            }
        }
        community.forEach { sponsor -> Text(sponsor.name, style = MaterialTheme.typography.bodyLarge) }
    }
}

/**
 * "Be the first sponsor", made to stand out without looking like an ad: an elevated card with the brand blue + pink
 * gradient as its border and a soft tint of the same blend behind it, a star badge and a large headline. Colours
 * come from [LocalBrandColors] and the colour scheme, so light, dark and wallpaper colours all keep their contrast:
 * text sits on the card surface in onSurface / onSurfaceVariant, and the tint stays light enough not to change that.
 * Everything wraps instead of clipping at large font sizes.
 */
@Composable
private fun FirstSponsorCard(modifier: Modifier, onBecomeSponsor: (() -> Unit)?) {
    val brand = LocalBrandColors.current
    val shape = RoundedCornerShape(Dimens.CardCorner)
    ElevatedCard(
        modifier = modifier
            .testTag("sponsors")
            .border(BorderStroke(FIRST_BORDER.dp, brand.buttonBrush), shape),
        shape = shape,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = FIRST_ELEVATION.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(brand.badgeBrush, alpha = FIRST_TINT)
                .padding(Dimens.SectionPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                IconBadge(Icons.Filled.Star, size = Dimens.IconBadgeSmall)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.sponsors_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.sponsors_empty),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("sponsors_empty"),
                    )
                }
            }
            Text(
                stringResource(R.string.sponsors_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onBecomeSponsor != null) {
                PrimaryActionButton(
                    text = stringResource(R.string.support_sponsor_button),
                    onClick = onBecomeSponsor,
                    icon = Icons.Filled.Handshake,
                    modifier = Modifier.testTag("sponsors_become"),
                )
            }
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String, muted: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Opens the user's email app with a draft to the developer (subject and a body listing both tiers). An email intent
 * only: no browser, no payment. Returns false when there is no email app.
 */
internal fun Context.emailSponsorship(): Boolean {
    val email = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(Sponsorship.CONTACT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, Sponsorship.EMAIL_SUBJECT)
        .putExtra(Intent.EXTRA_TEXT, Sponsorship.emailBody())
    return try {
        startActivity(email)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/**
 * Bundled sponsor logos, by [com.mrfilefixit.core.domain.support.Sponsor.logoKey]. "lokira_labs" is the sample brand
 * of the preview demo only; a real sponsor's logo is added here under its own key.
 */
internal object SponsorLogos {
    val logos: Map<String?, Int> = mapOf("lokira_labs" to R.drawable.sponsor_lokira_labs)
}

private const val YEAR = 12
private const val LOGO = 48
private const val FIRST_BORDER = 2
private const val FIRST_ELEVATION = 3

/** Strength of the brand tint behind the first-sponsor card: noticeable, but text contrast stays that of the card. */
private const val FIRST_TINT = 0.45f

@AllPreviews
@Composable
private fun SponsorPreview() {
    MffTheme(dynamicColor = false) { SponsorScreen(onBack = {}) }
}
