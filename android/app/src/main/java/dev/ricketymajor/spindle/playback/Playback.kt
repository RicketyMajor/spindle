package dev.ricketymajor.spindle.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

private const val TAG = "SpindlePlay"

/** What the UI draws: the bottom line, sonando, the queue. While [playing], the position runs on from [at] (elapsedRealtime). */
data class NowPlaying(
    val path: String,
    val track: Track?,
    val playing: Boolean,
    val positionMs: Long,
    val at: Long,
    val durationMs: Long,
    val shuffle: Boolean,
    val repeat: Repeat,
    val despues: String,
    val afterQueue: String,
    val queued: List<String>,
    val error: String?,
)

val Repeat.mode: Int
    get() = when (this) {
        Repeat.OFF -> Player.REPEAT_MODE_OFF
        Repeat.ALL -> Player.REPEAT_MODE_ALL
        Repeat.ONE -> Player.REPEAT_MODE_ONE
    }

fun repeatOf(mode: Int): Repeat = Repeat.entries.first { it.mode == mode }

/**
 * The only way in to playback and the only source of truth for ExoPlayer's list (design F2 § Arquitectura, ADR-008).
 * The UI calls it; the service lends it the player ([attach]) and asks it what to resume ([resumption]). Main thread.
 */
class Playback(private val context: Context, private val catalog: StateFlow<Catalog?>) {
    private val queue = Queue()
    private var player: Player? = null
    private var stopService: (() -> Unit)? = null
    private var controller: ListenableFuture<MediaController>? = null
    private var whenAttached: ((Player) -> Unit)? = null
    private var error: String? = null

    private val state = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = state

    fun play(ctx: PlayContext, from: Int, shuffle: Boolean?) {
        if (ctx.paths.isEmpty()) return
        error = null
        val changes = queue.play(ctx, from, shuffle)
        withPlayer(loadFirst = false) { p ->
            apply(p, changes)
            p.repeatMode = queue.repeat.mode
            p.prepare()
            p.play()
        }
        publish()
    }

    fun toggle() = withPlayer { p ->
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.playWhenReady = !p.playWhenReady
    }

    fun next() = withPlayer { it.seekToNext() }

    fun previous() = withPlayer { it.seekToPrevious() } // ExoPlayer's rule: after 3 s, back to the start of the track

    fun seek(positionMs: Long) = withPlayer { it.seekTo(positionMs) }

    fun setShuffle(on: Boolean) {
        val changes = queue.setShuffle(on)
        player?.takeIf { it.mediaItemCount > 0 }?.let { apply(it, changes) }
        publish()
    }

    fun cycleRepeat() {
        queue.cycleRepeat()
        player?.repeatMode = queue.repeat.mode
        publish()
    }

    /** The service created its player (first play, or Media3 restarting it for a resumption). */
    fun attach(p: Player, stop: () -> Unit) {
        player = p
        stopService = stop
        p.addListener(listener)
        p.shuffleModeEnabled = false
        p.repeatMode = queue.repeat.mode
        whenAttached?.let { action ->
            whenAttached = null
            action(p)
        }
        publish()
    }

    fun detach() {
        player?.removeListener(listener)
        player = null
        stopService = null
        whenAttached = null
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        publish()
    }

    /** Media3 asks what to resume when a controller plays with no item (Bluetooth, the system card): the model in memory. */
    fun resumption(isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        if (queue.isEmpty) result.setException(UnsupportedOperationException("nada que retomar"))
        else result.set(toResume(isForPlayback, positionMs = 0))
        return result
    }

    private fun toResume(forPlayback: Boolean, positionMs: Long) =
        if (forPlayback) MediaSession.MediaItemsWithStartPosition(queue.paths.map(::mediaItem), queue.index, positionMs)
        else MediaSession.MediaItemsWithStartPosition(listOf(mediaItem(queue.current!!.path)), 0, positionMs)

    /**
     * Runs [action] on the player. The first command starts the service (S9: never before), and a player without items
     * gets the model's list first, paused ([loadFirst]; `play` brings its own list).
     */
    private fun withPlayer(loadFirst: Boolean = true, action: (Player) -> Unit) {
        if (queue.isEmpty) return
        val p = player
        if (p == null) {
            whenAttached = { fresh ->
                if (loadFirst) load(fresh)
                action(fresh)
            }
            connect()
            return
        }
        if (loadFirst && p.mediaItemCount == 0) load(p)
        action(p)
    }

    /** Binding a controller creates the service (design § El servicio); commands then go to the player directly. */
    private fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controller = MediaController.Builder(context, token).buildAsync()
    }

    /** The model's list in one call, paused: the intent is decided before loading (f2-skills-media3 §1.4). */
    private fun load(p: Player, positionMs: Long = 0) {
        p.playWhenReady = false
        p.setMediaItems(queue.paths.map(::mediaItem), queue.index, positionMs)
        p.repeatMode = queue.repeat.mode
        p.prepare()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                val to = p.currentMediaItemIndex
                val forward = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || to == (queue.index + 1) % p.mediaItemCount
                apply(p, queue.advanced(to, forward))
            } // REPEAT: same track again; PLAYLIST_CHANGED: our own Load/Remove, the model already knows
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = publish()

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = publish()

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            if (playbackState == Player.STATE_ENDED) {
                val changes = queue.onEnded()
                if (queue.isEmpty) stopAll() else apply(p, changes)
            }
            publish()
        }

        override fun onPlayerError(e: PlaybackException) {
            val p = player ?: return
            Log.w(TAG, "player error ${e.errorCodeName}") // never titles or paths
            error = "no se pudo reproducir: " + queue.current?.let { title(it.path) }.orEmpty()
            val play = p.playWhenReady
            apply(p, queue.dropCurrent())
            if (queue.isEmpty) {
                stopAll()
            } else {
                p.prepare()
                p.playWhenReady = play
            }
            publish()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (!shuffleModeEnabled) return
            player?.shuffleModeEnabled = false // an outside control: the model shuffles instead (ADR-008)
            setShuffle(true)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            if (repeatMode == queue.repeat.mode) return
            queue.setRepeat(repeatOf(repeatMode))
            publish()
        }
    }

    private fun apply(p: Player, changes: List<Change>) {
        for (c in changes) when (c) {
            is Change.Load -> p.setMediaItems(c.paths.map(::mediaItem), c.index, c.positionMs)
            is Change.Insert -> p.addMediaItems(c.at, c.paths.map(::mediaItem))
            is Change.Move -> p.moveMediaItem(c.from, c.to)
            is Change.Remove -> p.removeMediaItems(c.from, c.to)
            is Change.Replace -> p.replaceMediaItems(c.from, c.to, c.paths.map(::mediaItem))
            is Change.Seek -> {
                p.playWhenReady = c.play
                p.seekTo(c.index, c.positionMs)
            }
        }
        if (changes.isNotEmpty()) verify(p)
    }

    /** The model rules (ADR-008). If ExoPlayer's list ever differs, it gets the model's list again at the same spot. */
    private fun verify(p: Player) {
        val ids = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId }
        if (ids == queue.paths) return
        Log.w(TAG, "list out of sync (${ids.size} vs ${queue.paths.size}); reloading")
        val position = p.currentPosition
        val play = p.playWhenReady
        p.setMediaItems(queue.paths.map(::mediaItem), queue.index, position)
        p.playWhenReady = play
    }

    /** The model is empty: no service and no session for Bare to see (design § El servicio). */
    private fun stopAll() {
        queue.clearAll()
        stopService?.invoke()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        publish()
    }

    private fun title(path: String) = (catalog.value?.track(path)?.title ?: File(path).nameWithoutExtension).lowercase()

    /** Title and artist are what Bare's `▶` line reads from the platform session (design § Qué ve Bare). */
    private fun mediaItem(path: String): MediaItem {
        val t = catalog.value?.track(path)
        val meta = MediaMetadata.Builder()
            .setTitle(t?.title ?: File(path).nameWithoutExtension)
            .setArtist(t?.artist)
            .setAlbumTitle(t?.album)
            .setDurationMs(t?.durationMs?.takeIf { it > 0 })
            .build()
        return MediaItem.Builder().setMediaId(path).setUri(Uri.fromFile(File(path))).setMediaMetadata(meta).build()
    }

    private fun publish() {
        val item = queue.current
        if (item == null) {
            state.value = null
            return
        }
        val p = player?.takeIf { it.mediaItemCount > 0 }
        val track = catalog.value?.track(item.path)
        state.value = NowPlaying(
            path = item.path,
            track = track,
            playing = p?.isPlaying == true,
            positionMs = p?.currentPosition ?: 0,
            at = SystemClock.elapsedRealtime(),
            durationMs = p?.duration?.takeIf { it > 0 } ?: track?.durationMs ?: 0,
            shuffle = queue.shuffle,
            repeat = queue.repeat,
            despues = queue.despues(),
            afterQueue = queue.despues(withQueue = false),
            queued = queue.pending.map { it.path },
            error = error,
        )
    }
}
