package com.mrfilefixit.feature.player

import android.content.Context
import android.media.AudioManager
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import com.mrfilefixit.core.ui.theme.Dimens
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Screen orientation choice on the player. */
enum class OrientationMode { AUTO, LANDSCAPE, PORTRAIT }

/** How the video fills the screen: Fit, Stretch, Crop, or 100% (the video's own pixel size, centred). */
enum class AspectMode(val scale: ContentScale) {
    FIT(ContentScale.Fit),
    FILL(ContentScale.FillBounds),
    CROP(ContentScale.Crop),
    ORIGINAL(ContentScale.None),
}

/** What the video screen needs from its activity: window brightness, orientation, files and capture live there. */
class VideoHost(
    val holder: PlayerHolder,
    val onBack: () -> Unit,
    val orientation: OrientationMode,
    val onOrientation: (OrientationMode) -> Unit,
    /** Current window brightness 0..1, or null when it follows the system. */
    val brightness: () -> Float,
    val onBrightness: (Float) -> Unit,
    /** Saves the current frame to Pictures and reports the result. */
    val onScreenshot: () -> Unit,
    /** Keeps the sound going without the picture (background audio with notification controls). */
    val onPlayAsAudio: () -> Unit,
    /** Opens the file picker for an .srt, .vtt, .ass or .ssa file. */
    val onLoadSubtitle: () -> Unit,
    /** Opens the trim editor on this video. */
    val onTrim: () -> Unit,
)

/**
 * The video player. Gestures: double-tap the left or right third to go back or forward 10 s; drag sideways anywhere
 * to scrub with a time preview; drag up and down on the right half for volume and on the left half for brightness.
 * Top: speed (0.25x to 4x), audio track, subtitles (embedded or from a file), equalizer and the ⋮ menu (media info,
 * sleep timer, A-B repeat, subtitle size, decoder). Bottom: seek bar, lock, rotation, Fit / Stretch / Crop / 100%,
 * screenshot, play as audio and HW / SW decoder. The lock ignores every touch except its own button.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(state: PlayerUiState, host: VideoHost) {
    val player = state.player
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var aspect by rememberSaveable { mutableStateOf(AspectMode.FIT) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    var dialog by remember { mutableStateOf<VideoDialog?>(null) }
    var subtitleScale by rememberSaveable { mutableFloatStateOf(1f) }
    var loopA by rememberSaveable { mutableStateOf<Long?>(null) }
    var loopB by rememberSaveable { mutableStateOf<Long?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val cannotSeek = stringResource(R.string.player_cannot_seek)
    val seek: (Long) -> Unit = { delta ->
        if (!player.seekBy(delta)) Toast.makeText(context, cannotSeek, Toast.LENGTH_SHORT).show()
    }
    // A-B repeat: back to A whenever playback passes B.
    LaunchedEffect(loopA, loopB, state.isPlaying) {
        val a = loopA ?: return@LaunchedEffect
        val b = loopB ?: return@LaunchedEffect
        while (state.isPlaying) {
            if (player.currentPosition >= b) player.seekTo(a)
            delay(LOOP_POLL_MS)
        }
    }
    // Controls hide 3 s after the last touch while playing.
    LaunchedEffect(controlsVisible, state.isPlaying, interaction, menu, dialog) {
        if (controlsVisible && state.isPlaying && menu == null && dialog == null) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(hud) {
        if (hud != null) {
            delay(HUD_TIMEOUT_MS)
            hud = null
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("video_player")) {
        ContentFrame(
            player = player,
            modifier = Modifier.fillMaxSize(),
            surfaceType = SURFACE_TYPE_SURFACE_VIEW,
            contentScale = aspect.scale,
        )
        Subtitles(player, subtitleScale, raised = controlsVisible && !locked)
        if (!locked) {
            GestureLayer(
                state = state,
                host = host,
                seek = seek,
                onTap = {
                    controlsVisible = !controlsVisible
                    interaction++
                },
                onHud = { hud = it },
            )
        } else {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { controlsVisible = !controlsVisible } })
        }
        if (state.isBuffering) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        hud?.let { HudBadge(it, Modifier.align(Alignment.Center)) }
        AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (locked) {
                    ControlButton(
                        Icons.Filled.Lock,
                        stringResource(R.string.player_unlock),
                        Modifier.align(Alignment.CenterStart).testTag("player_unlock"),
                    ) { locked = false }
                } else {
                    val aspectLabels = AspectMode.entries.associateWith { stringResource(it.label) }
                    TopBar(
                        state = state,
                        host = host,
                        loop = loopA to loopB,
                        onMenu = { menu = it },
                        onDialog = { dialog = it },
                        onLoop = { a, b ->
                            loopA = a
                            loopB = b
                        },
                        onTouch = { interaction++ },
                    )
                    CenterControls(
                        host.holder::togglePlay,
                        state,
                        seek,
                        Modifier.align(Alignment.Center),
                    ) { interaction++ }
                    BottomBar(
                        state = state,
                        host = host,
                        aspect = aspect,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        onAspect = {
                            aspect = it
                            hud = Hud(Icons.Filled.AspectRatio, aspectLabels.getValue(it))
                        },
                        onLock = {
                            locked = true
                            interaction++
                        },
                        onTouch = { interaction++ },
                    )
                }
            }
        }
        state.error?.let { PlayerErrorCard(it, Modifier.align(Alignment.Center)) }
    }
    menu?.let { shown ->
        PlayerMenuDialog(shown, state, onDismiss = { menu = null }, onLoadSubtitle = host.onLoadSubtitle)
    }
    val close = { dialog = null }
    when (dialog) {
        VideoDialog.SPEED -> SpeedDialog(host.holder, state, video = true, onDismiss = close)
        VideoDialog.EQUALIZER -> EqualizerDialog(host.holder.effects, onDismiss = close)
        VideoDialog.SLEEP -> SleepTimerDialog(host.holder.sleepTimer, onDismiss = close)
        VideoDialog.INFO -> MediaInfoDialog(state, onDismiss = close)
        VideoDialog.SUBTITLE_SIZE -> SubtitleSizeDialog(
            subtitleScale,
            onPick = { subtitleScale = it },
            onDismiss = close,
        )
        null -> Unit
    }
}

/** Dialogs opened from the video controls. */
internal enum class VideoDialog { SPEED, EQUALIZER, SLEEP, INFO, SUBTITLE_SIZE }

/** On-screen readout for a gesture. */
private data class Hud(val icon: ImageVector, val text: String)

@Composable
private fun GestureLayer(
    state: PlayerUiState,
    host: VideoHost,
    seek: (Long) -> Unit,
    onTap: () -> Unit,
    onHud: (Hud) -> Unit,
) {
    val player = state.player
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var scrubStart by remember { mutableLongStateOf(0L) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var verticalTotal by remember { mutableFloatStateOf(0f) }
    var verticalStart by remember { mutableFloatStateOf(0f) }
    var rightSide by remember { mutableStateOf(false) }
    val back10 = stringResource(R.string.player_back_10)
    val forward10 = stringResource(R.string.player_forward_10)
    Box(
        Modifier
            .fillMaxSize()
            .testTag("player_gestures")
            .pointerInput(player) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { offset ->
                        val third = size.width / THIRDS
                        when {
                            offset.x < third -> {
                                seek(-PlayerHolder.SEEK_MS)
                                onHud(Hud(Icons.Filled.Replay10, back10))
                            }
                            offset.x > size.width - third -> {
                                seek(PlayerHolder.SEEK_MS)
                                onHud(Hud(Icons.Filled.Forward10, forward10))
                            }
                            else -> host.holder.togglePlay()
                        }
                    },
                )
            }
            .pointerInput(player) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        scrubStart = player.currentPosition
                        scrubFraction = 0f
                    },
                    onDragEnd = {
                        if (player.isCurrentMediaItemSeekable) {
                            player.seekTo(scrubTarget(scrubStart, scrubFraction, state.durationMs))
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        scrubFraction += amount / size.width
                        val target = scrubTarget(scrubStart, scrubFraction, state.durationMs)
                        val delta = (target - scrubStart) / MS_PER_SECOND
                        val sign = if (delta >= 0) "+" else "-"
                        onHud(Hud(Icons.Filled.Forward10, "${formatTime(target)}  [$sign${kotlin.math.abs(delta)}s]"))
                    },
                )
            }
            .pointerInput(player) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        rightSide = offset.x > size.width / 2f
                        verticalTotal = 0f
                        verticalStart = if (rightSide) {
                            audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
                        } else {
                            host.brightness()
                        }
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        // Dragging up by the full height goes from 0 to 100%.
                        verticalTotal -= amount / size.height
                        val level = (verticalStart + verticalTotal).coerceIn(0f, 1f)
                        val percent = (level * PERCENT).roundToInt()
                        if (rightSide) {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * maxVolume).roundToInt(), 0)
                            onHud(Hud(Icons.AutoMirrored.Filled.VolumeUp, "$percent%"))
                        } else {
                            host.onBrightness(level.coerceAtLeast(MIN_BRIGHTNESS))
                            onHud(Hud(Icons.Filled.BrightnessMedium, "$percent%"))
                        }
                    },
                )
            },
    )
}

@Composable
private fun HudBadge(hud: Hud, modifier: Modifier) {
    Row(
        modifier
            .background(Color.Black.copy(alpha = SCRIM), RoundedCornerShape(Dimens.ButtonCorner))
            .padding(horizontal = Dimens.SpaceM, vertical = Dimens.SpaceS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
    ) {
        Icon(hud.icon, contentDescription = null, tint = Color.White)
        Text(hud.text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TopBar(
    state: PlayerUiState,
    host: VideoHost,
    loop: Pair<Long?, Long?>,
    onMenu: (PlayerMenu) -> Unit,
    onDialog: (VideoDialog) -> Unit,
    onLoop: (Long?, Long?) -> Unit,
    onTouch: () -> Unit,
) {
    var overflow by remember { mutableStateOf(false) }
    val speedLabel = stringResource(R.string.player_speed_value, formatSpeed(state.speed))
    Row(
        Modifier.fillMaxWidth().background(Color.Black.copy(alpha = SCRIM)).padding(Dimens.SpaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.player_back)) { host.onBack() }
        Text(
            state.title.orEmpty(),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        // The "1x" speed button, MX Player style.
        TextButton(
            onClick = {
                onTouch()
                onDialog(VideoDialog.SPEED)
            },
            modifier = Modifier
                .heightIn(min = Dimens.MinTouchTarget)
                .semantics { contentDescription = speedLabel }
                .testTag("player_speed"),
        ) {
            Text(formatSpeed(state.speed), color = Color.White, fontWeight = FontWeight.Bold)
        }
        if (state.groups(C.TRACK_TYPE_AUDIO).size > 1) {
            ControlButton(Icons.Filled.Audiotrack, stringResource(R.string.player_audio_track)) {
                onTouch()
                onMenu(PlayerMenu.AUDIO)
            }
        }
        ControlButton(
            Icons.Filled.Subtitles,
            stringResource(R.string.player_subtitles),
            Modifier.testTag("player_subtitles"),
        ) {
            onTouch()
            onMenu(PlayerMenu.SUBTITLES)
        }
        ControlButton(
            Icons.Filled.GraphicEq,
            stringResource(R.string.player_equalizer),
            Modifier.testTag("player_eq_button"),
        ) {
            onTouch()
            onDialog(VideoDialog.EQUALIZER)
        }
        Box {
            ControlButton(
                Icons.Filled.MoreVert,
                stringResource(R.string.player_more),
                Modifier.testTag("player_overflow"),
            ) {
                onTouch()
                overflow = true
            }
            OverflowMenu(
                expanded = overflow,
                state = state,
                host = host,
                loop = loop,
                onDialog = onDialog,
                onLoop = onLoop,
                onDismiss = { overflow = false },
            )
        }
    }
}

/** The ⋮ menu: everything that is used less often, so the screen stays clear. */
@Composable
private fun OverflowMenu(
    expanded: Boolean,
    state: PlayerUiState,
    host: VideoHost,
    loop: Pair<Long?, Long?>,
    onDialog: (VideoDialog) -> Unit,
    onLoop: (Long?, Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val (a, b) = loop
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, modifier = Modifier.testTag("player_menu")) {
        MenuRow(Icons.Filled.Info, stringResource(R.string.player_media_info)) {
            onDismiss()
            onDialog(VideoDialog.INFO)
        }
        MenuRow(Icons.Filled.ContentCut, stringResource(R.string.player_trim), Modifier.testTag("player_trim")) {
            onDismiss()
            host.onTrim()
        }
        MenuRow(Icons.Filled.Bedtime, stringResource(R.string.player_sleep_timer)) {
            onDismiss()
            onDialog(VideoDialog.SLEEP)
        }
        val loopLabel = when {
            a == null -> stringResource(R.string.player_loop_set_a)
            b == null -> stringResource(R.string.player_loop_set_b, formatTime(a))
            else -> stringResource(R.string.player_loop_clear, formatTime(a), formatTime(b))
        }
        MenuRow(Icons.Filled.Repeat, loopLabel, Modifier.testTag("player_loop")) {
            val position = state.player.currentPosition
            when {
                a == null -> onLoop(position, null)
                b == null -> if (position > a) onLoop(a, position) else onLoop(position, null)
                else -> onLoop(null, null)
            }
            onDismiss()
        }
        MenuRow(Icons.Filled.Subtitles, stringResource(R.string.player_subtitles_load)) {
            onDismiss()
            host.onLoadSubtitle()
        }
        MenuRow(Icons.Filled.FormatSize, stringResource(R.string.player_subtitles_size)) {
            onDismiss()
            onDialog(VideoDialog.SUBTITLE_SIZE)
        }
        val software = host.holder.decoderMode == DecoderMode.SOFTWARE
        MenuRow(
            Icons.Filled.Memory,
            stringResource(if (software) R.string.player_decoder_use_hw else R.string.player_decoder_use_sw),
        ) {
            onDismiss()
            host.holder.chooseDecoders(if (software) DecoderMode.HARDWARE else DecoderMode.SOFTWARE)
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
    )
}

@Composable
private fun CenterControls(
    onPlayPause: () -> Unit,
    state: PlayerUiState,
    seek: (Long) -> Unit,
    modifier: Modifier,
    onTouch: () -> Unit,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceXl)) {
        ControlButton(
            Icons.Filled.Replay10,
            stringResource(R.string.player_back_10),
            Modifier.testTag("player_back_10"),
            big = true,
        ) {
            onTouch()
            seek(-PlayerHolder.SEEK_MS)
        }
        ControlButton(
            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
            Modifier.testTag("player_play_pause"),
            big = true,
        ) {
            onTouch()
            onPlayPause()
        }
        ControlButton(
            Icons.Filled.Forward10,
            stringResource(R.string.player_forward_10),
            Modifier.testTag("player_forward_10"),
            big = true,
        ) {
            onTouch()
            seek(PlayerHolder.SEEK_MS)
        }
    }
}

@Composable
private fun BottomBar(
    state: PlayerUiState,
    host: VideoHost,
    aspect: AspectMode,
    modifier: Modifier,
    onAspect: (AspectMode) -> Unit,
    onLock: () -> Unit,
    onTouch: () -> Unit,
) {
    Column(modifier.fillMaxWidth().background(Color.Black.copy(alpha = SCRIM)).padding(horizontal = Dimens.SpaceS)) {
        SeekBar(state, onTouch, light = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${formatTime(state.positionMs)} / ${formatTime(state.durationMs)}",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ControlButton(
                    Icons.Filled.LockOpen,
                    stringResource(R.string.player_lock),
                    Modifier.testTag("player_lock"),
                ) { onLock() }
                ControlButton(
                    Icons.Filled.ScreenRotation,
                    stringResource(host.orientation.label),
                    Modifier.testTag("player_rotate"),
                ) {
                    onTouch()
                    host.onOrientation(
                        OrientationMode.entries[(host.orientation.ordinal + 1) % OrientationMode.entries.size],
                    )
                }
                ControlButton(
                    Icons.Filled.AspectRatio,
                    stringResource(aspect.label),
                    Modifier.testTag("player_aspect"),
                ) {
                    onTouch()
                    onAspect(AspectMode.entries[(aspect.ordinal + 1) % AspectMode.entries.size])
                }
                ControlButton(
                    Icons.Filled.PhotoCamera,
                    stringResource(R.string.player_screenshot),
                    Modifier.testTag("player_screenshot"),
                ) {
                    onTouch()
                    host.onScreenshot()
                }
                ControlButton(
                    Icons.Filled.Headphones,
                    stringResource(R.string.player_play_as_audio),
                    Modifier.testTag("player_play_as_audio"),
                ) { host.onPlayAsAudio() }
                val software = host.holder.decoderMode == DecoderMode.SOFTWARE
                TextButton(
                    onClick = {
                        onTouch()
                        host.holder.chooseDecoders(if (software) DecoderMode.HARDWARE else DecoderMode.SOFTWARE)
                    },
                    modifier = Modifier.heightIn(min = Dimens.MinTouchTarget).testTag("player_decoder"),
                ) {
                    Text(
                        stringResource(if (software) R.string.player_decoder_sw else R.string.player_decoder_hw),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** The seek bar; the thumb follows the finger and the player seeks when it is let go. */
@Composable
internal fun SeekBar(state: PlayerUiState, onTouch: () -> Unit, light: Boolean) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(1)
    val colors = if (light) {
        SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
    } else {
        SliderDefaults.colors()
    }
    Slider(
        value = dragging ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
        onValueChange = {
            onTouch()
            dragging = it
        },
        onValueChangeFinished = {
            dragging?.let { state.player.seekTo((it * duration).toLong()) }
            dragging = null
        },
        colors = colors,
        modifier = Modifier.fillMaxWidth().testTag("player_seek"),
    )
}

@Composable
internal fun ControlButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    big: Boolean = false,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier.size(if (big) BIG_BUTTON else Dimens.MinTouchTarget)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(if (big) BIG_ICON else ICON))
    }
}

/** Subtitles drawn by Media3's SubtitleView, which keeps SSA/ASS styling and bitmap subtitles (PGS, VobSub). */
@OptIn(UnstableApi::class)
@Composable
private fun Subtitles(player: Player, scale: Float, raised: Boolean) {
    AndroidView(
        factory = { context ->
            SubtitleView(context).apply {
                setUserDefaultStyle()
                setUserDefaultTextSize()
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
            // The user's caption size from Android settings, times the size picked in the player.
            view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * scale)
            // Above the seek bar and its buttons while they show, so the text stays readable.
            val metrics = view.resources.displayMetrics
            val height = view.height.takeIf { it > 0 } ?: metrics.heightPixels
            val controls = CONTROLS_HEIGHT_DP * metrics.density / height
            view.setBottomPaddingFraction(if (raised) controls else SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
            view.setCues(player.currentCues.cues)
            val listener = object : Player.Listener {
                override fun onCues(cueGroup: CueGroup) = view.setCues(cueGroup.cues)
            }
            (view.tag as? Player.Listener)?.let(player::removeListener)
            player.addListener(listener)
            view.tag = listener
        },
        onRelease = { view -> (view.tag as? Player.Listener)?.let(player::removeListener) },
    )
}

private val AspectMode.label: Int
    get() = when (this) {
        AspectMode.FIT -> R.string.player_aspect_fit
        AspectMode.FILL -> R.string.player_aspect_fill
        AspectMode.CROP -> R.string.player_aspect_crop
        AspectMode.ORIGINAL -> R.string.player_aspect_original
    }

private val OrientationMode.label: Int
    get() = when (this) {
        OrientationMode.AUTO -> R.string.player_rotate_auto
        OrientationMode.LANDSCAPE -> R.string.player_rotate_landscape
        OrientationMode.PORTRAIT -> R.string.player_rotate_portrait
    }

/** Subtitle size choices, as a multiple of the normal size. */
@Composable
private fun SubtitleSizeDialog(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_subtitles_size)) },
        text = {
            Column {
                SUBTITLE_SCALES.forEach { scale ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .selectable(selected = current == scale, role = Role.RadioButton) {
                                onPick(scale)
                                onDismiss()
                            },
                    ) {
                        RadioButton(selected = current == scale, onClick = null)
                        Text("${(scale * PERCENT).roundToInt()}%", modifier = Modifier.padding(start = Dimens.SpaceS))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_close)) } },
    )
}

private val SUBTITLE_SCALES = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
private const val CONTROLS_HEIGHT_DP = 136
private const val LOOP_POLL_MS = 100L
private const val CONTROLS_TIMEOUT_MS = 3_000L
private const val HUD_TIMEOUT_MS = 900L
private const val THIRDS = 3
private const val PERCENT = 100
private const val MS_PER_SECOND = 1000
private const val MIN_BRIGHTNESS = 0.01f
private const val SCRIM = 0.45f
private val BIG_BUTTON = 64.dp
private val BIG_ICON = 44.dp
private val ICON = 26.dp
