package com.mrfilefixit.feature.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one ExoPlayer of the app, shared by the player screen (which draws its video and controls) and
 * [PlaybackService] (which keeps music going in the background with lock-screen and notification controls).
 *
 * Decoding: the phone's own decoders first (hardware, then any software decoder Android has), and the bundled FFmpeg
 * audio decoder from core-media as the fallback for formats the phone lacks, such as AC3, E-AC3, DTS and TrueHD.
 * Everything plays from local files only: the app has no internet permission, so no stream can be fetched.
 */
@Singleton
class PlayerHolder @Inject constructor(@ApplicationContext private val context: Context) {
    private var instance: ExoPlayer? = null

    /**
     * Called with each newly built player. [PlaybackService] uses it to move its media session onto the new player:
     * after the screen releases a paused player, the next file gets a fresh one, and without this the notification and
     * lock-screen controls kept driving the released player (no controls, stale state).
     */
    var onNewPlayer: ((ExoPlayer) -> Unit)? = null

    val player: ExoPlayer
        @OptIn(UnstableApi::class)
        get() = instance ?: build().also {
            instance = it
            onNewPlayer?.invoke(it)
        }

    /** The current player, or null when none is built; never builds one. */
    val current: ExoPlayer? get() = instance

    val isCreated: Boolean get() = instance != null

    @OptIn(UnstableApi::class)
    private fun build(): ExoPlayer {
        val renderers = DefaultRenderersFactory(context)
            // ON (not PREFER): the FFmpeg renderer is tried only after the phone's own decoders.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            // A hardware decoder that fails to start falls back to the next decoder instead of stopping playback.
            .setEnableDecoderFallback(true)
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    // Subtitles with no language tag (common in MKV) can still be picked in the track menu.
                    .setSelectUndeterminedTextLanguage(true)
                    // Play a track even when the phone reports it cannot decode it in hardware at full speed.
                    .setExceedRendererCapabilitiesIfNecessary(true),
            )
        }
        return ExoPlayer.Builder(context, renderers)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                // Pause for calls and other apps' audio, and resume after.
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .build()
    }

    fun release() {
        instance?.release()
        instance = null
    }

    companion object {
        const val SEEK_MS = 10_000L
    }
}
