package dev.ricketymajor.spindle.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueTest {
    private val album = PlayContext("del álbum", listOf("a", "b", "c", "d", "e"))

    @Test
    fun playsTheContextInOrderFromTheTappedTrack() {
        val q = Queue(Random(1))
        assertEquals(listOf(Change.Load(listOf("a", "b", "c", "d", "e"), 2, 0)), q.play(album, 2))
        assertEquals(2, q.index)
        assertEquals("c", q.current?.path)
        assertEquals(Repeat.OFF, q.repeat)
    }

    @Test
    fun shufflePutsTheTappedTrackFirstAndMixesOnlyTheContext() {
        val q = Queue(Random(1))
        q.play(album, 3, shuffle = true)
        assertEquals(0, q.index)
        assertEquals("d", q.paths.first())
        assertEquals(album.paths.sorted(), q.paths.sorted())
        assertTrue(q.shuffle)
    }

    @Test
    fun aTapKeepsTheShuffleModeAndReproducirTurnsItOff() { // S1
        val q = Queue(Random(1))
        q.play(album, 0, shuffle = true)
        q.play(album, 1)
        assertTrue(q.shuffle)
        q.play(album, 0, shuffle = false)
        assertEquals(album.paths, q.paths)
    }

    @Test
    fun despuesWithoutQueue() {
        val q = Queue(Random(1))
        q.play(album, 0)
        assertEquals("después: 4 pistas del álbum", q.despues())
        q.play(album, 3)
        assertEquals("después: 1 pista del álbum", q.despues())
        q.play(album, 4)
        assertEquals("después: nada", q.despues())
        assertEquals("después: nada", Queue().despues())
    }

    @Test
    fun shuffleMidTrackKeepsTheCurrentFirstAndMixesTheRest() { // S3
        val q = Queue(Random(7))
        q.play(album, 2)
        val changes = q.setShuffle(true)
        assertEquals(0, q.index)
        assertEquals("c", q.current?.path)
        assertEquals(album.paths.sorted(), q.paths.sorted()) // what already played is mixed too
        assertEquals(Change.Replace(0, 2, emptyList()), changes.last()) // the tail first, then the head
        assertTrue((changes.first() as Change.Replace).from >= 3)
    }

    @Test
    fun shuffleOffGoesBackToTheContextOrderFromTheCurrent() {
        val q = Queue(Random(7))
        q.play(album, 2, shuffle = true)
        q.setShuffle(false)
        assertEquals(album.paths, q.paths)
        assertEquals(2, q.index)
    }

    @Test
    fun shuffleLeavesAnUnchangedNextTrackAlone() {
        val q = Queue(Random(1))
        q.play(PlayContext("del álbum", listOf("a", "b")), 0)
        assertEquals(emptyList<Change>(), q.setShuffle(true))
        assertEquals(listOf("a", "b"), q.paths)
    }

    @Test
    fun repeatCyclesAndANewContextTurnsItOff() {
        val q = Queue()
        q.play(album, 0)
        assertEquals(Repeat.ALL, q.cycleRepeat())
        assertEquals("después: 4 pistas del álbum · y vuelve a empezar", q.despues())
        assertEquals(Repeat.ONE, q.cycleRepeat())
        assertEquals("después: repite esta pista", q.despues())
        assertEquals(Repeat.OFF, q.cycleRepeat())
        q.cycleRepeat()
        q.play(album, 1)
        assertEquals(Repeat.OFF, q.repeat)
    }

    @Test
    fun theLastTrackWithRepeatAllSaysItStartsAgain() {
        val q = Queue()
        q.play(album, 4)
        q.cycleRepeat()
        assertEquals("después: vuelve a empezar", q.despues())
    }

    @Test
    fun movingAlongOnlyMovesThePosition() {
        val q = Queue()
        q.play(album, 0)
        assertEquals(emptyList<Change>(), q.advanced(1, forward = true))
        assertEquals(1, q.index)
        assertEquals(emptyList<Change>(), q.advanced(0, forward = false))
        assertEquals(0, q.index)
    }

    @Test
    fun theEndStopsPausedOnTheLastTrackAtZero() { // SPEC 5.5, decision 10
        val q = Queue()
        q.play(album, 4)
        assertEquals(listOf(Change.Seek(4, 0, play = false)), q.onEnded())
        assertEquals(4, q.index)
        assertEquals("después: nada", q.despues())
    }

    @Test
    fun anUnplayableTrackLeavesTheList() {
        val q = Queue()
        q.play(album, 4)
        assertEquals(listOf(Change.Remove(4, 5)), q.dropCurrent())
        assertEquals(listOf("a", "b", "c", "d"), q.paths)
        assertEquals(3, q.index)
        val one = Queue()
        one.play(PlayContext("del álbum", listOf("a")), 0)
        one.dropCurrent()
        assertTrue(one.isEmpty)
    }

    @Test
    fun stateRoundTrip() {
        val q = Queue(Random(1))
        q.play(album, 2, shuffle = true)
        q.cycleRepeat()
        val r = Queue()
        r.restore(q.state())
        assertEquals(q.state(), r.state())
    }
}
