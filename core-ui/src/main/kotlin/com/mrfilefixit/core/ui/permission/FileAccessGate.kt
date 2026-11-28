package com.mrfilefixit.core.ui.permission

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mrfilefixit.core.ui.R
import com.mrfilefixit.core.ui.theme.Dimens

/**
 * Whether the user has allowed the app to open the photos and files they pick, and how to record that they did.
 * The app provides it from its settings; screens on their own (previews, tests) count as allowed.
 */
@Immutable
data class FileAccessConsent(val allowed: Boolean, val onAllow: () -> Unit) {
    companion object {
        val Allowed = FileAccessConsent(allowed = true, onAllow = {})
    }
}

val LocalFileAccessConsent = staticCompositionLocalOf { FileAccessConsent.Allowed }

/**
 * Wraps [open], which launches a photo or file picker, so that until the user allows file access the app first asks
 * with its own prompt. That prompt says what the app reads and that nothing leaves the phone.
 *
 * No Android permission is requested: the system Photo Picker and file picker hand over only the items the user taps,
 * which is why Android shows no dialog of its own. This prompt is the app asking before it uses them. "Not now" leaves
 * the picker closed; the prompt shows again on the next try. Settings can turn the consent off again.
 */
@Composable
fun rememberFileAccessGate(open: () -> Unit): () -> Unit {
    val consent by rememberUpdatedState(LocalFileAccessConsent.current)
    val proceed by rememberUpdatedState(open)
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) {
        FileAccessDialog(
            onAllow = {
                asking = false
                consent.onAllow()
                proceed()
            },
            onDismiss = { asking = false },
        )
    }
    return { if (consent.allowed) proceed() else asking = true }
}

@Composable
private fun FileAccessDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
        title = { Text(stringResource(R.string.file_access_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                Text(stringResource(R.string.file_access_body))
                Text(
                    stringResource(R.string.file_access_privacy),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onAllow, modifier = Modifier.testTag("file_access_allow")) {
                Text(stringResource(R.string.file_access_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("file_access_not_now")) {
                Text(stringResource(R.string.file_access_not_now))
            }
        },
        modifier = Modifier.testTag("file_access_dialog"),
    )
}
