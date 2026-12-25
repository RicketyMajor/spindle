package dev.ricketymajor.spindle.ui.screens

import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.filterWords
import dev.ricketymajor.spindle.playback.PlayContext

/** What a tap or `[reproducir]` plays on this screen (answer 8: with a typed filter, the filtered list). Null: nothing. */
fun Screen.playContext(c: Catalog, query: String): PlayContext? = when (this) {
    is Screen.AlbumView -> c.album(folder)?.let { a ->
        PlayContext("del álbum", a.tracks.filterWords(query, c::key, { it.title }).map { it.path })
    }
    is Screen.ArtistAlbums -> PlayContext(
        "de ${artist.lowercase()}",
        c.albumsOf(artist).filterWords(query, c::key, { it.title }).flatMap { it.tracks }.map { it.path },
    )
    is Screen.GenreArtists -> PlayContext(
        "de $genre",
        c.artistsOf(genre).filterWords(query, c::key, { it }).flatMap { c.albumsOf(it, genre) }.flatMap { it.tracks }.map { it.path },
    )
    Screen.Songs -> PlayContext("de canciones", c.songs.filterWords(query, c::key, { it.title }, { it.artist }).map { it.path })
    Screen.Root -> if (query.isBlank()) null else {
        PlayContext("de la búsqueda", c.songs.filterWords(query, c::key, { it.title }, { it.artist }).map { it.path }) // S5
    }
    is Screen.RandomAlbum -> Screen.AlbumView(folder).playContext(c, "") // E4: the whole album, like its rows (no filter)
    else -> null
}?.takeIf { it.paths.isNotEmpty() }
