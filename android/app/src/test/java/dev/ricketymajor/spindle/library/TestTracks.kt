package dev.ricketymajor.spindle.library

fun track(
    path: String, title: String, albumArtist: String = "A", album: String = "B", year: Int? = 2000,
    trackNo: Int? = 1, discNo: Int? = 1, genres: String = "rock", artist: String = albumArtist,
    codec: String = "FLAC", bits: Int? = 16, sampleRate: Int = 44100, bitrate: Int = 900, durationMs: Long = 1000,
) = Track(
    path = path, folder = path.substringBeforeLast('/'), size = 1, mtime = 1, title = title, artist = artist,
    albumArtist = albumArtist, album = album, trackNo = trackNo, discNo = discNo, year = year, genres = genres,
    durationMs = durationMs, codec = codec, bits = bits, sampleRate = sampleRate, bitrate = bitrate, channels = 2,
    composer = null, mbTrackId = null, mbAlbumId = null, ytId = null, rgTrack = null, rgAlbum = null, key = "path:$path",
)
