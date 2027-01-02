package com.mrfilefixit.feature.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The player's controls outside the app: a Media3 [MediaSessionService] around the shared player. Media3 shows them
 * as the playback notification, in Quick Settings and on the lock screen (cover, title, artist or folder, seek bar,
 * previous, play / pause, next, and our stop button), runs the service in the foreground (type mediaPlayback) while
 * something plays, and lets it go when playback pauses. It lives as long as [PlayerHolder] has a player.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {
    @Inject
    lateinit var holder: PlayerHolder

    private var session: MediaSession? = null
    private val takeDown = {
        session?.let {
            removeSession(it)
            it.release()
        }
        session = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        NotificationManagerCompat.from(this).cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        stopSelf()
    }

    override fun onCreate() {
        super.onCreate()
        holder.onRelease = takeDown
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Nothing to bring back if Android stops the app: the files came with one-off read grants.
        return START_NOT_STICKY
    }

    /** One session, on the player that exists now; none when nothing is loaded (a headset button then does nothing). */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        session?.let { return it }
        val player = holder.current ?: return null
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName(getString(R.string.player_stop))
            .setSessionCommand(STOP)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        return MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setBitmapLoader(ArtworkLoader(this))
            .setMediaButtonPreferences(listOf(stop))
            .setCallback(StopCallback())
            .build()
            .also { session = it }
    }

    private inner class StopCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(STOP).build(),
            )
            .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            // After this call returns, so the session is not torn down while it is still answering.
            if (customCommand == STOP) ContextCompat.getMainExecutor(this@PlaybackService).execute(holder::release)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    /** Swiping the app away ends a paused or finished session; music that is playing keeps going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = holder.current
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) holder.release()
    }

    override fun onDestroy() {
        if (holder.onRelease === takeDown) holder.onRelease = null
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private val STOP = SessionCommand("com.mrfilefixit.player.STOP", Bundle.EMPTY)

        /**
         * Hands [files] from another app to the service, which then holds their one-off read grants for as long as it
         * runs. Without this the grant ends with the player screen, and seeking or repeating later would fail.
         */
        fun keepAccess(context: Context, files: Intent) {
            val keep = Intent(context, PlaybackService::class.java)
                .setData(files.data)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            keep.clipData = files.clipData
            // Refused when the sender gave no grant to pass on: the file then plays for as long as it stays open.
            runCatching { context.startService(keep) }
        }
    }
}
