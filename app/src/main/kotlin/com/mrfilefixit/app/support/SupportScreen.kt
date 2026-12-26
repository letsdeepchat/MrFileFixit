package com.mrfilefixit.app.support

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.mrfilefixit.app.R
import com.mrfilefixit.core.domain.support.Donation
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import kotlinx.coroutines.launch

/**
 * Optional support for the developer, Google Play policy-safe: two cards of plain, copyable text (payee name, UPI ID,
 * PayPal ID) and a Copy button each. No QR code, no link, no browser or payment intent, no Play Billing. Every tool
 * stays free and unlocked whether or not anyone supports.
 */
@Composable
fun SupportScreen(onBack: () -> Unit, onBecomeSponsor: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val say: (String) -> Unit = { message -> scope.launch { snackbar.showSnackbar(message) } }

    ToolScaffold(
        title = stringResource(R.string.support_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbar) },
        modifier = Modifier.testTag("support"),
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
                    Text(stringResource(R.string.support_intro), style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    stringResource(R.string.support_free_note),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("support_free_note"),
                )
                SectionCard(Modifier.fillMaxWidth().testTag("support_sponsor")) {
                    Text(
                        stringResource(R.string.support_sponsor_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(stringResource(R.string.support_sponsor_body), style = MaterialTheme.typography.bodyMedium)
                    PrimaryActionButton(
                        text = stringResource(R.string.support_sponsor_button),
                        onClick = onBecomeSponsor,
                        icon = Icons.Filled.Handshake,
                        modifier = Modifier.testTag("support_become_sponsor"),
                    )
                }
                CopyCard(
                    title = stringResource(R.string.support_upi_title),
                    idLabel = stringResource(R.string.support_upi_id_label),
                    id = Donation.UPI_ID,
                    buttonLabel = stringResource(R.string.support_copy_upi),
                    copiedMessage = stringResource(R.string.support_upi_copied),
                    clipLabel = "UPI ID",
                    tag = "upi",
                    say = say,
                )
                CopyCard(
                    title = stringResource(R.string.support_paypal_title),
                    idLabel = stringResource(R.string.support_paypal_id_label),
                    id = Donation.PAYPAL_ID,
                    buttonLabel = stringResource(R.string.support_copy_paypal),
                    copiedMessage = stringResource(R.string.support_paypal_copied),
                    clipLabel = "PayPal ID",
                    tag = "paypal",
                    say = say,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM)) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.support_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SponsorsCard(Modifier.fillMaxWidth(), onBecomeSponsor = onBecomeSponsor)
                Text(
                    stringResource(R.string.support_thanks),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Payee name and one ID as selectable plain text, and a button that copies only the ID. */
@Suppress("LongParameterList")
@Composable
private fun CopyCard(
    title: String,
    idLabel: String,
    id: String,
    buttonLabel: String,
    copiedMessage: String,
    clipLabel: String,
    tag: String,
    say: (String) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    SectionCard(Modifier.fillMaxWidth().testTag("support_card_$tag")) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                Text(
                    stringResource(R.string.support_payee_name, Donation.PAYEE_NAME),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(idLabel, style = MaterialTheme.typography.labelLarge)
                // IDs are Latin text; keep them left-to-right inside Arabic layouts so "@" stays in place.
                Text(
                    id,
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("support_id_$tag"),
                )
            }
        }
        PrimaryActionButton(
            text = buttonLabel,
            onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(plainClip(clipLabel, id)))
                    // Android 13+ shows its own "Copied" confirmation; older versions rely on this message.
                    say(copiedMessage)
                }
            },
            icon = Icons.Filled.ContentCopy,
            modifier = Modifier.testTag("support_copy_$tag"),
        )
    }
}

/** A plain-text clip, never a URI or an intent. */
private fun plainClip(label: String, text: String): ClipData = ClipData.newPlainText(label, text)
