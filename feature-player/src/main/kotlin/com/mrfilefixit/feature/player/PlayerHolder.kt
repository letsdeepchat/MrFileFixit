package com.mrfilefixit.feature.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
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
@OptIn(UnstableApi::class)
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

    /** Equalizer, bass boost and virtualizer on the player's audio session, where the phone has them. */
    val effects = AudioEffects()

    /** Pauses playback after a chosen time or at the end of the current song or video. */
    val sleepTimer = SleepTimer { instance }

    /**
     * True while a video plays as audio only ("Play as audio"): its picture track is off so it can keep playing in
     * the background, and the player screen shows the music layout with a button back to the picture. Kept here
     * rather than in the screen, so a notification tap after the screen closed still knows it is a video.
     */
    var audioOnlyVideo: Boolean = false

    /** Hardware decoders first (default) or software decoders only; read each time a decoder is chosen. */
    @Volatile
    var decoderMode: DecoderMode = DecoderMode.HARDWARE
        private set

    /**
     * The speed the user picked. Re-applied after every new file or track change, so it is kept across seeks,
     * songs and queue changes for every format (MP3, AAC, WAV, M4A, OGG, FLAC, video).
     */
    var speed: Float = 1f
        private set

    fun setSpeed(value: Float) {
        speed = clampSpeed(value)
        instance?.playbackParameters = PlaybackParameters(speed)
    }

    /**
     * Switches between hardware and software decoding. Decoders are chosen when a renderer starts, so the current
     * file is stopped and prepared again at the same position, which takes a moment but keeps the queue.
     */
    fun setDecoderMode(mode: DecoderMode) {
        if (mode == decoderMode) return
        decoderMode = mode
        val player = instance ?: return
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        player.stop()
        player.seekTo(position)
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    @OptIn(UnstableApi::class)
    private fun build(): ExoPlayer {
        val renderers = DefaultRenderersFactory(context)
            // ON (not PREFER): the FFmpeg renderer is tried only after the phone's own decoders.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            // A hardware decoder that fails to start falls back to the next decoder instead of stopping playback.
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(codecSelector)
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    // Subtitles with no language tag (common in MKV) can still be picked in the track menu.
                    .setSelectUndeterminedTextLanguage(true)
                    // Play a track even when the phone reports it cannot decode it in hardware at full speed.
                    .setExceedRendererCapabilitiesIfNecessary(true),
            )
        }
        // Raw ADTS .aac (and constant-bitrate MP3 / AMR) files have no seek index: without constant-bitrate seeking
        // ExoPlayer treats them as unseekable, so +10 s restarted the song from 0 and the seek bar did not move.
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors))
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
            .also { player ->
                player.playbackParameters = PlaybackParameters(speed)
                player.addListener(keepSpeed)
                effects.attach(player.audioSessionId)
            }
    }

    /** Puts the chosen speed back if a new item or a re-prepare reset it. */
    private val keepSpeed = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackParameters.speed != speed &&
                events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAYBACK_STATE_CHANGED)
            ) {
                player.playbackParameters = PlaybackParameters(speed)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) = effects.attach(audioSessionId)
    }

    private val codecSelector = MediaCodecSelector { mimeType, secure, tunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        if (decoderMode == DecoderMode.SOFTWARE) {
            // Software only; if the phone has no software decoder for this format, use what there is.
            all.filter { it.softwareOnly }.ifEmpty { all }
        } else {
            all
        }
    }

    fun release() {
        audioOnlyVideo = false
        sleepTimer.cancel()
        effects.release()
        instance?.release()
        instance = null
    }

    companion object {
        const val SEEK_MS = 10_000L
    }
}
