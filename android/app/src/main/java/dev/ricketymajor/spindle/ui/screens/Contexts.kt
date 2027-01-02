package dev.ricketymajor.spindle.ui.screens

import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.Track
import dev.ricketymajor.spindle.library.filterWords
import dev.ricketymajor.spindle.playback.PlayContext
import dev.ricketymajor.spindle.userdata.Playlist

/** What a tap or `[reproducir]` plays on this screen (answer 8: with a typed filter, the filtered list). Null: nothing. */
fun Screen.playContext(c: Catalog, query: String, list: Playlist? = null): PlayContext? = when (this) {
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
    is Screen.ListView -> list?.takeIf { it.name == name }?.let { l ->
        PlayContext("de la lista", l.tracks(c).filterWords(query, c::key, { it.title }, { it.artist }).map { it.path })
    }
    else -> null
}?.takeIf { it.paths.isNotEmpty() }

/** A list's playable tracks: distinct, in file order, only those in the index. */
fun Playlist.tracks(c: Catalog): List<Track> = entries.filterNotNull().distinct().mapNotNull(c::track)

/** Entries that are unusable or not in the index (they stay in the file; the screen only counts them). */
fun Playlist.missing(c: Catalog): Int = entries.count { it == null || c.track(it) == null }
