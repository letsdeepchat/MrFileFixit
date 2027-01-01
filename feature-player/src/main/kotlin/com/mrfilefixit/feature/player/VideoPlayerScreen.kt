package com.mrfilefixit.feature.player

import android.content.Context
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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

/** How the video fills the screen. */
enum class AspectMode(val scale: ContentScale) {
    FIT(ContentScale.Fit),
    FILL(ContentScale.FillBounds),
    CROP(ContentScale.Crop),
}

/** What the video screen needs from its activity: window brightness and orientation live there. */
class VideoHost(
    val onBack: () -> Unit,
    val orientation: OrientationMode,
    val onOrientation: (OrientationMode) -> Unit,
    /** Current window brightness 0..1, or null when it follows the system. */
    val brightness: () -> Float,
    val onBrightness: (Float) -> Unit,
)

/**
 * The video player, MX Player style. Gestures: double-tap the left or right third to go back or forward 10 s; drag
 * sideways anywhere to scrub with a time preview; drag up and down on the right half for volume and on the left half
 * for brightness. Controls: play/pause, +-10 s, seek bar, speed 0.5x to 2x, audio track and subtitle choice,
 * Fit / Fill / Crop, Auto / Landscape / Portrait, and a lock that ignores every touch except its own button.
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
    var interaction by remember { mutableIntStateOf(0) }
    // Controls hide 3 s after the last touch while playing.
    LaunchedEffect(controlsVisible, state.isPlaying, interaction, menu) {
        if (controlsVisible && state.isPlaying && menu == null) {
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
        Subtitles(player)
        if (!locked) {
            GestureLayer(
                state = state,
                host = host,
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
                    TopBar(state, host, aspect, onAspect = { aspect = it }, onMenu = { menu = it }, onTouch = {
                        interaction++
                    })
                    CenterControls(player, state, Modifier.align(Alignment.Center)) { interaction++ }
                    BottomBar(state, Modifier.align(Alignment.BottomCenter), onLock = {
                        locked = true
                        interaction++
                    }) { interaction++ }
                }
            }
        }
        state.error?.let { PlayerErrorCard(it, Modifier.align(Alignment.Center)) }
    }
    menu?.let { shown ->
        PlayerMenuDialog(shown, state, onDismiss = { menu = null })
    }
}

/** On-screen readout for a gesture. */
private data class Hud(val icon: ImageVector, val text: String)

@Composable
private fun GestureLayer(state: PlayerUiState, host: VideoHost, onTap: () -> Unit, onHud: (Hud) -> Unit) {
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
                                player.seekBack()
                                onHud(Hud(Icons.Filled.Replay10, back10))
                            }
                            offset.x > size.width - third -> {
                                player.seekForward()
                                onHud(Hud(Icons.Filled.Forward10, forward10))
                            }
                            else -> if (player.isPlaying) player.pause() else player.play()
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
                    onDragEnd = { player.seekTo(scrubTarget(scrubStart, scrubFraction, state.durationMs)) },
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
    aspect: AspectMode,
    onAspect: (AspectMode) -> Unit,
    onMenu: (PlayerMenu) -> Unit,
    onTouch: () -> Unit,
) {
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
        if (state.groups(C.TRACK_TYPE_AUDIO).size > 1) {
            ControlButton(Icons.Filled.Audiotrack, stringResource(R.string.player_audio_track)) {
                onTouch()
                onMenu(PlayerMenu.AUDIO)
            }
        }
        ControlButton(Icons.Filled.Subtitles, stringResource(R.string.player_subtitles)) {
            onTouch()
            onMenu(PlayerMenu.SUBTITLES)
        }
        ControlButton(Icons.Filled.Speed, stringResource(R.string.player_speed_value, formatSpeed(state.speed))) {
            onTouch()
            onMenu(PlayerMenu.SPEED)
        }
        ControlButton(Icons.Filled.AspectRatio, stringResource(aspect.label), Modifier.testTag("player_aspect")) {
            onTouch()
            onAspect(AspectMode.entries[(aspect.ordinal + 1) % AspectMode.entries.size])
        }
        ControlButton(Icons.Filled.ScreenRotation, stringResource(host.orientation.label)) {
            onTouch()
            host.onOrientation(OrientationMode.entries[(host.orientation.ordinal + 1) % OrientationMode.entries.size])
        }
    }
}

@Composable
private fun CenterControls(player: Player, state: PlayerUiState, modifier: Modifier, onTouch: () -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceXl)) {
        ControlButton(Icons.Filled.Replay10, stringResource(R.string.player_back_10), big = true) {
            onTouch()
            player.seekBack()
        }
        ControlButton(
            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
            Modifier.testTag("player_play_pause"),
            big = true,
        ) {
            onTouch()
            if (state.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (state.isPlaying) player.pause() else player.play()
        }
        ControlButton(Icons.Filled.Forward10, stringResource(R.string.player_forward_10), big = true) {
            onTouch()
            player.seekForward()
        }
    }
}

@Composable
private fun BottomBar(state: PlayerUiState, modifier: Modifier, onLock: () -> Unit, onTouch: () -> Unit) {
    Column(modifier.fillMaxWidth().background(Color.Black.copy(alpha = SCRIM)).padding(horizontal = Dimens.SpaceS)) {
        SeekBar(state, onTouch, light = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${formatTime(state.positionMs)} / ${formatTime(state.durationMs)}",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            ControlButton(
                Icons.Filled.LockOpen,
                stringResource(R.string.player_lock),
                Modifier.testTag("player_lock"),
            ) {
                onLock()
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
private fun Subtitles(player: Player) {
    AndroidView(
        factory = { context ->
            SubtitleView(context).apply {
                setUserDefaultStyle()
                setUserDefaultTextSize()
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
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
    }

private val OrientationMode.label: Int
    get() = when (this) {
        OrientationMode.AUTO -> R.string.player_rotate_auto
        OrientationMode.LANDSCAPE -> R.string.player_rotate_landscape
        OrientationMode.PORTRAIT -> R.string.player_rotate_portrait
    }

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
