package dev.ricketymajor.spindle.playback

/**
 * Design F2 decision 3: a play counts once more than half the track, or more than 4 minutes, has actually sounded (time
 * playing, not position: seeks add nothing). Each loop of `una pista` is a new play. Driven by events plus one callback
 * at [remaining] (no polling).
 */
class PlayCount(private val clock: () -> Long) {
    private var durationMs = 0L
    private var listened = 0L
    private var since: Long? = null
    private var counted = false

    /** A new track, or a new loop. [durationMs] from the index: 0 when TagLib couldn't read it. */
    fun start(durationMs: Long, playing: Boolean) {
        this.durationMs = durationMs.coerceAtLeast(0)
        listened = 0
        counted = false
        since = if (playing) clock() else null
    }

    /** The player's duration, used only when the index has none. */
    fun knownDuration(ms: Long) {
        if (durationMs <= 0 && ms > 0) durationMs = ms
    }

    fun playing(isPlaying: Boolean) {
        val now = clock()
        since?.let { listened += now - it }
        since = if (isPlaying) now else null
    }

    /** True exactly once per play, when the rule is met. */
    fun check(): Boolean {
        if (counted || heard() <= threshold()) return false
        counted = true
        return true
    }

    /** Ms of playing left until the rule is met (when to [check] again); null when counted or not playing. */
    fun remaining(): Long? = if (counted || since == null) null else (threshold() - heard() + 1).coerceAtLeast(0)

    private fun threshold() = if (durationMs > 0) minOf(durationMs / 2, FOUR_MINUTES) else FOUR_MINUTES

    private fun heard() = listened + (since?.let { clock() - it } ?: 0)

    private companion object {
        const val FOUR_MINUTES = 240_000L
    }
}
