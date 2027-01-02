package com.mrfilefixit.feature.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Background playback for music: a Media3 [MediaSessionService] around the shared player. Media3 shows the playback
 * notification and lock-screen controls while something plays, runs the service in the foreground (type
 * mediaPlayback) only then, and stops being foreground when playback pauses. Nothing runs when nothing plays.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject
    lateinit var holder: PlayerHolder

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, holder.player).setSessionActivity(open).build()
        holder.onNewPlayer = { player -> session?.player = player }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        // The screen may have released the player this session was built with and made a new one since.
        val current = holder.current
        if (current != null && session?.player !== current) session?.player = current
        return session
    }

    /** Swiping the app away stops a paused or finished player; music that is playing keeps going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        holder.onNewPlayer = null
        session?.release()
        session = null
        // The player screen may still be open with a paused player; it releases the player itself when it closes.
        if (holder.isCreated && !holder.player.isPlaying && !PlayerActivity.isOpen) holder.release()
        super.onDestroy()
    }
}
