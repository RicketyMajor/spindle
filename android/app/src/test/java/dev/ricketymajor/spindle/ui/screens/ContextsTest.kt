package dev.ricketymajor.spindle.ui.screens

import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.track
import dev.ricketymajor.spindle.playback.PlayContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextsTest {
    private val s1 = "/l/e/2019 - Señales/1.flac"
    private val s2 = "/l/e/2019 - Señales/2.flac"
    private val r1 = "/l/e/2021 - Ruido/1.flac"
    private val g1 = "/l/c/2018 - Hielo/1.flac"
    private val c = Catalog(listOf(
        track(s1, "Primera", albumArtist = "Ensayo", album = "Señales", year = 2019, trackNo = 1, genres = "rock"),
        track(s2, "Estática", albumArtist = "Ensayo", album = "Señales", year = 2019, trackNo = 2, genres = "rock"),
        track(r1, "Frecuencia", albumArtist = "Ensayo", album = "Ruido", year = 2021, trackNo = 1, genres = "rock;electrónica"),
        track(g1, "Glaciar", albumArtist = "Coro", album = "Hielo", year = 2018, trackNo = 1, genres = "clásica"),
    ))

    @Test
    fun anAlbumPlaysItsTracksAndAFilterNarrowsThem() { // answer 8
        assertEquals(PlayContext("del álbum", listOf(s1, s2)), Screen.AlbumView("/l/e/2019 - Señales").playContext(c, ""))
        assertEquals(listOf(s2), Screen.AlbumView("/l/e/2019 - Señales").playContext(c, "est")?.paths)
    }

    @Test
    fun theRandomAlbumIgnoresTheFilterLikeItsRows() = // its rows show every track: a tap must play the one it shows
        assertEquals(listOf(s1, s2), Screen.RandomAlbum("/l/e/2019 - Señales").playContext(c, "est")?.paths)

    @Test
    fun anArtistPlaysItsAlbumsByYear() =
        assertEquals(PlayContext("de ensayo", listOf(s1, s2, r1)), Screen.ArtistAlbums("Ensayo").playContext(c, ""))

    @Test
    fun aGenrePlaysItsArtistsAlbums() =
        assertEquals(PlayContext("de rock", listOf(s1, s2, r1)), Screen.GenreArtists("rock").playContext(c, ""))

    @Test
    fun aListPlaysItsTracksInFileOrderOnceEachAndFilters() {
        val list = dev.ricketymajor.spindle.userdata.Playlist("x", listOf(g1, null, s2, "/l/no/esta.opus", g1, s1))
        assertEquals(PlayContext("de la lista", listOf(g1, s2, s1)), Screen.ListView("x").playContext(c, "", list))
        assertEquals(listOf(s2), Screen.ListView("x").playContext(c, "est", list)?.paths)
        assertNull(Screen.ListView("x").playContext(c, "", null)) // still loading
        assertEquals(2, list.missing(c))
    }

    @Test
    fun songsAndTheRootSearch() { // S5
        assertEquals(PlayContext("de canciones", listOf(s2, r1, g1, s1)), Screen.Songs.playContext(c, ""))
        assertEquals(PlayContext("de la búsqueda", listOf(g1)), Screen.Root.playContext(c, "gla"))
        assertNull(Screen.Root.playContext(c, ""))
        assertNull(Screen.Albums.playContext(c, ""))
    }
}
