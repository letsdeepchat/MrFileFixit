package com.mrfilefixit.feature.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the sleep timer is set to. */
sealed interface SleepState {
    data object Off : SleepState

    /** Pauses when [endsAtElapsed] (SystemClock.elapsedRealtime) is reached; [minutes] is what the user picked. */
    data class At(val endsAtElapsed: Long, val minutes: Int = 0) : SleepState

    /** Pauses when the current song or video ends. */
    data object EndOfTrack : SleepState
}

/**
 * Pauses playback after a number of minutes, or at the end of the current item. Lives with the shared player, so it
 * keeps counting with the screen off or the app in the background. Only one timer at a time; [cancel] clears it.
 */
@OptIn(UnstableApi::class)
class SleepTimer(private val player: () -> ExoPlayer?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val _state = MutableStateFlow<SleepState>(SleepState.Off)
    val state: StateFlow<SleepState> = _state.asStateFlow()

    fun start(minutes: Int) {
        cancel()
        val ends = SystemClock.elapsedRealtime() + minutes * MS_PER_MINUTE
        _state.value = SleepState.At(ends, minutes)
        job = scope.launch {
            while (isActive && SystemClock.elapsedRealtime() < ends) delay(TICK_MS)
            player()?.pause()
            _state.value = SleepState.Off
        }
    }

    fun endOfTrack() {
        cancel()
        val current = player() ?: return
        current.pauseAtEndOfMediaItems = true
        _state.value = SleepState.EndOfTrack
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying && current.playbackState != Player.STATE_BUFFERING) finishEndOfTrack(current, this)
            }
        }
        current.addListener(listener)
        job = scope.launch {
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                current.removeListener(listener)
                current.pauseAtEndOfMediaItems = false
            }
        }
    }

    private fun finishEndOfTrack(player: ExoPlayer, listener: Player.Listener) {
        player.removeListener(listener)
        player.pauseAtEndOfMediaItems = false
        job?.cancel()
        job = null
        _state.value = SleepState.Off
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = SleepState.Off
    }

    companion object {
        /** The ready-made choices in minutes; "End of track" and "Custom" are offered next to them. */
        val PRESETS = listOf(15, 30, 45, 60)
        const val MAX_CUSTOM_MINUTES = 600
        private const val MS_PER_MINUTE = 60_000L
        private const val TICK_MS = 1_000L
    }
}
