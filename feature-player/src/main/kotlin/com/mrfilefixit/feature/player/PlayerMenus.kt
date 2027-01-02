package com.mrfilefixit.feature.player

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import com.mrfilefixit.core.ui.theme.Dimens
import java.util.Locale

/** Track menus; speed has its own dialog ([SpeedDialog]). */
enum class PlayerMenu { AUDIO, SUBTITLES }

/** One choice in a track or speed menu. */
private class MenuChoice(val label: String, val selected: Boolean, val onPick: () -> Unit)

@Composable
internal fun PlayerMenuDialog(
    menu: PlayerMenu,
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onLoadSubtitle: (() -> Unit)? = null,
) {
    val player = state.player
    val off = stringResource(R.string.player_subtitles_off)
    val unknown = stringResource(R.string.player_track_unknown)
    val choices: List<MenuChoice> = when (menu) {
        PlayerMenu.AUDIO -> trackChoices(state, C.TRACK_TYPE_AUDIO, unknown)
        PlayerMenu.SUBTITLES -> {
            val disabled = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
            val tracks = trackChoices(state, C.TRACK_TYPE_TEXT, unknown)
            val offChoice = MenuChoice(off, disabled || tracks.none { it.selected }) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
            if (tracks.isEmpty()) {
                emptyList()
            } else {
                listOf(offChoice) + tracks.map {
                    MenuChoice(it.label, selected = it.selected && !disabled, onPick = it.onPick)
                }
            }
        }
    }
    val title = when (menu) {
        PlayerMenu.AUDIO -> R.string.player_audio_track
        PlayerMenu.SUBTITLES -> R.string.player_subtitles
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (choices.isEmpty()) {
                    Text(
                        stringResource(
                            if (menu == PlayerMenu.SUBTITLES) {
                                R.string.player_no_subtitles
                            } else {
                                R.string.player_no_tracks
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                choices.forEach {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .selectable(selected = it.selected, role = Role.RadioButton) {
                                it.onPick()
                                onDismiss()
                            },
                    ) {
                        RadioButton(selected = it.selected, onClick = null)
                        Text(it.label, modifier = Modifier.padding(start = Dimens.SpaceS))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
        dismissButton = if (menu == PlayerMenu.SUBTITLES && onLoadSubtitle != null) {
            {
                TextButton(
                    onClick = {
                        onDismiss()
                        onLoadSubtitle()
                    },
                    modifier = Modifier.testTag("player_subtitles_load"),
                ) { Text(stringResource(R.string.player_subtitles_load)) }
            }
        } else {
            null
        },
    )
}

@OptIn(UnstableApi::class)
private fun trackChoices(state: PlayerUiState, type: Int, unknown: String): List<MenuChoice> {
    val player = state.player
    return state.groups(type).flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            val format = group.getTrackFormat(index)
            MenuChoice(describe(format, unknown, type), group.isTrackSelected(index)) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
                    .build()
            }
        }
    }
}

/** "English · 5.1 · E-AC3" for audio, "English (SRT)" for subtitles, from the track's own tags. */
@OptIn(UnstableApi::class)
private fun describe(format: Format, unknown: String, type: Int): String {
    val language = format.language?.takeUnless { it == C.LANGUAGE_UNDETERMINED }
        ?.let { Locale.forLanguageTag(it).displayLanguage.takeIf(String::isNotBlank) ?: it }
    val name = format.label ?: language ?: unknown
    val codec = format.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT)
    return if (type == C.TRACK_TYPE_AUDIO) {
        val channels = when (format.channelCount) {
            Format.NO_VALUE -> null
            1 -> "1.0"
            2 -> "2.0"
            SIX_CHANNELS -> "5.1"
            EIGHT_CHANNELS -> "7.1"
            else -> "${format.channelCount}ch"
        }
        listOfNotNull(name, channels, codec).joinToString(" · ")
    } else {
        // Media3 turns subtitles into its own cue format while reading them and keeps the original type in codecs.
        val cues = format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES
        val original = if (cues) format.codecs else format.sampleMimeType
        listOfNotNull(name, subtitleTypeName(original)?.let { "($it)" }).joinToString(" ")
    }
}

/** A short, offline explanation of why a file did not play. */
@Composable
internal fun PlayerErrorCard(error: PlaybackException, modifier: Modifier = Modifier) {
    val message = when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> R.string.player_error_codec
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> R.string.player_error_damaged
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> R.string.player_error_access
        else -> R.string.player_error_generic
    }
    Card(
        modifier = modifier.padding(Dimens.ScreenPadding),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Text(stringResource(message), modifier = Modifier.padding(Dimens.SpaceM))
    }
}

private const val SIX_CHANNELS = 6
private const val EIGHT_CHANNELS = 8
