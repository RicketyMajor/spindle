package dev.ricketymajor.spindle.library

import java.text.Collator
import java.util.Locale

/** An album is a folder (decision 2); title, artist and year come from its tracks' tags. */
data class Album(val folder: String, val title: String, val albumArtist: String, val year: Int?, val genres: List<String>, val tracks: List<Track>)

/** Decision 17: the `orden:` line rotates these. */
enum class AlbumOrder(val label: String) {
    TITLE("título"), ARTIST("artista"), YEAR("año");

    fun next() = entries[(ordinal + 1) % entries.size]
}

/** The whole library in memory, sorted es-CL (decision 7). Rebuilt off the main thread on every index change. */
class Catalog(tracks: List<Track>) {
    private val collator = Collator.getInstance(Locale.forLanguageTag("es-CL")).apply { strength = Collator.PRIMARY }
    private val byName = Comparator<String> { a, b -> collator.compare(a, b) }
    fun sortNames(names: List<String>): List<String> = names.sortedWith(byName)

    private val byYear = compareBy<Album> { it.year ?: Int.MAX_VALUE }

    val albums: List<Album> = tracks.groupBy { it.folder }.map { (folder, ts) ->
        val sorted = ts.sortedWith(compareBy<Track>({ it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.path }))
        val first = sorted.first()
        Album(folder, first.album, first.albumArtist, ts.firstNotNullOfOrNull { it.year }, ts.flatMap { it.genreList }.distinct(), sorted)
    }.sortedWith(compareBy(byName) { it.title })
    val artists: List<String> = albums.map { it.albumArtist }.distinctBy { normalize(it) }.sortedWith(byName)
    val songs: List<Track> = tracks.sortedWith(compareBy(byName) { it.title })
    val genres: List<String> = albums.flatMap { it.genres }.distinct().sortedWith(byName)
    private val albumByFolder = albums.associateBy { it.folder }
    private val trackByPath = tracks.associateBy { it.path }

    fun album(folder: String): Album? = albumByFolder[folder]
    fun track(path: String): Track? = trackByPath[path]

    /** An artist's albums by year, optionally only those of [genre]. */
    fun albumsOf(artist: String, genre: String? = null): List<Album> = albums
        .filter { normalize(it.albumArtist) == normalize(artist) && (genre == null || genre in it.genres) }
        .sortedWith(byYear.then(compareBy(byName) { it.title }))

    fun artistsOf(genre: String): List<String> =
        albums.filter { genre in it.genres }.map { it.albumArtist }.distinctBy { normalize(it) }.sortedWith(byName)

    fun albumsBy(order: AlbumOrder): List<Album> = when (order) {
        AlbumOrder.TITLE -> albums
        AlbumOrder.ARTIST -> albums.sortedWith(compareBy<Album, String>(byName) { it.albumArtist }.then(byYear))
        AlbumOrder.YEAR -> albums.sortedWith(byYear.then(compareBy(byName) { it.title }))
    }

    private val keys = HashMap<String, String>()

    /** Cached [searchKey]: 5,000 titles stay well under a frame per keystroke. Main thread only. */
    fun key(text: String): String = keys.getOrPut(text) { searchKey(text) }
}
