package com.mrfilefixit.feature.player

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.viewer.ViewableKind
import com.mrfilefixit.core.ui.theme.MffTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays a video or music file handed over by "Open with" (or by the viewer), entirely offline. The file is read
 * through the one-off read grant that came with it, so no storage permission is needed.
 *
 * Video: full screen, screen kept on, rotation handled without restarting (the surface survives), paused when the
 * app leaves the screen. Music: keeps playing in the background through [PlaybackService].
 */
@AndroidEntryPoint
class PlayerActivity : ComponentActivity() {
    @Inject
    lateinit var holder: PlayerHolder

    private var controller: ListenableFuture<MediaController>? = null
    private var isVideo by mutableStateOf(false)
    private var orientation by mutableStateOf(OrientationMode.AUTO)
    private var audioOnly by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isOpen = true
        enableEdgeToEdge()
        audioOnly = holder.audioOnlyVideo
        if (savedInstanceState == null) play(intent, replace = true)
        isVideo = savedInstanceState?.getBoolean(KEY_VIDEO) ?: (isVideo || audioOnly)
        orientation = savedInstanceState?.getString(KEY_ORIENTATION)
            ?.let { name -> OrientationMode.entries.firstOrNull { it.name == name } } ?: orientation
        setContent {
            val player = holder.player
            val state = rememberPlayerUiState(player)
            val video = (isVideo || state.hasVideo) && !audioOnly
            LaunchedEffect(video, state.isPlaying) { applyWindow(video, state.isPlaying) }
            val subtitleFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let(::addSubtitle)
            }
            val addSongs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                val items = uris.map { mediaItem(it, contentResolver.getType(it)) }
                if (items.isNotEmpty()) {
                    player.addMediaItems(items)
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                }
            }
            MffTheme(themeMode = if (video) ThemeMode.DARK else ThemeMode.SYSTEM) {
                if (video) {
                    VideoPlayerScreen(
                        state,
                        VideoHost(
                            holder = holder,
                            onBack = ::finish,
                            orientation = orientation,
                            onOrientation = ::setOrientationMode,
                            brightness = ::currentBrightness,
                            onBrightness = ::setBrightness,
                            onScreenshot = ::screenshot,
                            onPlayAsAudio = { switchAudioOnly(true) },
                            onLoadSubtitle = { subtitleFile.launch(SUBTITLE_TYPES) },
                        ),
                    )
                } else {
                    AudioPlayerScreen(
                        state,
                        AudioHost(
                            holder = holder,
                            onBack = ::finish,
                            onAddSongs = { addSongs.launch(arrayOf("audio/*")) },
                            onReturnToVideo = if (audioOnly) ({ switchAudioOnly(false) }) else null,
                        ),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A notification tap brings the screen back without a file; a new file replaces what plays.
        if (intent.data != null) play(intent, replace = true)
    }

    override fun onStart() {
        super.onStart()
        // Connecting a controller starts the session service, which shows the playback notification while playing.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controller = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        // A video stops when its screen goes away (not on rotation); music and "Play as audio" keep playing.
        val showingVideo = (isVideo || holder.player.videoSize.width > 0) && !audioOnly
        if (showingVideo && !isChangingConfigurations) holder.player.pause()
        controller?.let(MediaController::releaseFuture)
        controller = null
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_VIDEO, isVideo)
        outState.putString(KEY_ORIENTATION, orientation.name)
    }

    override fun onDestroy() {
        isOpen = false
        if (isFinishing && ((isVideo && !audioOnly) || !holder.player.isPlaying)) holder.release()
        super.onDestroy()
    }

    private fun play(intent: Intent?, replace: Boolean) {
        val uris = buildList {
            intent?.data?.let(::add)
            val clip = intent?.clipData
            if (clip != null) for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { if (it !in this) add(it) }
        }
        if (uris.isEmpty()) return
        val mime = intent?.type
        val items = uris.map { mediaItem(it, mime ?: contentResolver.getType(it)) }
        isVideo = ViewableKind.detect(mime ?: contentResolver.getType(uris.first()), displayName(uris.first())) ==
            ViewableKind.VIDEO
        if (replace) switchAudioOnly(false)
        val player = holder.player
        if (replace) player.setMediaItems(items) else player.addMediaItems(items)
        player.prepare()
        player.play()
    }

    /** A media item with the file's own name as a title until the file's tags (if any) replace it. */
    private fun mediaItem(uri: Uri, mime: String?): MediaItem {
        val name = displayName(uri)
        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(name?.substringBeforeLast('.')).build())
        // Some apps send octet-stream: let Media3 sniff the container instead of trusting it.
        mime?.takeIf { it.startsWith("video/") || it.startsWith("audio/") }?.let(builder::setMimeType)
        return builder.build()
    }

    private fun displayName(uri: Uri): String? = if (uri.scheme == "content") {
        runCatching {
            val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            cursor?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    } else {
        uri.lastPathSegment
    }

    /** "Play as audio": turns the picture track off (or back on) and switches between the video and music layouts. */
    private fun switchAudioOnly(on: Boolean) {
        audioOnly = on
        holder.audioOnlyVideo = on
        val player = holder.player
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, on)
            .build()
        if (on) {
            setOrientationMode(OrientationMode.AUTO)
            Toast.makeText(this, R.string.player_audio_mode_on, Toast.LENGTH_SHORT).show()
        }
    }

    /** Adds an .srt, .vtt, .ass or .ssa file as a subtitle track of the current video and turns it on. */
    private fun addSubtitle(uri: Uri) {
        val name = displayName(uri).orEmpty()
        val mime = subtitleMime(name)
        if (mime == null) {
            Toast.makeText(this, R.string.player_subtitles_unsupported, Toast.LENGTH_LONG).show()
            return
        }
        val player = holder.player
        val current = player.currentMediaItem ?: return
        val subtitle = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLabel(name.substringBeforeLast('.'))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val existing = current.localConfiguration?.subtitleConfigurations.orEmpty()
        val updated = current.buildUpon().setSubtitleConfigurations(existing + subtitle).build()
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val wasPlaying = player.playWhenReady
        // replaceMediaItem keeps the open source when the video is the same file, which ignores new subtitles: put a
        // new item beside the old one, move to it at the same place, then drop the old one.
        player.addMediaItem(index + 1, updated)
        player.seekTo(index + 1, position)
        player.removeMediaItem(index)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        player.prepare()
        player.playWhenReady = wasPlaying
        Toast.makeText(this, R.string.player_subtitles_added, Toast.LENGTH_SHORT).show()
    }

    /** Saves the frame on screen to Pictures/Mr File Fixit, decoded from the file at the current position. */
    private fun screenshot() {
        val player = holder.player
        val uri = player.currentMediaItem?.localConfiguration?.uri ?: return
        val positionUs = player.currentPosition * US_PER_MS
        val title = displayName(uri)?.substringBeforeLast('.') ?: "video"
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { FrameCapture.save(this@PlayerActivity, uri, positionUs, title) }
            Toast.makeText(
                this@PlayerActivity,
                if (saved) R.string.player_screenshot_saved else R.string.player_screenshot_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun applyWindow(video: Boolean, playing: Boolean) {
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        if (video) {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
        if (video && playing) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun setOrientationMode(mode: OrientationMode) {
        orientation = mode
        requestedOrientation = when (mode) {
            OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    /** The window's brightness, or the system's when the player has not changed it. Changes stay in this window. */
    private fun currentBrightness(): Float {
        val own = window.attributes.screenBrightness
        if (own >= 0f) return own
        val system = runCatching {
            android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS)
        }.getOrNull() ?: return DEFAULT_BRIGHTNESS
        return system / MAX_SYSTEM_BRIGHTNESS
    }

    private fun setBrightness(level: Float) {
        window.attributes = window.attributes.apply { screenBrightness = level.coerceIn(MIN_BRIGHTNESS, 1f) }
    }

    companion object {
        /** True while a player screen exists, so the service does not release a player that is still on screen. */
        @Volatile
        var isOpen: Boolean = false
            private set

        private const val KEY_VIDEO = "video"
        private const val US_PER_MS = 1000L

        /** Any file: subtitle files often come with no or a wrong MIME type, so the extension decides. */
        private val SUBTITLE_TYPES = arrayOf("*/*")
        private const val MIN_BRIGHTNESS = 0.01f
        private const val KEY_ORIENTATION = "orientation"
        private const val DEFAULT_BRIGHTNESS = 0.5f
        private const val MAX_SYSTEM_BRIGHTNESS = 255f
    }
}
