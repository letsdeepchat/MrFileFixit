package com.mrfilefixit.app.navigation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.mrfilefixit.app.R
import com.mrfilefixit.core.ui.preview.AllPreviews
import com.mrfilefixit.core.ui.theme.MffTheme

/** Asked when Back is pressed on the home screen, so the app is not closed by accident. */
@Composable
internal fun ExitDialog(onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.exit_title)) },
        text = { Text(stringResource(R.string.exit_body)) },
        confirmButton = {
            TextButton(onClick = onExit, modifier = Modifier.testTag("exit_yes")) {
                Text(stringResource(R.string.exit_yes))
            }
        },
        dismissButton = {
            TextButton(onClick = onStay, modifier = Modifier.testTag("exit_no")) {
                Text(stringResource(R.string.exit_no))
            }
        },
        // A dialog is its own window, so the tags are exposed to UiAutomator here as well.
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .testTag("exit_dialog"),
    )
}

@AllPreviews
@Composable
private fun ExitDialogPreview() {
    MffTheme(dynamicColor = false) { ExitDialog(onExit = {}, onStay = {}) }
}
