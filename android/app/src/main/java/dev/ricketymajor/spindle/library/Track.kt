package dev.ricketymajor.spindle.library

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One audio file in the index. Texts as tagged; the UI lowercases them (decision 5). */
@Entity(tableName = "track")
data class Track(
    @PrimaryKey val path: String,
    val folder: String,        // the album (decision 2)
    val size: Long,
    val mtime: Long,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
    val genres: String,        // lowercase, joined with ";"
    val durationMs: Long,
    val codec: String,         // FLAC, ALAC, WAV, AAC, MP3, OPUS, VORBIS
    val bits: Int?,            // lossless only (ADR-006)
    val sampleRate: Int,
    val bitrate: Int,          // kbps, from TagLib
    val channels: Int,
    val composer: String?,
    val mbTrackId: String?,
    val mbAlbumId: String?,
    val ytId: String?,
    val rgTrack: Float?,
    val rgAlbum: Float?,
    val key: String,           // stable across renames when the file has an ID (F4)
)

/** Enough to tell whether a file changed since the last scan. */
data class FileStamp(val path: String, val size: Long, val mtime: Long)

val Track.genreList: List<String> get() = if (genres.isEmpty()) emptyList() else genres.split(';')
