package com.mrfilefixit.feature.player

import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one ExoPlayer of the app, whoever starts it: the music and video libraries, the File Manager, the file viewer or
 * another app's "Open with". The player screen draws its video and controls, [PlaybackService] puts it in the
 * notification, the lock screen and Quick Settings, and [MiniPlayerBar] shows it at the bottom of the app's screens.
 *
 * While a player exists, a controller stays connected to [PlaybackService], so its session and its notification live
 * exactly as long as the player does: nothing can play without controls. [release] (the bar's close button, the
 * notification's stop button, or swiping the app away while paused) ends both.
 *
 * Decoding: the phone's own decoders first (hardware, then any software decoder Android has), and the bundled FFmpeg
 * audio decoder from core-media as the fallback for formats the phone lacks, such as AC3, E-AC3, DTS and TrueHD.
 * Everything plays from local files only: the app has no internet permission, so no stream can be fetched.
 */
@OptIn(UnstableApi::class)
@Singleton
class PlayerHolder @Inject constructor(@ApplicationContext private val context: Context) {
    private val scope = MainScope()
    private val active = MutableStateFlow<ExoPlayer?>(null)
    private var link: ListenableFuture<MediaController>? = null
    private var queueing: Job? = null

    /** The player while there is one, for the mini-player bar. */
    val session: StateFlow<ExoPlayer?> = active.asStateFlow()

    /** Called just before the player goes away, so [PlaybackService] can take down its session and notification. */
    var onRelease: (() -> Unit)? = null

    val player: ExoPlayer
        get() = active.value ?: build().also {
            active.value = it
            // Binding starts the session service; it stays bound, and so alive, until release().
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            link = MediaController.Builder(context, token).buildAsync()
        }

    /** The current player, or null when none is built; never builds one. */
    val current: ExoPlayer? get() = active.value

    /** True when something is loaded, playing or paused. */
    val hasItems: Boolean get() = (current?.mediaItemCount ?: 0) > 0

    /** True when what was opened is a video (its picture may be off: see [audioOnlyVideo]). */
    var isVideo: Boolean = false
        private set

    /** Equalizer, bass boost and virtualizer on the player's audio session, where the phone has them. */
    val effects = AudioEffects()

    /** Pauses playback after a chosen time or at the end of the current song or video. */
    val sleepTimer = SleepTimer { current }

    /**
     * True while a video plays as audio only ("Play as audio"): its picture track is off so it can keep playing in
     * the background, and the player screen shows the music layout with a button back to the picture. Kept here
     * rather than in the screen, so a notification tap after the screen closed still knows it is a video.
     */
    var audioOnlyVideo: Boolean = false

    /** Hardware decoders first (default) or software decoders only; read each time a decoder is chosen. */
    var decoderMode: DecoderMode by mutableStateOf(DecoderMode.HARDWARE)
        private set

    /** True while software decoding was chosen by the player after a decoder error, not by the user. */
    private var fellBack = false

    /**
     * The speed the user picked. Re-applied after every new file or track change, so it is kept across seeks,
     * songs and queue changes for every format (MP3, AAC, WAV, M4A, OGG, FLAC, video).
     */
    var speed: Float = 1f
        private set

    fun setSpeed(value: Float) {
        speed = clampSpeed(value)
        current?.playbackParameters = PlaybackParameters(speed)
    }

    /**
     * Switches between hardware and software decoding. Decoders are chosen when a renderer starts, so the current
     * file is stopped and prepared again at the same position, which takes a moment but keeps the queue.
     */
    fun chooseDecoders(mode: DecoderMode) {
        fellBack = false
        if (mode != decoderMode) switchDecoders(mode)
    }

    private fun switchDecoders(mode: DecoderMode) {
        decoderMode = mode
        val player = current ?: return
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        player.stop()
        player.seekTo(position)
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    /**
     * Loads [first] and, unless [play] is off, plays it at once; [rest] is resolved off the main thread and joins the
     * queue when it is ready.
     */
    fun open(first: MediaItem, video: Boolean, play: Boolean, rest: () -> List<MediaItem>) {
        queueing?.cancel()
        forgetFallback()
        isVideo = video
        audioOnlyVideo = false
        setPicture(true)
        val player = player
        player.setMediaItem(first)
        player.prepare()
        player.playWhenReady = play
        queueing = scope.launch {
            val items = withContext(Dispatchers.IO) { rest() }
            if (items.isNotEmpty()) player.addMediaItems(items)
        }
    }

    /**
     * Turns the picture track on or off. Off while no screen shows the video: its sound can then go on from the
     * mini-player or the notification without decoding pictures nobody sees.
     */
    fun setPicture(on: Boolean) {
        val player = current ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on)
            .build()
    }

    /** Play or pause, from any state: a stopped session is prepared again, a finished one starts over. */
    fun togglePlay() {
        val player = current ?: return
        when {
            player.isPlaying -> player.pause()
            else -> {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
        }
    }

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
        val extractors = playerExtractors()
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
                player.addListener(fallback)
                player.addListener(nameArtist)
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

    /**
     * A file the phone's hardware decoder gives up on (often 10-bit HEVC, AV1 or an unusual profile) goes on at the
     * same place with software decoders. The next file tries the hardware again.
     */
    private val fallback = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            if (decoderMode == DecoderMode.SOFTWARE || error.errorCode !in DECODER_ERRORS) return
            fellBack = true
            switchDecoders(DecoderMode.SOFTWARE)
            Toast.makeText(context, R.string.player_fell_back, Toast.LENGTH_SHORT).show()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) forgetFallback()
        }
    }

    private fun forgetFallback() {
        if (fellBack) decoderMode = DecoderMode.HARDWARE
        fellBack = false
    }

    /** A file without an artist tag shows its folder there, in the app, the notification and the lock screen. */
    private val nameArtist = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState != Player.STATE_READY || player.mediaMetadata.artist != null) return
            val item = player.currentMediaItem ?: return
            val folder = item.mediaMetadata.extras?.getString(MediaItems.FOLDER) ?: return
            val metadata = item.mediaMetadata.buildUpon().setArtist(folder).build()
            // Same file, new label: playback goes on untouched.
            player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setMediaMetadata(metadata).build())
        }
    }

    private val codecSelector = MediaCodecSelector { mimeType, secure, tunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        when {
            decoderMode == DecoderMode.HARDWARE -> all
            // No decoder from the phone at all, so the bundled FFmpeg one takes the track.
            MimeTypes.isAudio(mimeType) && FfmpegLibrary.supportsFormat(mimeType) -> emptyList()
            // Software only; if the phone has no software decoder for this format, use what there is.
            else -> all.filter { it.softwareOnly }.ifEmpty { all }
        }
    }

    fun release() {
        queueing?.cancel()
        sleepTimer.cancel()
        forgetFallback()
        audioOnlyVideo = false
        isVideo = false
        val player = active.value ?: return
        // The bar goes first, so nothing draws a released player.
        active.value = null
        onRelease?.invoke()
        link?.let(MediaController::releaseFuture)
        link = null
        effects.release()
        player.release()
    }

    companion object {
        const val SEEK_MS = 10_000L

        private val DECODER_ERRORS = setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        )
    }
}

/** Media3's extractors, set up so that every music file can seek: see [SeekableAc3Extractor]. */
@OptIn(UnstableApi::class)
internal fun playerExtractors(): ExtractorsFactory = Ac3SeekingExtractors(
    DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true),
)
