package com.mrfilefixit.app.rating

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mrfilefixit.app.R
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.MffTheme

/** Invites everyone to rate, without asking first whether they like the app and without offering anything for it. */
@Composable
internal fun RatingDialog(onRate: () -> Unit, onNotNow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.rate_title)) },
        text = { Text(stringResource(R.string.rate_body)) },
        confirmButton = {
            TextButton(onClick = onRate, modifier = Modifier.testTag("rating_open")) {
                Text(stringResource(R.string.rate_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onNotNow, modifier = Modifier.testTag("rating_not_now")) {
                Text(stringResource(R.string.rate_not_now))
            }
        },
        modifier = Modifier.testTag("rating_dialog"),
    )
}

@AllPreviews
@Composable
private fun RatingDialogPreview() {
    MffTheme(dynamicColor = false) { RatingDialog(onRate = {}, onNotNow = {}) }
}
