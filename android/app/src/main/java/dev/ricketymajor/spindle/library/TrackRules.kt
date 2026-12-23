package dev.ricketymajor.spindle.library

import java.io.File

/** What the path says when tags are missing: `Artista/AAAA - Álbum/NN Título.ext` (SPEC 4.2, decision 11). */
data class PathGuess(val artist: String, val album: String, val year: Int?, val trackNo: Int?, val title: String)

private val NUMBERED = Regex("""^(\d{1,3})[ .\-_]+(.+)$""")
private val DATED = Regex("""^(\d{4}) - (.+)$""")
private val YEAR = Regex("""\d{4}""")

fun guessFromPath(relativePath: String): PathGuess {
    val parts = relativePath.split('/')
    val name = parts.last().substringBeforeLast('.')
    val folder = parts.getOrNull(parts.size - 2).orEmpty()
    val numbered = NUMBERED.find(name)
    val dated = DATED.find(folder)
    return PathGuess(
        artist = parts.getOrNull(parts.size - 3).orEmpty(),
        album = dated?.groupValues?.get(2) ?: folder,
        year = dated?.groupValues?.get(1)?.toInt(),
        trackNo = numbered?.groupValues?.get(1)?.toInt(),
        title = numbered?.groupValues?.get(2) ?: name,
    )
}

/** First 4-digit run: `2019`, `2019-05-01`, `2019/05`. */
fun yearOf(date: String?): Int? = date?.let { YEAR.find(it)?.value?.toInt() }?.takeIf { it > 0 } // 0000 = unknown (beets)

/** `3/10` → 3. */
fun numberOf(text: String?): Int? = text?.substringBefore('/')?.trim()?.toIntOrNull()

const val VARIOUS_ARTISTS = "Varios artistas"
private val VARIOUS = setOf("varios artistas", "various artists", "various", "va")

/** TagLib's output: `propertyMap` keys are uppercase; duration in ms (ADR-005). */
data class RawTags(val tags: Map<String, List<String>>, val durationMs: Long, val bitrate: Int, val sampleRate: Int, val channels: Int)

/** Decision 13: split only on `;` ("R&B/Soul" is one genre), lowercase, no repeats. */
fun splitGenres(values: List<String>): String =
    values.flatMap { it.split(';') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().joinToString(";")

/** `-6.50 dB` → -6.5. */
fun gainOf(text: String?): Float? = text?.trim()?.removeSuffix("dB")?.trim()?.toFloatOrNull()

/** Survives renames when the file has an ID; F4 keys lists, counts and cuts on it. Ceiling: no ID + renamed = new track. */
fun stableKey(mbTrackId: String?, ytId: String?, relativePath: String): String = when {
    !mbTrackId.isNullOrBlank() -> "mb:$mbTrackId"
    !ytId.isNullOrBlank() -> "yt:$ytId"
    else -> "path:$relativePath"
}

fun toTrack(root: File, file: FileStamp, raw: RawTags?, header: AudioHeader?): Track {
    val f = File(file.path)
    val rel = f.relativeTo(root).invariantSeparatorsPath
    val guess = guessFromPath(rel)
    val tags = raw?.tags.orEmpty()
    fun tag(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
        tags[k]?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
    val artist = tag("ARTIST") ?: tag("ALBUMARTIST", "ALBUM ARTIST") ?: guess.artist
    val albumArtist = tag("ALBUMARTIST", "ALBUM ARTIST") ?: artist
    val mb = tag("MUSICBRAINZ_TRACKID")
    val yt = tag("YT_ID")
    return Track(
        path = file.path,
        folder = f.parent.orEmpty(),
        size = file.size,
        mtime = file.mtime,
        title = tag("TITLE") ?: guess.title,
        artist = artist,
        albumArtist = if (tag("COMPILATION") == "1" || normalize(albumArtist) in VARIOUS) VARIOUS_ARTISTS else albumArtist,
        album = tag("ALBUM") ?: guess.album,
        trackNo = numberOf(tag("TRACKNUMBER")) ?: guess.trackNo,
        discNo = numberOf(tag("DISCNUMBER")),
        year = yearOf(tag("ORIGINALDATE")) ?: yearOf(tag("DATE")) ?: guess.year, // decision 12
        genres = splitGenres(tags["GENRE"].orEmpty()),
        durationMs = raw?.durationMs ?: 0L,
        codec = header?.codec ?: codecFromExtension(f.extension) ?: f.extension.uppercase(),
        bits = header?.bits,
        sampleRate = raw?.sampleRate ?: 0,
        bitrate = raw?.bitrate ?: 0,
        channels = raw?.channels ?: 0,
        composer = tag("COMPOSER"),
        mbTrackId = mb,
        mbAlbumId = tag("MUSICBRAINZ_ALBUMID"),
        ytId = yt,
        rgTrack = gainOf(tag("REPLAYGAIN_TRACK_GAIN")),
        rgAlbum = gainOf(tag("REPLAYGAIN_ALBUM_GAIN")),
        key = stableKey(mb, yt, rel),
    )
}
