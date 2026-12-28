package dev.ricketymajor.spindle.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
import dev.ricketymajor.spindle.userdata.PlayLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
class Playback(
    private val context: Context,
    private val catalog: StateFlow<Catalog?>,
    private val saved: Saved,
    private val scope: CoroutineScope,
    private val log: PlayLog,
) {
    private val queue = Queue()
    private var player: Player? = null
    private var stopService: (() -> Unit)? = null
    private var controller: ListenableFuture<MediaController>? = null
    private var whenAttached: ((Player) -> Unit)? = null
    private var error: String? = null
    private var restored = false
    /** The position to resume from while there's no player: read from `sonando.json`, or kept when the service went. */
    private var restoredPosition = 0L
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1) // writes in order; the last snapshot wins
    private val main = Handler(Looper.getMainLooper())
    private val count = PlayCount(SystemClock::elapsedRealtime)
    private val countCheck = Runnable { checkCount() }

    private val state = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = state

    fun play(ctx: PlayContext, from: Int, shuffle: Boolean?) {
        if (ctx.paths.isEmpty()) return
        error = null
        restoredPosition = 0 // a new context starts at 0:00, even before the service exists
        val changes = queue.play(ctx, from, shuffle)
        withPlayer(loadFirst = false) { p ->
            apply(p, changes)
            p.repeatMode = queue.repeat.mode
            p.prepare()
            p.play()
        }
        publish()
        save()
    }

    fun toggle() = withPlayer { p ->
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.playWhenReady = !p.playWhenReady
    }

    fun next() = withPlayer { it.seekToNext() }

    fun previous() = withPlayer { it.seekToPrevious() } // ExoPlayer's rule: after 3 s, back to the start of the track

    fun seek(positionMs: Long) {
        if (player != null) return withPlayer { it.seekTo(positionMs) }
        if (queue.isEmpty) return
        restoredPosition = positionMs // S9: the bar on a paused restored model doesn't start the service; play loads from here
        publish()
        save()
    }

    fun playNext(paths: List<String>) = edit { queue.playNext(paths) }
    fun addToEnd(paths: List<String>) = edit { queue.addToEnd(paths) }
    fun moveQueued(from: Int, to: Int) = edit { queue.move(from, to) }
    fun removeQueued(k: Int) = edit { queue.remove(k) }
    fun clearQueue() = edit { queue.clear() }
    fun playQueued(k: Int) = edit { queue.playQueued(k) }

    /** Queue edits go to ExoPlayer when it has the list; a paused restored model changes only (loaded at the next play). */
    private fun edit(change: () -> List<Change>) {
        val wasEmpty = queue.isEmpty
        val changes = change()
        if (wasEmpty && !queue.isEmpty) {
            error = null // as in play: the queue starts clean, at 0:00
            restoredPosition = 0
            withPlayer(loadFirst = false) { p -> // a queue on nothing plays it
                apply(p, changes)
                p.prepare()
                p.play()
            }
        } else {
            val p = player?.takeIf { it.mediaItemCount > 0 }
            if (p != null) {
                apply(p, changes)
            } else changes.filterIsInstance<Change.Seek>().lastOrNull()?.let { s ->
                // "reproducir ahora" on a restored model: load the (already edited) list, then jump
                withPlayer { it.seekTo(s.index, s.positionMs); it.playWhenReady = s.play }
            }
        }
        publish()
        save()
    }

    fun setShuffle(on: Boolean) {
        val changes = queue.setShuffle(on)
        player?.takeIf { it.mediaItemCount > 0 }?.let { apply(it, changes) }
        publish()
        save()
    }

    fun cycleRepeat() {
        queue.cycleRepeat()
        player?.repeatMode = queue.repeat.mode
        publish()
        save()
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
        main.removeCallbacks(countCheck)
        saveNow()
        player?.takeIf { it.mediaItemCount > 0 }?.let { restoredPosition = it.currentPosition } // the line and a resumption keep it
        player?.removeListener(listener)
        player = null
        stopService = null
        whenAttached = null
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        publish()
    }

    /** Media3 asks what to resume when a controller plays with no item (Bluetooth, the system card): the model, one source of truth. */
    fun resumption(isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch(Dispatchers.Main) { // with Spindle closed the model isn't loaded yet: wait for the catalog and the file
            restore()
            if (queue.isEmpty) result.setException(UnsupportedOperationException("nada que retomar"))
            else result.set(toResume(isForPlayback, restoredPosition))
        }
        return result
    }

    /** S9: at app open (and before a resumption) the model comes back paused, without starting the service. */
    suspend fun restore() {
        if (restored) return
        val c = catalog.filterNotNull().first()
        val s = withContext(Dispatchers.IO) { saved.read { c.track(it) != null } }
        withContext(Dispatchers.Main) {
            if (restored) return@withContext
            restored = true
            if (s != null && queue.isEmpty) {
                queue.restore(s.queue)
                restoredPosition = s.positionMs
                // A cold Bluetooth resumption attached the player before this ran: Media3 sets the items, not the mode.
                player?.repeatMode = queue.repeat.mode
            }
            publish()
        }
    }

    /** onTaskRemoved and onDestroy: an asynchronous write gets lost there (f2-skills-media3 §1.3). */
    fun saveNow() = save(blocking = true)

    /** Snapshot on the main thread, write off it. Never before [restore] read the file: it would overwrite it. */
    private fun save(blocking: Boolean = false) {
        if (!restored) return
        val position = player?.takeIf { it.mediaItemCount > 0 }?.currentPosition ?: restoredPosition
        val s = queue.state().takeIf { it.items.isNotEmpty() }?.let { SavedPlayback(queue = it, positionMs = position) }
        if (blocking) runBlocking(writer) { saved.write(s) } else scope.launch(writer) { saved.write(s) }
    }

    /** A new track or loop starts counting; the previous one was already checked. */
    private fun startCount() {
        val p = player ?: return
        count.start(queue.current?.let { catalog.value?.track(it.path)?.durationMs } ?: 0, p.isPlaying)
        count.knownDuration(p.duration) // gapless: no new STATE_READY after an automatic transition
        scheduleCount()
    }

    private fun checkCount() {
        if (count.check()) {
            val key = queue.current?.let { catalog.value?.track(it.path)?.key }
            if (key != null) scope.launch(writer) { log.add(key) }
            save() // the position too: a kill after this resumes from here (design § Conteo)
        }
        scheduleCount()
    }

    /** One callback at the threshold, if the track keeps playing; cancelled by any event. Not polling. */
    private fun scheduleCount() {
        main.removeCallbacks(countCheck)
        count.remaining()?.let { main.postDelayed(countCheck, it) }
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
    private fun load(p: Player, positionMs: Long = restoredPosition) {
        p.playWhenReady = false
        p.setMediaItems(queue.paths.map(::mediaItem), queue.index, positionMs)
        p.repeatMode = queue.repeat.mode
        p.prepare()
        restoredPosition = 0
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                val to = p.currentMediaItemIndex
                apply(p, queue.advanced(to, queue.movedForward(to, auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)))
            } // REPEAT: same track again; PLAYLIST_CHANGED: our own Load/Remove, the model already knows
            // Every reason starts a count (REPEAT is a new loop). No check here: queue.current is already the new track,
            // and the threshold callback (<= 50 %) always fires before a natural end.
            startCount()
            publish()
            save()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            count.playing(isPlaying)
            checkCount()
            publish()
            if (!isPlaying) save() // a pause
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            publish()
            // In pause the bar is the only thing that moves the position: keep it for a cold resume (user, 2026-11-14).
            if (reason == Player.DISCONTINUITY_REASON_SEEK && player?.playWhenReady == false) save()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            if (playbackState == Player.STATE_READY) {
                count.knownDuration(p.duration) // only when the index had none (C.TIME_UNSET is negative: ignored)
                scheduleCount()
            }
            if (playbackState == Player.STATE_ENDED) {
                val changes = queue.onEnded()
                if (queue.isEmpty) stopAll() else apply(p, changes)
            }
            publish()
            if (playbackState == Player.STATE_ENDED) save()
        }

        override fun onPlayerError(e: PlaybackException) {
            val p = player ?: return
            Log.w(TAG, "player error ${e.errorCodeName}") // never titles or paths
            error = "no se pudo reproducir: " + queue.current?.let { title(it.path) }.orEmpty()
            apply(p, queue.dropCurrent(p.playWhenReady)) // its Seek puts ExoPlayer where the model says, play or pause
            if (queue.isEmpty) stopAll() else p.prepare()
            publish()
            save()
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
            save()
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
        if (changes.isNotEmpty()) verify(p, changes)
    }

    /**
     * The model rules (ADR-008). If ExoPlayer's list ever differs, it gets the model's list again at the same spot; if
     * only its position differs, it goes to the model's track (the count and sonando follow the model). Finding D: it
     * reads the size and only the positions [changes] touched, plus now and next (`Queue.touched`).
     */
    private fun verify(p: Player, changes: List<Change>) {
        val items = queue.items
        val inSync = p.mediaItemCount == items.size && queue.touched(changes).all { p.getMediaItemAt(it).mediaId == items[it].path }
        if (!inSync) {
            Log.w(TAG, "list out of sync (${p.mediaItemCount} vs ${items.size}); reloading")
            val position = p.currentPosition
            val play = p.playWhenReady
            p.setMediaItems(queue.paths.map(::mediaItem), queue.index, position)
            p.playWhenReady = play
        } else if (!queue.isEmpty && p.currentMediaItemIndex != queue.index) {
            Log.w(TAG, "track out of sync (${p.currentMediaItemIndex} vs ${queue.index}); seeking")
            p.seekTo(queue.index, 0)
        }
    }

    /** The model is empty: no service and no session for Bare to see (design § El servicio). */
    private fun stopAll() {
        queue.clearAll()
        stopService?.invoke()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        publish()
        save() // the model is empty: deletes the file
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
            positionMs = p?.currentPosition ?: restoredPosition,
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
