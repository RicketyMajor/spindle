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
}
