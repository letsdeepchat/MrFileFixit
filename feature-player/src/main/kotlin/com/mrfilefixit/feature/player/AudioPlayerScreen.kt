package com.mrfilefixit.feature.player

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.media3.common.Player
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the music screen needs besides the player state. */
class AudioHost(
    val holder: PlayerHolder,
    val onBack: () -> Unit,
    val onAddSongs: () -> Unit,
    /** Opens the trim editor; null for a video playing as audio, which is trimmed from its own screen. */
    val onTrim: (() -> Unit)?,
    /** Set when this is a video playing as audio: brings the picture back. */
    val onReturnToVideo: (() -> Unit)? = null,
)

/**
 * The music player: album art when the file has it, title and artist, seek bar, previous / next song, -10 s / +10 s,
 * play / pause, shuffle, repeat (off, all, one), speed 0.5x to 3x, equalizer, sleep timer, the queue and file
 * details. Music keeps playing with the screen off or in another app, controlled from the notification and the lock
 * screen. A video switched to "Play as audio" shows here too, with a button back to the picture.
 */
@Composable
fun AudioPlayerScreen(state: PlayerUiState, host: AudioHost) {
    val player = state.player
    var dialog by remember { mutableStateOf<AudioDialog?>(null) }
    val sleep by host.holder.sleepTimer.state.collectAsState()
    val context = LocalContext.current
    val cannotSeek = stringResource(R.string.player_cannot_seek)
    val seek: (Long) -> Unit = { delta ->
        if (!player.seekBy(delta)) Toast.makeText(context, cannotSeek, Toast.LENGTH_SHORT).show()
    }
    ToolScaffold(
        title = stringResource(R.string.player_music_title),
        onBack = host.onBack,
        modifier = Modifier.testTag("audio_player"),
        actions = {
            host.onReturnToVideo?.let {
                ControlButton(
                    Icons.Filled.OndemandVideo,
                    stringResource(R.string.player_return_to_video),
                    Modifier.testTag("player_return_video"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = it,
                )
            }
            host.onTrim?.let {
                ControlButton(
                    Icons.Filled.ContentCut,
                    stringResource(R.string.player_trim),
                    Modifier.testTag("player_trim"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    onClick = it,
                )
            }
            ControlButton(
                Icons.AutoMirrored.Filled.PlaylistAdd,
                stringResource(R.string.player_add_songs),
                tint = MaterialTheme.colorScheme.onSurface,
                onClick = host.onAddSongs,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Dimens.ScreenPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                Artwork(state.artwork)
                Text(
                    state.title ?: stringResource(R.string.player_unknown_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                state.artist?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SeekBar(state, onTouch = {}, light = false)
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(state.positionMs), style = MaterialTheme.typography.labelMedium)
                    Text(
                        formatTime(state.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
                Transport(player, state, seek, host.holder::togglePlay)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val onSurface = MaterialTheme.colorScheme.onSurface
                    val active = MaterialTheme.colorScheme.primary
                    ControlButton(
                        Icons.Filled.Shuffle,
                        stringResource(if (state.shuffle) R.string.player_shuffle_on else R.string.player_shuffle_off),
                        tint = if (state.shuffle) active else onSurface,
                    ) { player.shuffleModeEnabled = !state.shuffle }
                    ControlButton(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        stringResource(state.repeatMode.repeatLabel),
                        tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) onSurface else active,
                    ) {
                        player.repeatMode = when (state.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                    TextButton(onClick = { dialog = AudioDialog.SPEED }, modifier = Modifier.testTag("player_speed")) {
                        Icon(Icons.Filled.Speed, contentDescription = null)
                        Text(
                            stringResource(R.string.player_speed_value, formatSpeed(state.speed)),
                            modifier = Modifier.padding(start = Dimens.SpaceXs),
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val onSurface = MaterialTheme.colorScheme.onSurface
                    val active = MaterialTheme.colorScheme.primary
                    ControlButton(
                        Icons.Filled.GraphicEq,
                        stringResource(R.string.player_equalizer),
                        Modifier.testTag("player_eq_button"),
                        tint = if (host.holder.effects.enabled) active else onSurface,
                    ) { dialog = AudioDialog.EQUALIZER }
                    ControlButton(
                        Icons.Filled.Bedtime,
                        stringResource(R.string.player_sleep_timer),
                        Modifier.testTag("player_sleep_button"),
                        tint = if (sleep == SleepState.Off) onSurface else active,
                    ) { dialog = AudioDialog.SLEEP }
                    ControlButton(
                        Icons.AutoMirrored.Filled.QueueMusic,
                        stringResource(R.string.player_queue_title),
                        Modifier.testTag("player_queue_button"),
                        tint = onSurface,
                    ) { dialog = AudioDialog.QUEUE }
                    ControlButton(
                        Icons.Filled.Info,
                        stringResource(R.string.player_media_info),
                        Modifier.testTag("player_info_button"),
                        tint = onSurface,
                    ) { dialog = AudioDialog.INFO }
                }
                Text(
                    stringResource(R.string.player_background_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                state.error?.let { PlayerErrorCard(it) }
            }
        }
    }
    val close = { dialog = null }
    when (dialog) {
        AudioDialog.SPEED -> SpeedDialog(host.holder, state, video = false, onDismiss = close)
        AudioDialog.EQUALIZER -> EqualizerDialog(host.holder.effects, onDismiss = close)
        AudioDialog.SLEEP -> SleepTimerDialog(host.holder.sleepTimer, onDismiss = close)
        AudioDialog.QUEUE -> QueueDialog(state, onDismiss = close)
        AudioDialog.INFO -> MediaInfoDialog(state, onDismiss = close)
        null -> Unit
    }
}

private enum class AudioDialog { SPEED, EQUALIZER, SLEEP, QUEUE, INFO }

@Composable
private fun Transport(player: Player, state: PlayerUiState, seek: (Long) -> Unit, onPlayPause: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        ControlButton(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), tint = tint) {
            player.seekToPrevious()
        }
        ControlButton(
            Icons.Filled.Replay10,
            stringResource(R.string.player_back_10),
            Modifier.testTag("player_back_10"),
            tint = tint,
        ) { seek(-PlayerHolder.SEEK_MS) }
        ControlButton(
            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
            Modifier.testTag("player_play_pause"),
            big = true,
            tint = MaterialTheme.colorScheme.primary,
        ) {
            onPlayPause()
        }
        ControlButton(
            Icons.Filled.Forward10,
            stringResource(R.string.player_forward_10),
            Modifier.testTag("player_forward_10"),
            tint = tint,
        ) { seek(PlayerHolder.SEEK_MS) }
        ControlButton(Icons.Filled.SkipNext, stringResource(R.string.player_next), tint = tint) {
            if (state.hasNext) player.seekToNext()
        }
    }
}

/** The file's embedded cover, decoded off the main thread at a small size; a music note when there is none. */
@Composable
private fun Artwork(data: ByteArray?) {
    val image by produceState<ImageBitmap?>(null, data) {
        value = data?.let { bytes ->
            withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= ART_PX) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
            }
        }
    }
    Box(
        Modifier
            .fillMaxWidth(ART_WIDTH)
            .aspectRatio(1f)
            .clip(RoundedCornerShape(Dimens.CardCorner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val art = image
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Dimens.IconBadge),
            )
        }
    }
}

private val Int.repeatLabel: Int
    get() = when (this) {
        Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
        Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
        else -> R.string.player_repeat_off
    }

private const val ART_PX = 720
private const val ART_WIDTH = 0.7f
