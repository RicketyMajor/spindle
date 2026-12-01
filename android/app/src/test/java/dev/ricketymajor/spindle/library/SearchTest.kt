package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    @Test
    fun prefixOfAnyWordWithoutAccents() {
        val key = searchKey("In Rainbows")
        assertTrue(matcher("rain")!!(key))
        assertTrue(matcher("in rai")!!(key))
        assertTrue(matcher("RAÍN")!!(key))
        assertFalse(matcher("bows")!!(key)) // not a word start (decision 8)
        assertTrue(matcher("sen")!!(searchKey("Señales")))
        assertTrue(matcher("arp")!!(searchKey("Weird Fishes/Arpeggi")))
        assertNull(matcher("  "))
    }

    @Test
    fun filterWordsKeepsMatchesOrAll() {
        val names = listOf("Radiohead", "Ruido Blanco", "Coro Austral")
        assertEquals(listOf("Ruido Blanco"), names.filterWords("bla", ::searchKey, { it }))
        assertEquals(names, names.filterWords("", ::searchKey, { it }))
    }

    @Test
    fun threePerGroupWithTotals() {
        val c = Catalog((1..5).map { track("/l/a/b/$it.flac", "Señal $it", albumArtist = "Ensayo", album = "Señales") })
        val f = search(c, "se")
        assertEquals(listOf("Señal 1", "Señal 2", "Señal 3"), f.songs.top.map { it.title })
        assertEquals(5, f.songs.total)
        assertEquals(1, f.albums.total)
        assertEquals(0, f.artists.total)
    }

    @Test
    fun songsAlsoMatchByTrackArtist() {
        val c = Catalog(listOf(track("/l/v/c/1.flac", "Glaciar", albumArtist = VARIOUS_ARTISTS, artist = "Coro Austral")))
        assertEquals(1, search(c, "coro").songs.total)
        assertEquals(0, search(c, "coro").artists.total) // only album artists are artists (decision 3)
        assertTrue(search(c, " ").isEmpty)
    }
}
