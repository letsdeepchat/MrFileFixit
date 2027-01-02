package com.mrfilefixit.feature.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import com.mrfilefixit.core.ui.components.BrandChip
import com.mrfilefixit.core.ui.theme.Dimens
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Speed: a slider from [min] to [max] in 0.05x steps with quick choices under it. Applied through [PlayerHolder] so
 * the speed stays after seeks, new songs and track changes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpeedDialog(holder: PlayerHolder, state: PlayerUiState, video: Boolean, onDismiss: () -> Unit) {
    val min = if (video) MIN_SPEED else MIN_AUDIO_SPEED
    val max = if (video) MAX_SPEED else MAX_AUDIO_SPEED
    val quick = if (video) VIDEO_SPEEDS else AUDIO_SPEEDS
    var value by remember { mutableFloatStateOf(state.speed.coerceIn(min, max)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_speed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                Text(
                    formatSpeed(value),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Slider(
                    value = value,
                    onValueChange = { value = clampSpeed(it) },
                    onValueChangeFinished = { holder.setSpeed(value) },
                    valueRange = min..max,
                    modifier = Modifier.testTag("player_speed_slider"),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatSpeed(min), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Text(formatSpeed(max), style = MaterialTheme.typography.labelSmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                    quick.forEach { speed ->
                        BrandChip(
                            selected = value == speed,
                            onClick = {
                                value = speed
                                holder.setSpeed(speed)
                            },
                            label = { Text(formatSpeed(speed)) },
                            modifier = Modifier.testTag("speed_${formatSpeed(speed)}"),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
        dismissButton = {
            TextButton(onClick = {
                value = 1f
                holder.setSpeed(1f)
            }) { Text(stringResource(R.string.player_reset)) }
        },
    )
}

/** Equalizer with presets, one slider per band, bass boost and virtualizer; explains when the phone has none. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EqualizerDialog(effects: AudioEffects, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.GraphicEq, contentDescription = null) },
        title = { Text(stringResource(R.string.player_equalizer)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).testTag("player_equalizer"),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            ) {
                if (!effects.available) {
                    Text(stringResource(R.string.player_equalizer_missing), style = MaterialTheme.typography.bodyMedium)
                    return@Column
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Dimens.MinTouchTarget)
                        .selectable(effects.enabled, role = Role.Switch) { effects.turnOn(!effects.enabled) },
                ) {
                    Text(stringResource(R.string.player_equalizer_on), modifier = Modifier.weight(1f))
                    Switch(checked = effects.enabled, onCheckedChange = null)
                }
                if (effects.presets.isNotEmpty()) {
                    Text(stringResource(R.string.player_equalizer_presets), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                        effects.presets.forEachIndexed { index, name ->
                            BrandChip(
                                selected = effects.preset == index,
                                onClick = { effects.usePreset(index) },
                                label = { Text(name) },
                            )
                        }
                    }
                }
                HorizontalDivider()
                val (low, high) = effects.levelRange
                effects.bands.forEach { band ->
                    LabeledSlider(
                        label = formatHz(band.centerHz),
                        valueText = "${band.level / MILLIBELS_PER_DB} dB",
                        value = band.level.toFloat(),
                        range = low.toFloat()..high.toFloat(),
                    ) { effects.setBandLevel(band.index, it.roundToInt().toShort()) }
                }
                if (effects.hasBassBoost) {
                    LabeledSlider(
                        label = stringResource(R.string.player_bass_boost),
                        valueText = "${effects.bassStrength * PERCENT / AudioEffects.MAX_STRENGTH}%",
                        value = effects.bassStrength.toFloat(),
                        range = 0f..AudioEffects.MAX_STRENGTH.toFloat(),
                    ) { effects.setBass(it.roundToInt()) }
                }
                if (effects.hasVirtualizer) {
                    LabeledSlider(
                        label = stringResource(R.string.player_virtualizer),
                        valueText = "${effects.virtualizerStrength * PERCENT / AudioEffects.MAX_STRENGTH}%",
                        value = effects.virtualizerStrength.toFloat(),
                        range = 0f..AudioEffects.MAX_STRENGTH.toFloat(),
                    ) { effects.setVirtualizer(it.roundToInt()) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
        dismissButton = if (effects.available) {
            { TextButton(onClick = effects::reset) { Text(stringResource(R.string.player_reset)) } }
        } else {
            null
        },
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
    }
}

private fun formatHz(hz: Int): String = if (hz >= HZ_PER_KHZ) {
    val khz = String.format(Locale.ROOT, "%.1f", hz / HZ_PER_KHZ.toFloat()).removeSuffix(".0")
    "$khz kHz"
} else {
    "$hz Hz"
}

/** Sleep timer: 15, 30, 45, 60 minutes, end of the current item, or a custom number of minutes. */
@Composable
internal fun SleepTimerDialog(timer: SleepTimer, onDismiss: () -> Unit) {
    val state by timer.state.collectAsState()
    var custom by rememberSaveable { mutableStateOf("") }
    val remaining by produceState(0L, state) {
        val at = state as? SleepState.At ?: return@produceState
        while (true) {
            value = (at.endsAtElapsed - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
            delay(TICK_MS)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_sleep_timer)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("player_sleep")) {
                when (state) {
                    is SleepState.At -> Text(
                        stringResource(R.string.player_sleep_remaining, formatTime(remaining)),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SleepState.EndOfTrack -> Text(
                        stringResource(R.string.player_sleep_end_set),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SleepState.Off -> Unit
                }
                Choice(stringResource(R.string.player_sleep_off), state == SleepState.Off) {
                    timer.cancel()
                    onDismiss()
                }
                SleepTimer.PRESETS.forEach { minutes ->
                    val label = pluralStringResource(R.plurals.player_sleep_minutes, minutes, minutes)
                    Choice(label, selected = (state as? SleepState.At)?.minutes == minutes) {
                        timer.start(minutes)
                        onDismiss()
                    }
                }
                Choice(stringResource(R.string.player_sleep_end), state == SleepState.EndOfTrack) {
                    timer.endOfTrack()
                    onDismiss()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { text -> custom = text.filter(Char::isDigit).take(CUSTOM_DIGITS) },
                        label = { Text(stringResource(R.string.player_sleep_custom)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            custom.toIntOrNull()?.takeIf { it in 1..SleepTimer.MAX_CUSTOM_MINUTES }?.let {
                                timer.start(it)
                                onDismiss()
                            }
                        },
                        enabled = custom.toIntOrNull() in 1..SleepTimer.MAX_CUSTOM_MINUTES,
                    ) { Text(stringResource(R.string.player_sleep_start)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onPick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onPick),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = Dimens.SpaceS))
    }
}

/** The queue: every item with the current one marked; a tap plays it. */
@Composable
internal fun QueueDialog(state: PlayerUiState, onDismiss: () -> Unit) {
    val player = state.player
    val items = remember(state.tracks, state.metadata) {
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
    }
    val unknown = stringResource(R.string.player_unknown_title)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_queue, items.size)) },
        text = {
            LazyColumn(Modifier.testTag("player_queue")) {
                itemsIndexed(items) { index, item ->
                    val current = index == player.currentMediaItemIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .clickable {
                                player.seekTo(index, 0)
                                player.play()
                                onDismiss()
                            },
                    ) {
                        if (current) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.player_now_playing),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(24.dp),
                            )
                        }
                        Text(
                            item.mediaMetadata.title?.toString() ?: unknown,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(start = Dimens.SpaceS),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
    )
}

/** File and stream details: name, size, location, container, codecs, bitrate, sample rate, channels, resolution. */
@OptIn(UnstableApi::class)
@Composable
internal fun MediaInfoDialog(state: PlayerUiState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uri = state.player.currentMediaItem?.localConfiguration?.uri
    val file by produceState<FileFacts?>(null, uri) {
        value = uri?.let { withContext(Dispatchers.IO) { context.facts(it) } }
    }
    val audio = state.selectedFormat(C.TRACK_TYPE_AUDIO)
    val video = state.selectedFormat(C.TRACK_TYPE_VIDEO)
    val rows = buildList {
        file?.name?.let { add(R.string.player_info_name to it) }
        file?.size?.let { add(R.string.player_info_size to Formatter.formatFileSize(context, it)) }
        uri?.let { add(R.string.player_info_path to (file?.path ?: it.toString())) }
        add(R.string.player_info_duration to formatTime(state.durationMs))
        (video?.containerMimeType ?: audio?.containerMimeType)?.let { add(R.string.player_info_format to it.short()) }
        video?.let { v ->
            v.sampleMimeType?.let { add(R.string.player_info_video_codec to it.short()) }
            if (v.width > 0) add(R.string.player_info_resolution to "${v.width} × ${v.height}")
            if (v.frameRate > 0) {
                add(R.string.player_info_frame_rate to String.format(Locale.ROOT, "%.2f fps", v.frameRate))
            }
        }
        audio?.let { a ->
            a.sampleMimeType?.let { add(R.string.player_info_audio_codec to it.short()) }
            val bitrate = a.bitrate.takeIf { it > 0 } ?: a.averageBitrate.takeIf { it > 0 }
            bitrate?.let { add(R.string.player_info_bitrate to "${it / BITS_PER_KBIT} kbps") }
            if (a.sampleRate > 0) add(R.string.player_info_sample_rate to "${a.sampleRate} Hz")
            if (a.channelCount > 0) add(R.string.player_info_channels to a.channelCount.toString())
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_media_info)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("player_media_info")) {
                rows.forEach { (label, value) ->
                    Column(Modifier.padding(vertical = Dimens.SpaceXs)) {
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
    )
}

private class FileFacts(val name: String?, val size: Long?, val path: String?)

private fun Context.facts(uri: Uri): FileFacts = when (uri.scheme) {
    "file" -> uri.path?.let { java.io.File(it) }.let { FileFacts(it?.name, it?.length(), it?.path) }
    else -> runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { c ->
                if (!c.moveToFirst()) return@use null
                FileFacts(c.getString(0), if (c.isNull(1)) null else c.getLong(1), null)
            }
    }.getOrNull() ?: FileFacts(uri.lastPathSegment, null, null)
}

private fun String.short(): String = substringAfter('/').uppercase(Locale.ROOT)

/** The format of the playing track of [type], if one is selected. */
@OptIn(UnstableApi::class)
internal fun PlayerUiState.selectedFormat(type: Int): Format? = tracks.groups
    .firstOrNull { it.type == type && it.isSelected }
    ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }

private const val MILLIBELS_PER_DB = 100
private const val PERCENT = 100
private const val HZ_PER_KHZ = 1000
private const val BITS_PER_KBIT = 1000
private const val TICK_MS = 1_000L
private const val CUSTOM_DIGITS = 3
