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
        val at = if (this.shuffle) 0 else from
        val kept = pending // S2b: the manual queue survives a new context
        list.clear()
        list += order.take(at + 1) + kept + order.drop(at + 1)
        index = at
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

    /**
     * Which way a `[sig]`/`[ant]` move to [to] went (a SEEK transition doesn't say). With two entries and repeat `todo`
     * both land on the other one: assume `[ant]`, so S2 never deletes a queued track by accident.
     */
    fun movedForward(to: Int, auto: Boolean): Boolean = auto ||
        !(list.size == 2 && repeat == Repeat.ALL) && (to == index + 1 || repeat == Repeat.ALL && to == 0 && index == list.lastIndex)

    /** ExoPlayer moved to [to] (a natural end, `[sig]`, `[ant]`, an outside control). Returns fixes for its list. */
    fun advanced(to: Int, forward: Boolean): List<Change> {
        val from = index
        val left = list.getOrNull(from)
        if (forward && to != from && left != null && left.slot != Slot.CONTEXT) {
            list.removeAt(from) // S2: a queued track leaves once playback moves on from it
            index = if (to > from) to - 1 else to
            return listOf(Change.Remove(from, from + 1))
        }
        index = to
        val wrapped = repeat == Repeat.ALL && from == 0 && to == list.lastIndex // [ant] on the first track, repeat todo
        if (!forward && (to == from - 1 || wrapped) && left?.slot == Slot.CONTEXT && list[to].slot == Slot.CONTEXT) {
            // [ant] from a context track: the pending queue follows the new current one (layout invariant)
            val queued = list.drop(from + 1).takeWhile { it.slot != Slot.CONTEXT }.size
            if (queued > 0 && to < from) {
                list.add(from + queued, list.removeAt(from))
                return listOf(Change.Move(from, from + queued))
            }
            if (queued > 0) { // wrapped: the block goes to the end, after the new current one
                list.addAll(List(queued) { list.removeAt(from + 1) })
                index = to - queued
                return List(queued) { Change.Move(from + 1, to) }
            }
        }
        return emptyList()
    }

    /** Repeat `no` and the list ran out (SPEC 5.5, decision 10): stay paused on the context's last track, at 0:00. */
    fun onEnded(): List<Change> {
        val changes = mutableListOf<Change>()
        if (current != null && current?.slot != Slot.CONTEXT) { // S2: the queued last track leaves too
            list.removeAt(index)
            changes += Change.Remove(index, index + 1)
        }
        val last = list.indexOfLast { it.slot == Slot.CONTEXT }
        if (last < 0) {
            clearAll() // nothing left: Playback stops the service
            return changes
        }
        index = last
        return changes + Change.Seek(last, 0, play = false)
    }

    /** "reproducir a continuación": after the current track and the earlier ones, before the "al final" block (answer 4). */
    fun playNext(paths: List<String>): List<Change> = insert(index + 1 + pending.count { it.slot == Slot.NEXT }, paths, Slot.NEXT)

    /** "agregar al final de la cola": after the whole pending queue, before the rest of the context. */
    fun addToEnd(paths: List<String>): List<Change> = insert(index + 1 + pending.size, paths, Slot.END)

    private fun insert(at: Int, paths: List<String>, slot: Slot): List<Change> {
        if (paths.isEmpty()) return emptyList()
        if (list.isEmpty()) { // a queue on nothing: it becomes the list
            list += paths.map { Item(it, slot) }
            index = 0
            return listOf(Change.Load(this.paths, 0, 0))
        }
        list.addAll(at, paths.map { Item(it, slot) })
        return listOf(Change.Insert(at, paths))
    }

    /** Drag in the queue screen, pending positions. A moved entry joins the block it lands in (NEXT stays first). */
    fun move(from: Int, to: Int): List<Change> {
        val p = pending
        if (from == to || from !in p.indices || to !in p.indices) return emptyList()
        val base = index + 1
        val item = list.removeAt(base + from)
        val nexts = list.subList(base, base + p.size - 1).count { it.slot == Slot.NEXT }
        val slot = when {
            to < nexts -> Slot.NEXT
            to > nexts -> Slot.END
            else -> item.slot
        }
        list.add(base + to, item.copy(slot = slot))
        return listOf(Change.Move(base + from, base + to))
    }

    fun remove(k: Int): List<Change> {
        if (k !in pending.indices) return emptyList()
        val at = index + 1 + k
        list.removeAt(at)
        return listOf(Change.Remove(at, at + 1))
    }

    /** `[vaciar]`: the pending queue goes; the playing track stays. */
    fun clear(): List<Change> {
        val n = pending.size
        if (n == 0) return emptyList()
        val at = index + 1
        list.subList(at, at + n).clear()
        return listOf(Change.Remove(at, at + n))
    }

    /** "reproducir ahora": the entry moves right after the current one and ExoPlayer jumps to it (S2 applies on the jump). */
    fun playQueued(k: Int): List<Change> {
        if (k !in pending.indices) return emptyList()
        val at = index + 1 + k
        list.add(index + 1, list.removeAt(at))
        return listOfNotNull(Change.Move(at, index + 1).takeIf { k > 0 }, Change.Seek(index + 1, 0, play = true))
    }

    /**
     * The current track can't be played: it leaves the list and the next one plays (design § Errores). The model says
     * where ExoPlayer goes: past the last track it would jump to the first one (and with repeat `una pista`, always).
     * Repeat `todo` wraps around; otherwise the last track stops like the end ([onEnded], decision 10).
     */
    fun dropCurrent(playing: Boolean): List<Change> {
        if (list.isEmpty()) return emptyList()
        val at = index
        list.removeAt(at)
        if (list.isEmpty()) {
            clearAll()
            return listOf(Change.Remove(at, at + 1))
        }
        var play = playing
        if (at > list.lastIndex) {
            if (repeat == Repeat.ALL) index = 0 else {
                index = list.indexOfLast { it.slot == Slot.CONTEXT }.takeIf { it >= 0 } ?: list.lastIndex
                play = false
            }
        }
        return listOf(Change.Remove(at, at + 1), Change.Seek(index, 0, play))
    }

    /**
     * The positions [Playback]'s check compares with ExoPlayer after [changes] (finding D): what they wrote, plus what
     * sounds now and next; never the whole list (5,000 tracks). ponytail: later changes in one batch may shift earlier
     * spans; each position is still compared in the final state of both lists, and the size check catches the rest.
     */
    fun touched(changes: List<Change>): List<Int> = buildSet {
        for (c in changes) when (c) {
            is Change.Insert -> addAll(c.at until c.at + c.paths.size)
            is Change.Replace -> addAll(c.from until c.from + c.paths.size)
            is Change.Move -> addAll(minOf(c.from, c.to)..maxOf(c.from, c.to))
            is Change.Remove -> add(c.from)
            is Change.Load, is Change.Seek -> Unit // a load is the model's own list, set in one call
        }
        add(index)
        add(index + 1)
    }.filter { it in list.indices }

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
