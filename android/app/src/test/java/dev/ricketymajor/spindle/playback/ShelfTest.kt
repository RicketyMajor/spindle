package dev.ricketymajor.spindle.playback

import dev.ricketymajor.spindle.library.Album
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShelfTest {
    private val albums = (1..10).map { Album("/l/$it", "t$it", "a", 2000, emptyList(), emptyList()) }

    @Test
    fun drawsUniformlyWithTheGivenRandom() =
        assertEquals(albums[Random(42).nextInt(10)], Shelf(Random(42), returned = false).draw(albums))

    @Test
    fun givingBackDisablesItUntilSomethingIsChosenByHand() {
        val s = Shelf(Random(1), returned = false)
        s.giveBack()
        assertTrue(s.returned)
        assertNull(s.draw(albums))
        s.chosenByHand()
        assertFalse(s.returned)
        assertNotNull(s.draw(albums))
    }

    @Test
    fun anEmptyLibraryDrawsNothing() = assertNull(Shelf(Random(1), returned = false).draw(emptyList()))
}
