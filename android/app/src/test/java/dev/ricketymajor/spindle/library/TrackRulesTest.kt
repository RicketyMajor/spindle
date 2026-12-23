package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class TrackRulesTest {
    @Test
    fun guessesFromTheLibraryLayout() {
        assertEquals(PathGuess("Ensayo Uno", "Señales", 2019, 1, "Primera Señal"), guessFromPath("Ensayo Uno/2019 - Señales/01 Primera Señal.flac"))
        assertEquals(PathGuess("Ensayo Uno", "Sencillos", null, null, "Tono Suelto"), guessFromPath("Ensayo Uno/Sencillos/Tono Suelto.opus"))
        assertEquals(PathGuess("Artista 000", "Luz luz 000", 1970, 10, "Señal hielo"), guessFromPath("Grande/Artista 000/1970 - Luz luz 000/10 Señal hielo.flac"))
        assertEquals(PathGuess("", "", null, null, "suelto"), guessFromPath("suelto.mp3"))
        assertEquals("2001 A Space", guessFromPath("a/b/2001 A Space.mp3").title) // 4 digits are not a track number
    }

    @Test
    fun years() {
        assertEquals(1973, yearOf("1973-03-01"))
        assertEquals(2019, yearOf("2019"))
        assertNull(yearOf("s/f"))
        assertNull(yearOf(null))
        assertNull(yearOf("0000")) // beets writes ORIGINALDATE=0000 for "unknown"
    }

    @Test
    fun numbers() {
        assertEquals(3, numberOf("3/10"))
        assertEquals(3, numberOf(" 3 "))
        assertNull(numberOf("A"))
        assertNull(numberOf(null))
    }

    private val root = File("/lib")
    private fun stamp(rel: String) = FileStamp(File(root, rel).path, 100, 1)
    private fun raw(vararg tags: Pair<String, String>) = RawTags(tags.groupBy({ it.first }, { it.second }), 5000, 320, 44100, 2)

    @Test
    fun tagsWinOverThePath() {
        val t = toTrack(
            root, stamp("Ensayo Uno/2019 - Señales/01 Primera Señal.flac"),
            raw("TITLE" to "Primera Señal", "ARTIST" to "Ensayo Uno", "ALBUMARTIST" to "Ensayo Uno", "ALBUM" to "Señales",
                "TRACKNUMBER" to "1/3", "DISCNUMBER" to "1/1", "DATE" to "2019", "GENRE" to "rock;Electrónica", "GENRE" to "Rock"),
            AudioHeader("FLAC", 16),
        )
        assertEquals("Primera Señal", t.title)
        assertEquals("Ensayo Uno", t.albumArtist)
        assertEquals(1, t.trackNo)
        assertEquals(1, t.discNo)
        assertEquals(2019, t.year)
        assertEquals("rock;electrónica", t.genres)
        assertEquals("FLAC", t.codec)
        assertEquals(16, t.bits)
        assertEquals(5000L, t.durationMs)
        assertEquals(File(root, "Ensayo Uno/2019 - Señales").path, t.folder)
        assertEquals("path:Ensayo Uno/2019 - Señales/01 Primera Señal.flac", t.key)
    }

    @Test
    fun missingTagsComeFromThePath() {
        val t = toTrack(root, stamp("Ensayo Uno/2021 - Ruido Blanco/02 Interferencia.mp3"), null, null)
        assertEquals("Interferencia", t.title)
        assertEquals("Ensayo Uno", t.artist)
        assertEquals("Ensayo Uno", t.albumArtist)
        assertEquals("Ruido Blanco", t.album)
        assertEquals(2021, t.year)
        assertEquals(2, t.trackNo)
        assertEquals("MP3", t.codec)
        assertEquals("", t.genres)
    }

    @Test
    fun originalDateWins() = assertEquals(1973, toTrack(root, stamp("A/2011 - B/01 c.flac"), raw("DATE" to "2011", "ORIGINALDATE" to "1973-03-01"), null).year)

    @Test
    fun compilationsBecomeVariosArtistas() {
        fun albumArtist(vararg tags: Pair<String, String>) = toTrack(root, stamp("x/y/01 z.mp3"), raw(*tags), null).albumArtist
        assertEquals(VARIOUS_ARTISTS, albumArtist("ALBUMARTIST" to "Various Artists"))
        assertEquals(VARIOUS_ARTISTS, albumArtist("ALBUMARTIST" to "VA"))
        assertEquals(VARIOUS_ARTISTS, albumArtist("ALBUMARTIST" to "Banda", "COMPILATION" to "1"))
        assertEquals("Banda", albumArtist("ALBUMARTIST" to "Banda"))
    }

    @Test
    fun genresSplitOnlyOnSemicolons() = assertEquals("r&b/soul;hip hop", splitGenres(listOf("R&B/Soul; Hip Hop", "r&b/soul")))

    @Test
    fun replayGain() {
        assertEquals(-6.5f, gainOf("-6.50 dB")!!, 0f)
        assertNull(gainOf("n/a"))
    }

    @Test
    fun stableKeyPrefersIds() {
        assertEquals("mb:abc", stableKey("abc", "yt1", "a/b.flac"))
        assertEquals("yt:yt1", stableKey(null, "yt1", "a/b.flac"))
        assertEquals("path:a/b.flac", stableKey(" ", null, "a/b.flac"))
    }

    @Test
    fun m4aWithoutAHeaderKeepsItsExtension() = assertEquals("M4A", toTrack(root, stamp("a/b/01 c.m4a"), null, null).codec)
}
