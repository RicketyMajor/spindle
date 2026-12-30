package dev.ricketymajor.spindle.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.ricketymajor.spindle.MainActivity
import dev.ricketymajor.spindle.SpindleApp

/**
 * ADR-008: a `MediaLibraryService` with no browse tree, only so Android's media controls can resume Spindle. It owns the
 * ExoPlayer (focus, noisy, music attributes) and the session, and lends the player to [Playback], which decides everything.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val playback get() = (application as SpindleApp).container.playback

    override fun onCreate() {
        super.onCreate()
        val music = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        val player = ExoPlayer.Builder(this, PlainMonoRenderers(this)) // mono WAVs tagged front-center play (PlainMono.kt)
            .setAudioAttributes(music, true) // ExoPlayer handles focus: calls pause, notifications duck
            .setHandleAudioBecomingNoisy(true)
            // Finding D: local files only, so no content-type guess per URI (5,000 regex checks on setMediaItems)
            .setMediaSourceFactory(ProgressiveMediaSource.Factory(DefaultDataSource.Factory(this)))
            .build()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_NOW, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val callback = object : MediaLibrarySession.Callback {
            override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean) =
                playback.resumption(isForPlayback)

            /**
             * Finding D: no controller gets the timeline. Media3 rebuilt ExoPlayer's whole list (5,000 tracks in
             * "canciones") on every timeline change, on the main thread: as the platform session's queue (Bare's `▶`
             * line, System UI, Bluetooth take their commands from the notification controller) and as unique uids for
             * Spindle's own controller, which only binds the service. Title, artist, play/pause and next/previous
             * don't need it.
             */
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val noQueue = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon().remove(Player.COMMAND_GET_TIMELINE).build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailablePlayerCommands(noQueue).build()
            }
        }
        session = MediaLibrarySession.Builder(this, player, callback).setSessionActivity(open).setBitmapLoader(NoArtwork).build()
        playback.attach(player, ::pauseAllPlayersAndStopSelf)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        playback.saveNow()
        super.onTaskRemoved(rootIntent) // Media3's rule: playing → keeps playing; otherwise stops
    }

    override fun onDestroy() {
        playback.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/** Decision 11: no cover in the notification, the lock screen or the platform session; Media3 loads artwork only here. */
@OptIn(UnstableApi::class)
object NoArtwork : BitmapLoader {
    private fun none(): ListenableFuture<Bitmap> = Futures.immediateFailedFuture(UnsupportedOperationException("sin portada"))
    override fun supportsMimeType(mimeType: String) = false
    override fun decodeBitmap(data: ByteArray) = none()
    override fun loadBitmap(uri: Uri) = none()
    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? = null
}
