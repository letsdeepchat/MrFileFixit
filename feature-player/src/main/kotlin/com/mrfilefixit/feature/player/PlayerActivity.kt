package com.mrfilefixit.feature.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.mrfilefixit.core.domain.prefs.DEFAULT_THEME_MODE
import com.mrfilefixit.core.domain.prefs.ThemeMode
import com.mrfilefixit.core.domain.viewer.ViewableKind
import com.mrfilefixit.core.ui.theme.MffTheme
import com.mrfilefixit.feature.player.trim.TrimScreen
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

    private var isVideo by mutableStateOf(false)
    private var orientation by mutableStateOf(OrientationMode.AUTO)
    private var audioOnly by mutableStateOf(false)

    /** The trim editor is open; [trimOnly]: it was opened from a file list, so closing it closes the screen. */
    private var trimming by mutableStateOf(false)
    private var trimOnly = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The mini-player and the notification open this screen without a file: it then shows what is loaded. After
        // Android closed the app in the background, nothing is, so the file this screen was opened with plays again.
        if (savedInstanceState == null || !holder.hasItems) play(intent)
        if (!holder.hasItems) {
            finish()
            return
        }
        audioOnly = holder.audioOnlyVideo
        isVideo = holder.isVideo
        if (savedInstanceState != null) {
            trimming = savedInstanceState.getBoolean(KEY_TRIM)
            trimOnly = trimming && intent.getBooleanExtra(EXTRA_TRIM, false)
        }
        orientation = savedInstanceState?.getString(KEY_ORIENTATION)
            ?.let { name -> OrientationMode.entries.firstOrNull { it.name == name } } ?: orientation
        val theme = appTheme()
        setContent {
            // Closed from the notification: the screen closes too.
            val player = holder.session.collectAsState().value
            if (player == null) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            val state = rememberPlayerUiState(player)
            val video = (isVideo || state.hasVideo) && !audioOnly
            LaunchedEffect(video, trimming, state.isPlaying) {
                applyWindow(fullScreen = video && !trimming, keepOn = video && state.isPlaying)
            }
            val subtitleFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let(::addSubtitle)
            }
            val addSongs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                lifecycleScope.launch {
                    val items = withContext(Dispatchers.IO) {
                        uris.map { MediaItems.of(this@PlayerActivity, it, contentResolver.getType(it)) }
                    }
                    player.addMediaItems(items)
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                }
            }
            MffTheme(themeMode = if (video && !trimming) ThemeMode.DARK else theme) {
                // Test tags as view ids, for UiAutomator: the same as in the main app.
                Box(Modifier.semantics { testTagsAsResourceId = true }, propagateMinConstraints = true) {
                    if (trimming) {
                        TrimScreen(state, player, video, onClose = ::closeTrim)
                    } else if (video) {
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
                                onTrim = ::openTrim,
                            ),
                        )
                    } else {
                        AudioPlayerScreen(
                            state,
                            AudioHost(
                                holder = holder,
                                onBack = ::finish,
                                onAddSongs = { addSongs.launch(arrayOf("audio/*")) },
                                onTrim = if (audioOnly) null else ::openTrim,
                                onReturnToVideo = if (audioOnly) ({ switchAudioOnly(false) }) else null,
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A notification tap brings the screen back without a file; a new file replaces what plays.
        if (intent.data != null) {
            setIntent(intent)
            play(intent)
            audioOnly = false
            isVideo = holder.isVideo
        }
    }

    override fun onStart() {
        super.onStart()
        val player = holder.current ?: return
        if (!audioOnly) holder.setPicture(true)
        // A video left with Back was stopped to free its decoders; it goes on from where it was.
        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) player.prepare()
    }

    override fun onStop() {
        // A video pauses when its screen goes away (not on rotation) and stays in the mini-player and the
        // notification, where its sound can go on. Music and "Play as audio" keep playing.
        val player = holder.current
        if (player != null && isVideo && !audioOnly && !isChangingConfigurations) {
            player.pause()
            holder.setPicture(false)
            if (isFinishing) player.stop()
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_ORIENTATION, orientation.name)
        outState.putBoolean(KEY_TRIM, trimming)
    }

    /** Plays the file the intent carries, with any others in its clip data as the queue after it. */
    private fun play(intent: Intent?) {
        if (intent == null) return
        val first = intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return
        val clip = intent.clipData
        val mime = intent.type ?: contentResolver.getType(first)
        val video = ViewableKind.detect(mime, MediaItems.displayName(this, first)) == ViewableKind.VIDEO
        val app = applicationContext
        val item = MediaItems.of(app, first, mime)
        // From a file list's Trim button: the editor opens on the paused file.
        trimOnly = intent.getBooleanExtra(EXTRA_TRIM, false)
        trimming = trimOnly
        holder.open(item, video, play = !trimOnly) {
            (0 until (clip?.itemCount ?: 0)).mapNotNull { clip?.getItemAt(it)?.uri }.filter { it != first }.distinct()
                .map { MediaItems.of(app, it, mime) }
        }
        if (first.authority?.startsWith(packageName) != true) PlaybackService.keepAccess(this, intent)
    }

    private fun openTrim() {
        setOrientationMode(OrientationMode.AUTO)
        trimming = true
    }

    private fun closeTrim() {
        trimming = false
        if (trimOnly) {
            // Nothing was playing for its own sake, so no mini-player stays behind.
            finish()
            holder.release()
        }
    }

    /** The app's Light / Dark / System choice, from the same small file the app reads before its first frame. */
    private fun appTheme(): ThemeMode = getSharedPreferences("theme_boot", MODE_PRIVATE).getString("mode", null)
        ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: DEFAULT_THEME_MODE

    /** "Play as audio": turns the picture track off (or back on) and switches between the video and music layouts. */
    private fun switchAudioOnly(on: Boolean) {
        audioOnly = on
        holder.audioOnlyVideo = on
        holder.setPicture(!on)
        if (on) {
            setOrientationMode(OrientationMode.AUTO)
            Toast.makeText(this, R.string.player_audio_mode_on, Toast.LENGTH_SHORT).show()
        }
    }

    /** Adds an .srt, .vtt, .ass or .ssa file as a subtitle track of the current video and turns it on. */
    private fun addSubtitle(uri: Uri) {
        val name = MediaItems.displayName(this, uri).orEmpty()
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
        val title = MediaItems.displayName(this, uri)?.substringBeforeLast('.') ?: "video"
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { FrameCapture.save(this@PlayerActivity, uri, positionUs, title) }
            Toast.makeText(
                this@PlayerActivity,
                if (saved) R.string.player_screenshot_saved else R.string.player_screenshot_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun applyWindow(fullScreen: Boolean, keepOn: Boolean) {
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        if (fullScreen) {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
        if (keepOn) {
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
        /** Sent by the file lists (feature-files): open in the trim editor. */
        private const val EXTRA_TRIM = "com.mrfilefixit.extra.TRIM"
        private const val KEY_TRIM = "trim"
        private const val US_PER_MS = 1000L

        /** Any file: subtitle files often come with no or a wrong MIME type, so the extension decides. */
        private val SUBTITLE_TYPES = arrayOf("*/*")
        private const val MIN_BRIGHTNESS = 0.01f
        private const val KEY_ORIENTATION = "orientation"
        private const val DEFAULT_BRIGHTNESS = 0.5f
        private const val MAX_SYSTEM_BRIGHTNESS = 255f
    }
}
