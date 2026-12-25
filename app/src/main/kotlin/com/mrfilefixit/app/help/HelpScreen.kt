package com.mrfilefixit.app.help

import android.content.ClipData
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.mrfilefixit.app.R
import com.mrfilefixit.app.rating.openPlayListing
import com.mrfilefixit.app.support.emailSponsorship
import com.mrfilefixit.core.domain.support.Sponsorship
import com.mrfilefixit.core.ui.components.AnimatedIconButton
import com.mrfilefixit.core.ui.components.BrandButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme
import kotlinx.coroutines.launch

private class Faq(@StringRes val question: Int, @StringRes val answer: Int)

private val faqs = listOf(
    Faq(R.string.faq_saved_q, R.string.faq_saved_a),
    Faq(R.string.faq_upload_q, R.string.faq_upload_a),
    Faq(R.string.faq_rejected_q, R.string.faq_rejected_a),
    Faq(R.string.faq_size_q, R.string.faq_size_a),
    Faq(R.string.faq_open_q, R.string.faq_open_a),
    Faq(R.string.faq_scan_q, R.string.faq_scan_a),
)

/**
 * Answers to common questions, all offline, plus the walkthrough again and the way to reach the developer. The
 * "Sponsorship and privacy" group comes after the existing questions, and the data and privacy promise closes the page.
 */
@Composable
internal fun HelpScreen(onBack: () -> Unit, onShowWalkthrough: () -> Unit, onOpenSponsor: (() -> Unit)? = null) {
    val context = LocalContext.current
    ToolScaffold(
        title = stringResource(R.string.help_title),
        onBack = onBack,
        modifier = Modifier.testTag("help"),
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = Dimens.CardMaxWidth)
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                SectionCard(Modifier.fillMaxWidth()) {
                    faqs.forEachIndexed { index, faq ->
                        if (index > 0) HorizontalDivider()
                        FaqItem(faq)
                    }
                }
                SponsorshipFaqs(onOpenSponsor)
                HelpAction(
                    title = R.string.help_walkthrough_title,
                    body = R.string.help_walkthrough_body,
                    button = R.string.help_walkthrough_button,
                    onClick = onShowWalkthrough,
                    tag = "help_walkthrough",
                )
                HelpAction(
                    title = R.string.help_contact_title,
                    body = R.string.help_contact_body,
                    button = R.string.help_contact_button,
                    onClick = { context.openPlayListing() },
                    tag = "help_contact",
                )
                PrivacyAssuranceCard()
            }
        }
    }
}

/** A question that opens its answer. TalkBack hears whether it is expanded and can expand or collapse it. */
@Composable
private fun FaqItem(faq: Faq, answer: String? = null, extra: (@Composable () -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (open) HALF_TURN else 0f, label = "faq_chevron")
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { open = !open }
            .semantics(mergeDescendants = true) {
                val toggle = {
                    open = !open
                    true
                }
                if (open) collapse(action = toggle) else expand(action = toggle)
            }
            .padding(vertical = Dimens.SpaceS),
    ) {
        Row(
            Modifier.heightIn(min = Dimens.MinTouchTarget),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Questions: bold, in the brand heading colour (5.9:1 on light cards, 9.8:1 on dark ones). Answers below
            // keep their own style.
            Text(
                stringResource(faq.question),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            // The chevron turns over as the answer opens (transform only, so it costs no layout).
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = chevron },
            )
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                Text(
                    answer ?: stringResource(faq.answer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                extra?.invoke()
            }
        }
    }
}

@Composable
private fun HelpAction(
    @StringRes title: Int,
    @StringRes body: Int,
    @StringRes button: Int,
    onClick: () -> Unit,
    tag: String,
) {
    SectionCard(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(title))
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
        // "Start walkthrough" and "Open Google Play" use the same brand button as every other primary action.
        BrandButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(stringResource(button)) }
    }
}

@AllPreviews
@Composable
private fun HelpPreview() {
    MffTheme(dynamicColor = false) { HelpScreen(onBack = {}, onShowWalkthrough = {}, onOpenSponsor = {}) }
}

/**
 * "Sponsorship and privacy": how to sponsor (with the address as a tappable email link and a Copy button), what
 * sponsors do and do not get, and whether the app is becoming paid. Amounts and the address come from [Sponsorship].
 */
@Composable
private fun SponsorshipFaqs(onOpenSponsor: (() -> Unit)?) {
    val (community, featured) = Sponsorship.tiers
    SectionHeader(stringResource(R.string.help_sponsor_section), Modifier.padding(top = Dimens.SpaceS))
    SectionCard(Modifier.fillMaxWidth().testTag("help_sponsorship")) {
        FaqItem(
            Faq(R.string.faq_sponsor_q, R.string.faq_sponsor_a),
            answer = stringResource(
                R.string.faq_sponsor_a,
                Sponsorship.formatInr(community.amountInr),
                Sponsorship.formatInr(featured.amountInr),
            ),
            extra = { SponsorContact(onOpenSponsor) },
        )
        HorizontalDivider()
        FaqItem(Faq(R.string.faq_sponsor_receive_q, R.string.faq_sponsor_receive_a))
        HorizontalDivider()
        FaqItem(Faq(R.string.faq_paid_q, R.string.faq_paid_a))
    }
}

/** The sponsorship address as a mailto link, a Copy button, and the way to the tiers. */
@Composable
private fun SponsorContact(onOpenSponsor: (() -> Unit)?) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.sponsor_email_copied)
    val noEmailApp = stringResource(R.string.sponsor_no_email_app)
    val copy: (String) -> Unit = { message ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Email", Sponsorship.CONTACT_EMAIL)))
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            buildAnnotatedString {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "email",
                        styles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)),
                    ) { if (!context.emailSponsorship()) copy(noEmailApp) },
                ) { append(Sponsorship.CONTACT_EMAIL) }
            },
            style = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.primary,
                textDirection = TextDirection.Ltr,
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("help_sponsor_email"),
        )
        AnimatedIconButton(
            icon = Icons.Filled.ContentCopy,
            contentDescription = stringResource(R.string.sponsor_copy_email),
            onClick = { copy(copied) },
            modifier = Modifier.testTag("help_copy_email"),
        )
    }
    if (onOpenSponsor != null) {
        TextButton(onClick = onOpenSponsor, modifier = Modifier.heightIn(min = Dimens.MinTouchTarget)) {
            Text(stringResource(R.string.faq_sponsor_tiers_button))
        }
    }
}

/** The closing card: how files and personal data are protected, in words that match what the app really does. */
@Composable
private fun PrivacyAssuranceCard() {
    OutlinedCard(
        shape = RoundedCornerShape(Dimens.CardCorner),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("help_privacy"),
    ) {
        Column(Modifier.padding(Dimens.SectionPadding), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.faq_privacy_q),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(stringResource(R.string.faq_privacy_a), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private const val HALF_TURN = 180f
