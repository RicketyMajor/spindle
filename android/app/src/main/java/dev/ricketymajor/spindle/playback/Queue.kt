package dev.ricketymajor.spindle.playback

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** What the user picked, in its natural order. [label] ends the `después:` line: `del álbum`, `de radiohead`. */
data class PlayContext(val label: String, val paths: List<String>)

/** SPEC 5.5: `no` → `todo` → `una pista`. */
enum class Repeat(val label: String) {
    OFF("no"), ALL("todo"), ONE("una pista");

    fun next(): Repeat = entries[(ordinal + 1) % entries.size]
}

/** Where an entry came from: the context, or the manual queue's "a continuación" / "al final" blocks (answer 4). */
enum class Slot { CONTEXT, NEXT, END }

/** One entry of ExoPlayer's list. [ctx]: its index in the context's natural order (-1 when queued). */
@Serializable
data class Item(val path: String, val slot: Slot = Slot.CONTEXT, val ctx: Int = -1)

/** The smallest change to apply to ExoPlayer's list (ADR-008). ExoPlayer indices; ranges end before [to]. */
sealed interface Change {
    data class Load(val paths: List<String>, val index: Int, val positionMs: Long) : Change
    data class Insert(val at: Int, val paths: List<String>) : Change
    data class Move(val from: Int, val to: Int) : Change
    data class Remove(val from: Int, val to: Int) : Change
    data class Replace(val from: Int, val to: Int, val paths: List<String>) : Change
    data class Seek(val index: Int, val positionMs: Long, val play: Boolean) : Change
}

/** The model as `sonando.json` keeps it. */
@Serializable
data class QueueState(val label: String?, val items: List<Item>, val index: Int, val shuffle: Boolean, val repeat: Repeat)

/**
 * The playback model (design F2 § Arquitectura, ADR-008): exactly ExoPlayer's list, in the order it will sound, with the
 * playing entry at [index]. Layout: [context already played] [current] [pending queue: NEXT, then END] [rest of the
 * context]. Every operation returns the minimal [Change]s for ExoPlayer. Pure Kotlin; main thread only.
 */
class Queue(private val random: Random = Random.Default) {
    private val list = mutableListOf<Item>()
    val items: List<Item> get() = list
    val paths: List<String> get() = list.map { it.path }
    val isEmpty: Boolean get() = list.isEmpty()
    val current: Item? get() = list.getOrNull(index)
    var index = 0
        private set
    var label: String? = null
        private set
    var shuffle = false
        private set
    var repeat = Repeat.OFF
        private set

    /** Queued entries waiting right after the current one. */
    val pending: List<Item> get() = list.drop(index + 1).takeWhile { it.slot != Slot.CONTEXT }

    /** Plays [ctx] from its track [from]. [shuffle] null keeps the current mode (S1). Repeat goes back to `no` (SPEC 5.5). */
    fun play(ctx: PlayContext, from: Int, shuffle: Boolean? = null): List<Change> {
        if (shuffle != null) this.shuffle = shuffle
        val all = ctx.paths.mapIndexed { i, p -> Item(p, Slot.CONTEXT, i) }
        val order = if (this.shuffle) listOf(all[from]) + all.filterIndexed { i, _ -> i != from }.shuffled(random) else all
        list.clear()
        list += order
        index = if (this.shuffle) 0 else from
        label = ctx.label
        repeat = Repeat.OFF
        return listOf(Change.Load(paths, index, 0))
    }

    fun clearAll() {
        list.clear()
        index = 0
        label = null
    }

    fun state() = QueueState(label, list.toList(), index, shuffle, repeat)

    fun restore(s: QueueState) {
        list.clear()
        list += s.items
        index = s.index.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        label = s.label
        shuffle = s.shuffle
        repeat = s.repeat
    }

    /**
     * S3: on, the current context track stays first and the whole rest of the context is mixed (played tracks too); off,
     * the context's order comes back around it. The playing entry and the pending queue are never touched; the next
     * track is left alone when it doesn't change (ExoPlayer keeps it prepared, design § ADR-008).
     */
    fun setShuffle(on: Boolean): List<Change> {
        if (on == shuffle) return emptyList()
        shuffle = on
        if (list.isEmpty()) return emptyList()
        val cursor = cursor()
        val tailFrom = index + 1 + pending.size
        val others = list.filterIndexed { i, it -> it.slot == Slot.CONTEXT && i != cursor }
        val before: List<Item>
        val after: List<Item>
        if (on) {
            before = emptyList()
            after = others.shuffled(random)
        } else {
            val natural = others.sortedBy { it.ctx }
            val head = list.getOrNull(cursor)?.ctx ?: -1
            before = natural.filter { it.ctx < head }
            after = natural.filter { it.ctx > head }
        }
        val headEnd = cursor.coerceAtLeast(0) // entries before the cursor track
        val oldTail = list.subList(tailFrom, list.size).toList()
        val keep = if (after.isNotEmpty() && oldTail.firstOrNull() == after.first()) 1 else 0
        val changes = listOf(
            Change.Replace(tailFrom + keep, list.size, after.drop(keep).map { it.path }), // the tail first: the head's indices stay valid
            Change.Replace(0, headEnd, before.map { it.path }),
        ).filterNot { it.from == it.to && it.paths.isEmpty() }
        val middle = list.subList(headEnd, tailFrom).toList()
        list.clear()
        list += before + middle + after
        index += before.size - headEnd
        return changes
    }

    /** The context track the pending queue hangs from: the current one, or the one before a playing queued entry. */
    private fun cursor(): Int = (index downTo 0).firstOrNull { list[it].slot == Slot.CONTEXT } ?: -1

    fun cycleRepeat(): Repeat {
        repeat = repeat.next()
        return repeat
    }

    /** An outside control changed ExoPlayer's repeat mode: the model adopts it. */
    fun setRepeat(r: Repeat) {
        repeat = r
    }

    /** ExoPlayer moved to [to] (a natural end, `[sig]`, `[ant]`, an outside control). Returns fixes for its list. */
    fun advanced(to: Int, forward: Boolean): List<Change> {
        index = to
        return emptyList()
    }

    /** Repeat `no` and the list ran out (SPEC 5.5, decision 10): stay paused on the context's last track, at 0:00. */
    fun onEnded(): List<Change> {
        val last = list.indexOfLast { it.slot == Slot.CONTEXT }
        if (last < 0) {
            clearAll() // nothing left: Playback stops the service
            return emptyList()
        }
        index = last
        return listOf(Change.Seek(last, 0, play = false))
    }

    /** The current track can't be played: it leaves the list and ExoPlayer moves on (design § Errores). */
    fun dropCurrent(): List<Change> {
        if (list.isEmpty()) return emptyList()
        val at = index
        list.removeAt(at)
        if (list.isEmpty()) clearAll() else if (index > list.lastIndex) index = list.lastIndex
        return listOf(Change.Remove(at, at + 1))
    }

    /** `después:` in sonando, in the order things will sound (design § Sonando). [withQueue] false: the queue screen's line. */
    fun despues(withQueue: Boolean = true): String {
        if (list.isEmpty()) return "después: nada"
        if (repeat == Repeat.ONE) return "después: repite esta pista"
        val queued = pending.size
        val rest = list.size - (index + 1 + queued)
        val parts = buildList {
            if (withQueue && queued > 0) add("cola $queued")
            if (rest > 0) add((if (rest == 1) "1 pista" else "$rest pistas") + (label?.let { " $it" } ?: ""))
            if (repeat == Repeat.ALL) add(if (isEmpty()) "vuelve a empezar" else "y vuelve a empezar")
        }
        return "después: " + parts.joinToString(" · ").ifEmpty { "nada" }
    }
}
