package com.mrfilefixit.feature.image.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.mrfilefixit.core.domain.image.BatchOutcome
import com.mrfilefixit.core.domain.image.MetadataGroup
import com.mrfilefixit.core.domain.image.MetadataSummary
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.SwitchRow
import com.mrfilefixit.core.ui.permission.rememberPhotoAccess
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.image.R

/**
 * "Remove metadata": what the first photo carries, and one switch per kind of detail so the user picks what
 * goes. Everything is switched on to start with; thumbnails and vendor data always go.
 */
@Composable
internal fun MetadataOptionsCard(state: ImageToolUiState, actions: ImageToolActions, modifier: Modifier = Modifier) {
    val summary = state.firstInfo?.metadata ?: MetadataSummary.NONE
    val remove = state.options.removeMetadata
    SectionCard(modifier) {
        SectionHeader(stringResource(R.string.image_strip_choose))
        MetadataGroup.entries.forEach { group ->
            SwitchRow(
                label = stringResource(groupLabel(group)),
                supporting = foundText(group, summary),
                checked = group in remove,
                onChecked = { on ->
                    actions.onOptions { o ->
                        o.copy(removeMetadata = if (on) o.removeMetadata + group else o.removeMetadata - group)
                    }
                },
                modifier = Modifier.testTag("strip_${group.name.lowercase()}"),
            )
        }
        val colors = MaterialTheme.colorScheme
        Text(
            stringResource(if (remove.isEmpty()) R.string.image_strip_pick_one else R.string.image_strip_note),
            style = MaterialTheme.typography.bodySmall,
            color = if (remove.isEmpty()) colors.error else colors.onSurfaceVariant,
        )
        val first = state.files.firstOrNull()
        if (first != null && !summary.hasLocation && isPhotoPickerUri(first.uri)) {
            PickerLocationNote(onPickFiles = actions.onPick)
        }
        PrintedTextNote()
    }
}

/**
 * After "Remove metadata": what reading the new files back found. Every number here comes from a fresh read of
 * the written files' own bytes and tags ([MetadataCheck.after]), never from the photo that was picked, so the
 * screen cannot show details that are no longer in the file. A file that still had removed details never gets
 * here: it fails with its own error instead.
 */
@Composable
internal fun MetadataVerifiedCard(outcome: BatchOutcome, modifier: Modifier = Modifier) {
    val checks = outcome.images.mapNotNull { it.metadataCheck }
    val first = checks.firstOrNull() ?: return
    val removed = first.removed
    SectionCard(modifier.testTag("strip_verified")) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.image_strip_verified_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
        }
        val result = if (removed == MetadataGroup.ALL) {
            R.string.image_strip_verified_clean
        } else {
            R.string.image_strip_verified_partial
        }
        Text(
            stringResource(result),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("strip_verified_result"),
        )
        val before = checks.sumOf { it.before?.detailCount ?: 0 }
        val after = checks.sumOf { it.after.detailCount }
        Text(
            stringResource(R.string.image_strip_verified_counts, before, after),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("strip_verified_counts"),
        )
        val kept = MetadataGroup.entries.filterNot { it in removed }
        if (kept.isNotEmpty()) {
            val names = kept.map { stringResource(groupLabel(it)) }.joinToString(", ")
            Text(stringResource(R.string.image_strip_verified_kept, names), style = MaterialTheme.typography.bodySmall)
        }
        Text(
            stringResource(R.string.image_strip_gallery_date),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrintedTextNote()
    }
}

/** A camera watermark ("name | city | date" printed on the picture) is pixels, which no metadata removal touches. */
@Composable
private fun PrintedTextNote() {
    Text(
        stringResource(R.string.image_strip_printed_text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("strip_printed_text"),
    )
}

/**
 * Android's photo picker removes GPS location from every photo before an app receives it, so "Not in this photo"
 * for location may only mean the picker hid it. Picking through Files (Downloads, DCIM via "Phone storage") gives
 * the file exactly as stored, so its location can be found and removed.
 */
@Composable
private fun PickerLocationNote(onPickFiles: (List<String>) -> Unit) {
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onPickFiles(uris.map { it.toString() })
    }
    val pickFiles = rememberPhotoAccess { files.launch(arrayOf("image/*")) }
    Text(
        stringResource(R.string.image_strip_picker_location),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("strip_picker_note"),
    )
    OutlinedButton(
        onClick = pickFiles,
        modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("strip_pick_files"),
    ) { Text(stringResource(R.string.image_strip_pick_files)) }
}

/** URIs handed out by the system photo picker (Android 13+ and the Play services back-port). */
internal fun isPhotoPickerUri(uri: String): Boolean {
    val authority = uri.substringAfter("://", "").substringBefore('/')
    val path = uri.substringAfter("://", "").substringAfter('/', "")
    return "photopicker" in authority || (authority == "media" && path.startsWith("picker"))
}

private fun groupLabel(group: MetadataGroup): Int = when (group) {
    MetadataGroup.LOCATION -> R.string.image_strip_location
    MetadataGroup.DEVICE -> R.string.image_strip_device
    MetadataGroup.DATE_TIME -> R.string.image_strip_date
    MetadataGroup.OTHER -> R.string.image_strip_other
}

/** What the first photo has in this group ("Found: samsung SM-S918B"), or that it has none. */
@Composable
private fun foundText(group: MetadataGroup, summary: MetadataSummary): String = when (group) {
    MetadataGroup.LOCATION ->
        if (summary.hasLocation) stringResource(R.string.image_strip_found_location) else none()
    MetadataGroup.DEVICE -> summary.device?.let { stringResource(R.string.image_strip_found, it) } ?: none()
    MetadataGroup.DATE_TIME -> summary.takenAt?.let { stringResource(R.string.image_strip_found, it) } ?: none()
    MetadataGroup.OTHER -> if (summary.hasOther) stringResource(R.string.image_strip_found_other) else none()
}

@Composable
private fun none(): String = stringResource(R.string.image_strip_not_found)
