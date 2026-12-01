package dev.ricketymajor.spindle.library

private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

private fun words(text: String) = normalize(text).split(NON_WORD).filter { it.isNotEmpty() }.joinToString(" ")

/** `" in rainbows"`: normalized words after a space, so `" " + query` only matches where a word starts. */
fun searchKey(text: String): String = " " + words(text)

/** Decision 8: word prefix, no accents, several words in order (`in rai` → "In Rainbows"). Null when [query] has no words. */
fun matcher(query: String): ((String) -> Boolean)? {
    val w = words(query)
    if (w.isEmpty()) return null
    val needle = " $w"
    return { key -> key.contains(needle) }
}

/** Keeps the items with a [text] field matching [query]; all of them when the query is empty. [key] is usually [Catalog.key]. */
fun <T> List<T>.filterWords(query: String, key: (String) -> String, vararg text: (T) -> String): List<T> {
    val m = matcher(query) ?: return this
    return filter { item -> text.any { m(key(it(item))) } }
}

data class Group<T>(val top: List<T>, val total: Int)

data class Found(val artists: Group<String>, val albums: Group<Album>, val songs: Group<Track>) {
    val isEmpty get() = artists.total + albums.total + songs.total == 0
}

/** Decision 9: from the root, up to [limit] per group; a song matches by title or track artist. */
fun search(c: Catalog, query: String, limit: Int = 3): Found {
    val none = matcher(query) == null // filterWords keeps everything on an empty query; search shows nothing
    fun <T> group(all: List<T>) = if (none) Group(emptyList(), 0) else Group(all.take(limit), all.size)
    return Found(
        artists = group(c.artists.filterWords(query, c::key, { it })),
        albums = group(c.albums.filterWords(query, c::key, { it.title })),
        songs = group(c.songs.filterWords(query, c::key, { it.title }, { it.artist })),
    )
}
