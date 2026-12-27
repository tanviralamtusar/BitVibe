package com.bitvibe.app.player.service

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.bitvibe.app.R
import com.bitvibe.app.data.art.AlbumArtBitmapLoader
import com.bitvibe.app.domain.player.MusicController
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @Inject
    lateinit var player: ExoPlayer

    @Inject
    lateinit var musicController: MusicController

    /** Keeps the notification's shuffle and repeat buttons showing the current modes. */
    private val modeListener = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshButtons()
        override fun onRepeatModeChanged(repeatMode: Int) = refreshButtons()
    }

    override fun onCreate() {
        super.onCreate()
        mediaSession = MediaSession.Builder(this, player)
            // Per-track covers (bitvibe-art:// URIs) for the notification and lock screen.
            .setBitmapLoader(CacheBitmapLoader(AlbumArtBitmapLoader(this)))
            .setCallback(SessionCallback())
            .setCustomLayout(modeButtons())
            .build()
        player.addListener(modeListener)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // Keep playing in the background if music is on; otherwise don't linger after swipe-away.
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        player.removeListener(modeListener)
        // The player is app-wide (shared with the app's controller), so it isn't released here:
        // releasing it would leave the app without a working player until the process died. The
        // queue stays, and the app reconnects to a fresh service on its next command.
        mediaSession?.run {
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun refreshButtons() {
        mediaSession?.setCustomLayout(modeButtons())
    }

    /** Shuffle and repeat, drawn dim when off; repeat shows a "1" when repeating one song. */
    private fun modeButtons(): List<CommandButton> {
        val shuffle = player.shuffleModeEnabled
        // The app's own state, not the player's: an A-B loop runs the player in repeat-one.
        val repeat = musicController.repeatMode.value
        return listOf(
            CommandButton.Builder()
                .setDisplayName(if (shuffle) "Shuffle on" else "Shuffle off")
                .setIconResId(if (shuffle) R.drawable.ic_notif_shuffle_on else R.drawable.ic_notif_shuffle_off)
                .setSessionCommand(SessionCommand(COMMAND_SHUFFLE, Bundle.EMPTY))
                .build(),
            CommandButton.Builder()
                .setDisplayName(
                    when (repeat) {
                        Player.REPEAT_MODE_ONE -> "Repeat one"
                        Player.REPEAT_MODE_ALL -> "Repeat all"
                        else -> "Repeat off"
                    }
                )
                .setIconResId(
                    when (repeat) {
                        Player.REPEAT_MODE_ONE -> R.drawable.ic_notif_repeat_one
                        Player.REPEAT_MODE_ALL -> R.drawable.ic_notif_repeat_on
                        else -> R.drawable.ic_notif_repeat_off
                    }
                )
                .setSessionCommand(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
                .build()
        )
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(COMMAND_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.accept(
                sessionCommands,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            // Through the app's controller, so the choice is saved and an A-B loop is respected.
            when (customCommand.customAction) {
                COMMAND_SHUFFLE -> musicController.toggleShuffleMode()
                COMMAND_REPEAT -> musicController.toggleRepeatMode()
                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            refreshButtons()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private companion object {
        const val COMMAND_SHUFFLE = "com.bitvibe.app.SHUFFLE"
        const val COMMAND_REPEAT = "com.bitvibe.app.REPEAT"
    }
}
