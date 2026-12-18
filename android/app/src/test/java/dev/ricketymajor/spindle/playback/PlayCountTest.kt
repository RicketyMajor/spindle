package dev.ricketymajor.spindle.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayCountTest {
    private var t = 0L
    private val c = PlayCount { t }

    @Test
    fun moreThanHalfCountsOnce() {
        c.start(10_000, playing = true)
        t = 5_000
        assertFalse(c.check())
        t = 5_001
        assertTrue(c.check())
        assertFalse(c.check())
    }

    @Test
    fun fourMinutesOfALongTrackCount() {
        c.start(20 * 60_000L, playing = true)
        t = 240_000
        assertFalse(c.check())
        t = 240_001
        assertTrue(c.check())
    }

    @Test
    fun pausesAddNothing() {
        c.start(10_000, playing = true)
        t = 3_000
        c.playing(false)
        t = 60_000
        assertFalse(c.check())
        c.playing(true)
        t = 62_001
        assertTrue(c.check())
    }

    @Test
    fun seeksAddNothing() { // time sounding, not position: PlayCount is never told about seeks
        c.start(10_000, playing = true)
        t = 1_000
        assertFalse(c.check())
        assertEquals(4_001L, c.remaining())
    }

    @Test
    fun eachLoopOfUnaPistaCounts() {
        c.start(4_000, playing = true)
        t = 2_001
        assertTrue(c.check())
        c.start(4_000, playing = true)
        t = 4_002
        assertTrue(c.check())
    }

    @Test
    fun aFiveSecondTrack() {
        c.start(5_000, playing = true)
        t = 2_501
        assertTrue(c.check())
    }

    @Test
    fun noIndexDurationUsesThePlayers() {
        c.start(0, playing = true)
        t = 3_000
        assertFalse(c.check()) // only the 4-minute rule without a duration
        c.knownDuration(5_000)
        assertTrue(c.check())
    }

    @Test
    fun remainingIsNullWhenPausedOrCounted() {
        c.start(10_000, playing = false)
        assertNull(c.remaining())
        c.playing(true)
        assertEquals(5_001L, c.remaining())
        t = 6_000
        c.check()
        assertNull(c.remaining())
    }
}
