package com.mrfilefixit.app.help

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import com.mrfilefixit.app.R
import com.mrfilefixit.app.rating.openPlayListing
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.MffTheme

private class Faq(@StringRes val question: Int, @StringRes val answer: Int)

private val faqs = listOf(
    Faq(R.string.faq_saved_q, R.string.faq_saved_a),
    Faq(R.string.faq_upload_q, R.string.faq_upload_a),
    Faq(R.string.faq_rejected_q, R.string.faq_rejected_a),
    Faq(R.string.faq_size_q, R.string.faq_size_a),
    Faq(R.string.faq_open_q, R.string.faq_open_a),
    Faq(R.string.faq_scan_q, R.string.faq_scan_a),
)

/** Answers to common questions, all offline, plus the walkthrough again and the way to reach the developer. */
@Composable
internal fun HelpScreen(onBack: () -> Unit, onShowWalkthrough: () -> Unit) {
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
            }
        }
    }
}

/** A question that opens its answer. TalkBack hears whether it is expanded and can expand or collapse it. */
@Composable
private fun FaqItem(faq: Faq) {
    var open by rememberSaveable { mutableStateOf(false) }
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
            Text(stringResource(faq.question), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(open) {
            Text(
                stringResource(faq.answer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(Dimens.ButtonCorner),
            modifier = Modifier
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag(tag),
        ) { Text(stringResource(button)) }
    }
}

@AllPreviews
@Composable
private fun HelpPreview() {
    MffTheme(dynamicColor = false) { HelpScreen(onBack = {}, onShowWalkthrough = {}) }
}
