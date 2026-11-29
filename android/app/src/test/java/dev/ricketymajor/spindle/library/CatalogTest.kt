package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogTest {
    @Test
    fun sortsTheChileanWay() {
        val titles = listOf("oasis", "ña", "nz", "Álbum", "abba", "2001", "the beatles")
        val c = Catalog(titles.mapIndexed { i, t -> track("/l/a/$i.flac", t) })
        // accents and case ignored, ñ after n, digits first, articles kept (decision 7)
        assertEquals(listOf("2001", "abba", "Álbum", "nz", "ña", "oasis", "the beatles"), c.songs.map { it.title })
    }

    @Test
    fun albumsAreFoldersWithOrderedTracks() {
        val c = Catalog(listOf(
            track("/l/x/2018 - Hielo/2-1.flac", "c", album = "Hielo", trackNo = 1, discNo = 2),
            track("/l/x/2018 - Hielo/1-2.flac", "b", album = "Hielo", trackNo = 2),
            track("/l/x/2018 - Hielo/1-1.flac", "a", album = "Hielo", trackNo = 1),
            track("/l/x/2011 - Hielo/1.flac", "d", album = "Hielo"),
        ))
        assertEquals(2, c.albums.size) // same tags, two folders (decision 2)
        assertEquals(listOf("a", "b", "c"), c.album("/l/x/2018 - Hielo")!!.tracks.map { it.title })
    }

    @Test
    fun artistsAreAlbumArtistsOnly() {
        val c = Catalog(listOf(
            track("/l/e/s/1.flac", "s", albumArtist = "Ensayo Uno"),
            track("/l/e/r/1.flac", "r", albumArtist = "ensayo uno"),
            track("/l/v/c/1.flac", "t", albumArtist = VARIOUS_ARTISTS, artist = "Banda Uno"),
        ))
        assertEquals(listOf("Ensayo Uno", VARIOUS_ARTISTS), c.artists) // "Banda Uno" only via search (decision 3)
    }

    @Test
    fun anArtistsAlbumsGoByYear() {
        val c = Catalog(listOf(
            track("/l/a/x/1.flac", "1", album = "Sin año", year = null),
            track("/l/a/y/1.flac", "2", album = "Ruido", year = 2021),
            track("/l/a/z/1.flac", "3", album = "Señales", year = 2019),
        ))
        assertEquals(listOf("Señales", "Ruido", "Sin año"), c.albumsOf("a").map { it.title })
    }

    @Test
    fun genresCrossArtistsAndAlbums() {
        val c = Catalog(listOf(
            track("/l/a/x/1.flac", "1", albumArtist = "Ensayo", album = "Ruido", genres = "rock;electrónica"),
            track("/l/b/y/1.flac", "2", albumArtist = "Coro", album = "Hielo", genres = "clásica"),
        ))
        assertEquals(listOf("clásica", "electrónica", "rock"), c.genres)
        assertEquals(listOf("Ensayo"), c.artistsOf("electrónica"))
        assertEquals(listOf("Ruido"), c.albumsOf("Ensayo", "rock").map { it.title })
        assertEquals(emptyList<Album>(), c.albumsOf("Coro", "rock"))
    }

    @Test
    fun albumOrderRotatesAndSorts() {
        assertEquals(AlbumOrder.ARTIST, AlbumOrder.TITLE.next())
        assertEquals(AlbumOrder.TITLE, AlbumOrder.YEAR.next())
        val c = Catalog(listOf(
            track("/l/b/x/1.flac", "1", albumArtist = "Beta", album = "Alfa", year = 2020),
            track("/l/a/y/1.flac", "2", albumArtist = "Alfa", album = "Zeta", year = 1990),
        ))
        assertEquals(listOf("Alfa", "Zeta"), c.albumsBy(AlbumOrder.TITLE).map { it.title })
        assertEquals(listOf("Zeta", "Alfa"), c.albumsBy(AlbumOrder.ARTIST).map { it.title })
        assertEquals(listOf("Zeta", "Alfa"), c.albumsBy(AlbumOrder.YEAR).map { it.title })
    }
}
