package com.mrfilefixit.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import kotlinx.coroutines.delay

/**
 * What the player screen shows, read from the [Player] through its listener. Position is polled four times a second
 * only while playing, so a paused player costs nothing.
 */
@Stable
class PlayerUiState(val player: Player) {
    var isPlaying by mutableStateOf(player.isPlaying)
        private set
    var playbackState by mutableIntStateOf(player.playbackState)
        private set
    var positionMs by mutableLongStateOf(player.currentPosition)
        internal set
    var durationMs by mutableLongStateOf(player.duration.coerceAtLeast(0))
        private set
    var tracks by mutableStateOf(player.currentTracks)
        private set
    var metadata by mutableStateOf(player.mediaMetadata)
        private set
    var videoSize by mutableStateOf(player.videoSize)
        private set
    var error by mutableStateOf<PlaybackException?>(player.playerError)
        private set
    var speed by mutableFloatStateOf(player.playbackParameters.speed)
        private set
    var shuffle by mutableStateOf(player.shuffleModeEnabled)
        private set
    var repeatMode by mutableIntStateOf(player.repeatMode)
        private set
    var hasNext by mutableStateOf(player.hasNextMediaItem())
        private set
    var hasPrevious by mutableStateOf(player.hasPreviousMediaItem())
        private set

    /** True while something is loaded, playing or paused. */
    var hasItems by mutableStateOf(player.mediaItemCount > 0)
        private set

    val hasVideo: Boolean get() = videoSize != VideoSize.UNKNOWN && videoSize.width > 0
    val isBuffering: Boolean get() = playbackState == Player.STATE_BUFFERING

    internal val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            isPlaying = player.isPlaying
            playbackState = player.playbackState
            positionMs = player.currentPosition
            durationMs = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
            tracks = player.currentTracks
            metadata = player.mediaMetadata
            videoSize = player.videoSize
            error = player.playerError
            speed = player.playbackParameters.speed
            shuffle = player.shuffleModeEnabled
            repeatMode = player.repeatMode
            hasNext = player.hasNextMediaItem()
            hasPrevious = player.hasPreviousMediaItem()
            hasItems = player.mediaItemCount > 0
        }
    }

    /** Groups of [type] (C.TRACK_TYPE_AUDIO or C.TRACK_TYPE_TEXT) the user can choose from. */
    fun groups(type: Int): List<Tracks.Group> = tracks.groups.filter { it.type == type && it.isSupported }

    val title: String? get() = metadata.title?.toString() ?: metadata.displayTitle?.toString()

    val artist: String? get() = (metadata.artist ?: metadata.albumArtist)?.toString()

    val artwork: ByteArray? get() = metadata.artworkData
}

@Composable
fun rememberPlayerUiState(player: Player): PlayerUiState {
    val state = remember(player) { PlayerUiState(player) }
    DisposableEffect(player) {
        player.addListener(state.listener)
        onDispose { player.removeListener(state.listener) }
    }
    LaunchedEffect(player, state.isPlaying) {
        while (state.isPlaying) {
            state.positionMs = player.currentPosition
            delay(POSITION_POLL_MS)
        }
    }
    return state
}

private const val POSITION_POLL_MS = 250L
