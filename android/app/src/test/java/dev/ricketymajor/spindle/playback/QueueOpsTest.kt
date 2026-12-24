package dev.ricketymajor.spindle.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class QueueOpsTest {
    private val album = PlayContext("del álbum", listOf("a", "b", "c", "d", "e"))
    private fun q(from: Int = 0) = Queue(Random(1)).apply { play(album, from) }

    @Test
    fun playNextKeepsTheOrderTheyWereAddedInBeforeAddToEnd() { // answer 4
        val q = q()
        assertEquals(listOf(Change.Insert(1, listOf("x"))), q.addToEnd(listOf("x")))
        assertEquals(listOf(Change.Insert(1, listOf("A"))), q.playNext(listOf("A")))
        assertEquals(listOf(Change.Insert(2, listOf("B"))), q.playNext(listOf("B")))
        assertEquals(listOf("a", "A", "B", "x", "b", "c", "d", "e"), q.paths)
        assertEquals("después: cola 3 · 4 pistas del álbum", q.despues())
        assertEquals("después: 4 pistas del álbum", q.despues(withQueue = false))
    }

    @Test
    fun aQueuedTrackLeavesWhenPlaybackMovesOnFromIt() { // S2
        val q = q()
        q.playNext(listOf("A"))
        q.advanced(1, forward = true)
        assertEquals(listOf(Change.Remove(1, 2)), q.advanced(2, forward = true))
        assertEquals(album.paths, q.paths)
        assertEquals(1, q.index)
    }

    @Test
    fun antFromAQueuedTrackKeepsItFirstInTheQueue() { // S2
        val q = q(1)
        q.playNext(listOf("A"))
        q.advanced(2, forward = true)
        assertEquals(emptyList<Change>(), q.advanced(1, forward = false))
        assertEquals(listOf("A"), q.pending.map { it.path })
    }

    @Test
    fun antFromAContextTrackTakesTheQueueAlong() {
        val q = q(2)
        q.playNext(listOf("A")) // a b c [A] d e
        assertEquals(listOf(Change.Move(2, 3)), q.advanced(1, forward = false))
        assertEquals(listOf("a", "b", "A", "c", "d", "e"), q.paths)
        assertEquals(listOf("A"), q.pending.map { it.path })
    }

    @Test
    fun antWrappingToTheLastTrackTakesTheQueueAlong() { // repeat todo: [ant] on the first track goes to the last one
        val q = q(0)
        q.cycleRepeat()
        q.addToEnd(listOf("x", "y")) // a [x y] b c d e
        val forward = q.movedForward(6, auto = false)
        assertEquals(listOf(Change.Move(1, 6), Change.Move(1, 6)), q.advanced(6, forward))
        assertEquals(listOf("a", "b", "c", "d", "e", "x", "y"), q.paths)
        assertEquals(4, q.index)
        assertEquals(listOf("x", "y"), q.pending.map { it.path })
    }

    @Test
    fun repeatAllLoopsOnlyTheContext() { // SPEC 5.5
        val q = q(4)
        q.cycleRepeat()
        q.addToEnd(listOf("x"))
        q.advanced(5, forward = true)
        assertEquals(listOf(Change.Remove(5, 6)), q.advanced(0, forward = true))
        assertEquals(album.paths, q.paths)
        assertEquals(0, q.index)
    }

    @Test
    fun theEndRemovesAQueuedLastTrack() { // S2 + decision 10
        val q = q(4)
        q.addToEnd(listOf("x"))
        q.advanced(5, forward = true)
        assertEquals(listOf(Change.Remove(5, 6), Change.Seek(4, 0, play = false)), q.onEnded())
        assertEquals(album.paths, q.paths)
    }

    @Test
    fun aNewContextKeepsTheQueue() { // S2b
        val q = q()
        q.addToEnd(listOf("x"))
        q.play(PlayContext("de b", listOf("p", "q", "r")), 1)
        assertEquals(listOf("p", "q", "x", "r"), q.paths)
        assertEquals(1, q.index)
    }

    @Test
    fun moveRemovePlayNowClear() {
        val q = q()
        q.addToEnd(listOf("x", "y", "z")) // a [x y z] b c d e
        assertEquals(listOf(Change.Move(3, 1)), q.move(2, 0))
        assertEquals(listOf("z", "x", "y"), q.pending.map { it.path })
        assertEquals(listOf(Change.Remove(2, 3)), q.remove(1)) // x
        assertEquals(listOf(Change.Move(2, 1), Change.Seek(1, 0, play = true)), q.playQueued(1)) // y now
        assertEquals(listOf("a", "y", "z", "b", "c", "d", "e"), q.paths)
        assertEquals(listOf(Change.Remove(1, 3)), q.clear())
        assertEquals(album.paths, q.paths)
    }

    @Test
    fun aTrackInBothTheQueueAndTheContextGoesByPosition() {
        val q = q()
        q.playNext(listOf("b")) // a [b] b c d e
        q.advanced(1, forward = true)
        assertEquals(listOf(Change.Remove(1, 2)), q.advanced(2, forward = true))
        assertEquals(album.paths, q.paths)
        assertEquals(Slot.CONTEXT, q.current?.slot)
    }

    @Test
    fun antInATwoEntryListKeepsTheQueuedTrack() { // S2: (1 + 1) % 2 == 0 made [ant] look like [sig]
        val q = Queue(Random(1)).apply { play(PlayContext("del álbum", listOf("a")), 0) }
        q.addToEnd(listOf("x"))
        q.advanced(1, q.movedForward(1, auto = true))
        val forward = q.movedForward(0, auto = false) // [ant] from x
        assertEquals(false, forward)
        assertEquals(emptyList<Change>(), q.advanced(0, forward))
        assertEquals(listOf("x"), q.pending.map { it.path })
    }

    @Test
    fun movedForwardKnowsTheWrapOnlyWithRepeatAll() {
        val q = q(4) // a b c d [e]
        assertEquals(false, q.movedForward(0, auto = false)) // repeat no: can't wrap
        q.cycleRepeat() // todo
        assertEquals(true, q.movedForward(0, auto = false)) // [sig] wraps
        assertEquals(false, q.movedForward(3, auto = false)) // [ant]
    }

    @Test
    fun aQueueOnNothingLoadsIt() {
        val q = Queue()
        assertEquals(listOf(Change.Load(listOf("x", "y"), 0, 0)), q.addToEnd(listOf("x", "y")))
        assertEquals("después: cola 1", q.despues())
    }
}
