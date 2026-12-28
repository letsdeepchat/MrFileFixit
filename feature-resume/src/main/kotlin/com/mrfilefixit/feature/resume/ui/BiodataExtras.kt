package com.mrfilefixit.feature.resume.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.domain.biodata.Biodata
import com.mrfilefixit.core.domain.biodata.BiodataExtraEdits
import com.mrfilefixit.core.domain.biodata.BiodataSection
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.resume.R
import java.util.UUID

/**
 * The user's own details in [section] ("Hobbies", "Current city", anything the form does not have), each a
 * label and a value that can be removed, then a button to add another. Empty rows are never printed.
 */
@Composable
internal fun ExtraDetailsEditor(
    biodata: Biodata,
    section: BiodataSection,
    onEdit: ((Biodata) -> Biodata) -> Unit,
) {
    val extras = biodata.extras.filter { it.section == section }
    extras.forEach { extra ->
        OutlinedCard(
            shape = RoundedCornerShape(Dimens.ButtonCorner),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(Dimens.SpaceS),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceXs),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                    OutlinedTextField(
                        value = extra.label,
                        onValueChange = { v -> onEdit { BiodataExtraEdits.update(it, extra.id, v, extra.value) } },
                        label = { Text(stringResource(R.string.biodata_extra_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = extra.value,
                        onValueChange = { v -> onEdit { BiodataExtraEdits.update(it, extra.id, extra.label, v) } },
                        label = { Text(stringResource(R.string.biodata_extra_value)) },
                        minLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = { onEdit { BiodataExtraEdits.remove(it, extra.id) } }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.biodata_extra_remove))
                }
            }
        }
    }
    if (biodata.extras.size < Biodata.MAX_EXTRAS) {
        TextButton(
            onClick = { onEdit { BiodataExtraEdits.add(it, section, UUID.randomUUID().toString()) } },
            modifier = Modifier
                .heightIn(min = Dimens.MinTouchTarget)
                .testTag("biodata_add_extra_${section.name.lowercase()}"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(stringResource(R.string.biodata_extra_add), Modifier.padding(start = Dimens.SpaceXs))
        }
    }
}

/** One-tap blessings for the top line; the text stays editable. */
@Composable
internal fun InvocationPresets(onPick: (String) -> Unit) {
    val presets = listOf(
        stringResource(R.string.biodata_invocation_ganesh),
        stringResource(R.string.biodata_invocation_om),
        stringResource(R.string.biodata_invocation_bismillah),
        stringResource(R.string.biodata_invocation_waheguru),
        stringResource(R.string.biodata_invocation_cross),
    )
    Text(
        stringResource(R.string.biodata_invocation_quick),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        presets.forEach { text ->
            AssistChip(
                onClick = { onPick(text) },
                label = { Text(text) },
                modifier = Modifier.heightIn(min = Dimens.MinTouchTarget),
            )
        }
    }
}
