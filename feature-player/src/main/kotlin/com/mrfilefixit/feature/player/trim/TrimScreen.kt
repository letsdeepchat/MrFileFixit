package com.mrfilefixit.feature.player.trim

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.StickyActionBar
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.player.ControlButton
import com.mrfilefixit.feature.player.MediaItems
import com.mrfilefixit.feature.player.PlayerUiState
import com.mrfilefixit.feature.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Saving {
    class Running(val progress: Float?) : Saving
    class Done(val file: Trimmed) : Saving
    data object Failed : Saving
}

/**
 * The trim editor for the song or video that is loaded: two handles on a timeline, exact times that can be nudged or
 * typed, a looping preview of the chosen part, and saving it as a new file. It uses the same player as the rest of
 * the app, paused; dragging a handle shows the picture there.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun TrimScreen(state: PlayerUiState, player: ExoPlayer, video: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = remember { player.currentMediaItem?.localConfiguration?.uri }
    var range by remember { mutableStateOf<TrimRange?>(null) }
    var looping by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<Saving?>(null) }
    var typing by remember { mutableStateOf<TrimGrip?>(null) }
    val scope = rememberCoroutineScope()
    var work by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(state.durationMs) {
        if (range == null && state.durationMs > 0) range = TrimRange(0, state.durationMs, state.durationMs)
    }
    // While trimming, the player stays on this one file.
    DisposableEffect(player) {
        player.pause()
        player.pauseAtEndOfMediaItems = true
        onDispose {
            player.isScrubbingModeEnabled = false
            player.pauseAtEndOfMediaItems = false
            // "Open" on the saved copy has already started that one: leave it playing.
            if (player.currentMediaItem?.localConfiguration?.uri == uri) player.pause()
        }
    }
    val chosen = range
    LaunchedEffect(looping, chosen) {
        if (!looping || chosen == null) return@LaunchedEffect
        if (player.currentPosition !in chosen.startMs until chosen.endMs) player.seekTo(chosen.startMs)
        player.play()
        // Asked again each time: a stop pauses the player just before this loop is cancelled.
        while (looping) {
            // Paused by reaching the end of the file, or past the chosen end: round again.
            val stopped = !player.playWhenReady
            if (player.currentPosition >= chosen.endMs || stopped) {
                player.seekTo(chosen.startMs)
                player.play()
            }
            delay(LOOP_MS)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        looping = false
        player.pause()
    }
    val close = {
        work?.cancel()
        onClose()
    }
    BackHandler(onBack = close)
    ToolScaffold(
        title = stringResource(if (video) R.string.trim_title_video else R.string.trim_title_audio),
        onBack = close,
        modifier = Modifier.testTag("trim_screen"),
        bottomBar = {
            if (chosen != null && uri != null) {
                StickyActionBar {
                    PrimaryActionButton(
                        stringResource(R.string.trim_save),
                        icon = Icons.Filled.ContentCut,
                        enabled = saving !is Saving.Running && chosen.lengthMs > 0,
                        modifier = Modifier.testTag("trim_save"),
                        onClick = {
                            looping = false
                            player.pause()
                            saving = Saving.Running(null)
                            val tracks = selection(state, video)
                            work = scope.launch {
                                val name = withContext(Dispatchers.IO) { MediaItems.displayName(context, uri) }
                                val result = TrimExporter(context.applicationContext).export(
                                    TrimJob(
                                        uri = uri,
                                        name = name.orEmpty(),
                                        range = chosen,
                                        video = tracks.video,
                                        audio = tracks.audio,
                                        audioTrack = tracks.override,
                                    ),
                                ) { saving = Saving.Running(it) }
                                saving = result?.let(Saving::Done) ?: Saving.Failed
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                if (video) {
                    ContentFrame(
                        player = player,
                        surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = MAX_PREVIEW)
                            .aspectRatio(PREVIEW_RATIO)
                            .clip(RoundedCornerShape(Dimens.CardCorner))
                            .background(Color.Black),
                    )
                }
                Text(
                    state.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chosen == null || uri == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Editor(
                        state = state,
                        range = chosen,
                        looping = looping,
                        timeline = {
                            Timeline(state, player, chosen, video) { next ->
                                looping = false
                                range = next
                            }
                        },
                        onRange = { next, show ->
                            range = next
                            if (!looping) player.seekTo(show)
                        },
                        onLoop = {
                            looping = !looping
                            if (!looping) player.pause()
                        },
                        onType = { typing = it },
                    )
                }
            }
        }
    }
    typing?.let { grip ->
        val now = chosen ?: return@let
        TimeDialog(
            title = stringResource(if (grip == TrimGrip.START) R.string.trim_start else R.string.trim_end),
            value = if (grip == TrimGrip.START) now.startMs else now.endMs,
            onDismiss = { typing = null },
        ) { ms ->
            val next = if (grip == TrimGrip.START) now.withStart(ms) else now.withEnd(ms)
            range = next
            player.seekTo(if (grip == TrimGrip.START) next.startMs else next.endMs)
            typing = null
        }
    }
    SavingDialog(
        saving = saving,
        onCancel = {
            work?.cancel()
            saving = null
        },
        onDismiss = { saving = null },
    )
}

@Composable
private fun Editor(
    state: PlayerUiState,
    range: TrimRange,
    looping: Boolean,
    timeline: @Composable () -> Unit,
    onRange: (TrimRange, Long) -> Unit,
    onLoop: () -> Unit,
    onType: (TrimGrip) -> Unit,
) {
    timeline()
    Row(Modifier.fillMaxWidth()) {
        Text(
            formatExact(state.positionMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            formatExact(range.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
    SectionCard(Modifier.fillMaxWidth()) {
        TimeRow(
            stringResource(R.string.trim_start),
            range.startMs,
            "trim_start",
            onStep = { range.withStart(range.startMs + it).let { next -> onRange(next, next.startMs) } },
            onType = { onType(TrimGrip.START) },
        )
        TimeRow(
            stringResource(R.string.trim_end),
            range.endMs,
            "trim_end",
            onStep = { range.withEnd(range.endMs + it).let { next -> onRange(next, next.endMs) } },
            onType = { onType(TrimGrip.END) },
        )
        Text(
            stringResource(R.string.trim_selected, formatExact(range.lengthMs)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("trim_length"),
        )
    }
    OutlinedButton(
        onClick = onLoop,
        modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.PrimaryButtonHeight).testTag("trim_preview"),
    ) {
        Icon(if (looping) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = null)
        Text(
            stringResource(if (looping) R.string.trim_preview_stop else R.string.trim_preview),
            modifier = Modifier.padding(start = Dimens.SpaceS),
        )
    }
    Text(
        stringResource(R.string.trim_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** "Start  01:23.456  −  +": tap the time to type it, the buttons move it by a tenth of a second. */
@Composable
private fun TimeRow(label: String, ms: Long, tag: String, onStep: (Long) -> Unit, onType: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        ControlButton(Icons.Filled.Remove, stringResource(R.string.trim_earlier), tint = tint) { onStep(-STEP_MS) }
        TextButton(onClick = onType, modifier = Modifier.testTag(tag)) { Text(formatExact(ms), maxLines = 1) }
        ControlButton(Icons.Filled.Add, stringResource(R.string.trim_later), tint = tint) { onStep(STEP_MS) }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Timeline(
    state: PlayerUiState,
    player: ExoPlayer,
    range: TrimRange,
    video: Boolean,
    onRange: (TrimRange) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val uri = remember { player.currentMediaItem?.localConfiguration?.uri }
    val bars = remember { mutableStateListOf<Float>().apply { repeat(TrimPreview.BARS) { add(0f) } } }
    val frames = remember { mutableStateListOf<ImageBitmap?>().apply { repeat(TrimPreview.FRAMES) { add(null) } } }
    LaunchedEffect(uri, range.durationMs) {
        if (uri == null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (video) {
                TrimPreview.frames(context, uri, range.durationMs, { ensureActive() }) { i, frame ->
                    frames[i] = frame.asImageBitmap()
                }
            } else {
                TrimPreview.waveform(context, uri, range.durationMs, { ensureActive() }) { i, bar -> bars[i] = bar }
            }
        }
    }
    // Time runs left to right in every language, like the seek bar of a video.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        TrimTimeline(
            range = range,
            positionMs = state.positionMs,
            bars = if (video) null else bars,
            frames = frames,
            onGrip = {
                player.pause()
                // Media3 then shows picture after picture as fast as the phone can while the finger moves.
                if (video) player.isScrubbingModeEnabled = true
            },
            onDrag = { grip, ms ->
                val next = when (grip) {
                    TrimGrip.START -> range.withStart(ms)
                    TrimGrip.END -> range.withEnd(ms)
                    TrimGrip.PLAYHEAD -> range
                }
                onRange(next)
                player.seekTo(
                    when (grip) {
                        TrimGrip.START -> next.startMs
                        TrimGrip.END -> next.endMs
                        TrimGrip.PLAYHEAD -> ms
                    },
                )
            },
            onRelease = { player.isScrubbingModeEnabled = false },
        )
    }
}

/** A dialog is its own window, so its test tags are exposed to UiAutomator here as well. */
private val tagged = Modifier.semantics { testTagsAsResourceId = true }

@Composable
private fun TimeDialog(title: String, value: Long, onDismiss: () -> Unit, onSet: (Long) -> Unit) {
    var text by remember { mutableStateOf(formatExact(value)) }
    val ms = parseExact(text)
    AlertDialog(
        modifier = tagged,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                isError = ms == null,
                singleLine = true,
                supportingText = { Text(stringResource(R.string.trim_time_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.testTag("trim_time_field"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { ms?.let(onSet) },
                enabled = ms != null,
                modifier = Modifier.testTag("trim_time_set"),
            ) { Text(stringResource(R.string.trim_set)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
    )
}

@Composable
private fun SavingDialog(saving: Saving?, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    when (saving) {
        null -> Unit
        is Saving.Running -> {
            KeepScreenOn()
            AlertDialog(
                modifier = tagged,
                // Only the button cancels, so a stray tap does not throw the work away.
                onDismissRequest = {},
                title = { Text(stringResource(R.string.trim_saving)) },
                text = {
                    val progress = saving.progress
                    if (progress == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancel, modifier = Modifier.testTag("trim_cancel")) {
                        Text(stringResource(R.string.trim_cancel))
                    }
                },
            )
        }
        is Saving.Done -> AlertDialog(
            modifier = tagged,
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.trim_saved)) },
            text = {
                Text(
                    stringResource(
                        R.string.trim_saved_to,
                        saving.file.name,
                        "${saving.file.directory}/${TrimStore.FOLDER}",
                    ),
                    modifier = Modifier.testTag("trim_saved"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismiss()
                        context.openTrimmed(saving.file)
                    },
                    modifier = Modifier.testTag("trim_open"),
                ) { Text(stringResource(R.string.trim_open)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
        )
        Saving.Failed -> AlertDialog(
            modifier = tagged,
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.trim_failed_title)) },
            text = { Text(stringResource(R.string.trim_failed)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
        )
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Plays the new file in this same player screen. */
private fun Context.openTrimmed(file: Trimmed) {
    val play = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, file.mime)
        .setPackage(packageName)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(play)
    } catch (_: ActivityNotFoundException) {
        // Cannot happen with the app's own player; the file is saved either way.
    }
}

private class Selection(val video: Format?, val audio: Format?, val override: TrackSelectionOverride?)

/** The picture and sound that are playing now. */
@OptIn(UnstableApi::class)
private fun selection(state: PlayerUiState, video: Boolean): Selection {
    val groups = state.tracks.groups
    val picture = groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        ?: groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
    val sound = groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
    val index = sound?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected) } ?: 0
    return Selection(
        video = picture?.takeIf { video }?.getTrackFormat(0),
        audio = sound?.getTrackFormat(index),
        override = sound?.let { TrackSelectionOverride(it.mediaTrackGroup, index) },
    )
}

private val MAX_PREVIEW = 260.dp
private const val PREVIEW_RATIO = 16f / 9f
private const val LOOP_MS = 30L
private const val STEP_MS = 100L
