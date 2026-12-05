package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FormatTest {
    @Test
    fun techLabels() {
        assertEquals("FLAC 16-bit/44.1kHz", techLabel(track("/a/1.flac", "x")))
        assertEquals("WAV 24-bit/96kHz", techLabel(track("/a/1.wav", "x", codec = "WAV", bits = 24, sampleRate = 96000)))
        assertEquals("ALAC 16-bit/48kHz", techLabel(track("/a/1.m4a", "x", codec = "ALAC", sampleRate = 48000)))
        assertEquals("FLAC 44.1kHz", techLabel(track("/a/1.flac", "x", bits = null)))
        assertEquals("MP3 245k", techLabel(track("/a/1.mp3", "x", codec = "MP3", bits = null, bitrate = 245)))
        assertEquals("OPUS", techLabel(track("/a/1.opus", "x", codec = "OPUS", bits = null, bitrate = 0)))
    }

    @Test
    fun albumLabelIsTheMostCommonFirstOnTies() {
        val flac = track("/a/1.flac", "1")
        val mp3 = track("/a/2.mp3", "2", codec = "MP3", bits = null, bitrate = 320)
        assertEquals("MP3 320k", albumLabel(listOf(flac, mp3, mp3)))
        assertEquals("FLAC 16-bit/44.1kHz", albumLabel(listOf(flac, mp3)))
    }

    @Test
    fun lossyAlbumsShowTheCodecsAverageBitrate() {
        val glaciar = track("/h/1.opus", "glaciar", codec = "OPUS", bits = null, bitrate = 199)
        val deshielo = track("/h/2.opus", "deshielo", codec = "OPUS", bits = null, bitrate = 184)
        assertEquals("OPUS 192k", albumLabel(listOf(glaciar, deshielo))) // 191.5 rounds up
        val flac = track("/m/1.flac", "f")
        assertEquals("OPUS 192k", albumLabel(listOf(glaciar, deshielo, flac))) // the FLAC's bitrate stays out
        assertEquals("OPUS", albumLabel(listOf(glaciar.copy(bitrate = 0))))
    }

    @Test
    fun trackLabelOnlyWhenTheCodecOrTheLosslessFormatDiffers() {
        val album = "OPUS 192k"
        assertEquals(null, trackLabel(track("/h/1.opus", "g", codec = "OPUS", bits = null, bitrate = 160), album)) // lossy: codec only
        assertEquals("VORBIS 96k", trackLabel(track("/h/2.ogg", "c", codec = "VORBIS", bits = null, bitrate = 96), album))
        assertEquals("FLAC 16-bit/44.1kHz", trackLabel(track("/h/3.flac", "f"), album))
        assertEquals(null, trackLabel(track("/s/1.flac", "s"), "FLAC 16-bit/44.1kHz"))
        assertEquals("FLAC 24-bit/96kHz", trackLabel(track("/s/2.flac", "t", bits = 24, sampleRate = 96000), "FLAC 16-bit/44.1kHz"))
        assertEquals("MP3 320k", trackLabel(track("/s/3.mp3", "m", codec = "MP3", bits = null, bitrate = 320), "FLAC 16-bit/44.1kHz"))
    }

    @Test
    fun durations() {
        assertEquals("0:05", duration(5_000))
        assertEquals("3:57", duration(237_400))
        assertEquals("42:39", duration(2_559_000))
        assertEquals("1:02:03", duration(3_723_000))
    }

    @Test
    fun albumHeaderLine() {
        val ts = listOf(track("/a/1.flac", "1", durationMs = 5_000), track("/a/2.flac", "2", durationMs = 6_000), track("/a/3.flac", "3", durationMs = 4_000))
        assertEquals("[FLAC 16-bit/44.1kHz] · 3 pistas · 0:15 · rock", albumHeader(Album("/a", "Señales", "Ensayo Uno", 2019, listOf("rock"), ts)))
        assertEquals("[FLAC 16-bit/44.1kHz] · 1 pista · 0:05", albumHeader(Album("/a", "S", "E", null, emptyList(), ts.take(1))))
    }

    @Test
    fun breadcrumbTrimsFromTheLeft() {
        assertEquals("spindle", breadcrumb(emptyList()))
        assertEquals("spindle › artistas", breadcrumb(listOf("artistas")))
        assertEquals("… › señales (2019)", breadcrumb(listOf("artistas", "ensayo uno", "señales (2019)")))
        assertEquals("… › una canción con un nombre larguísimo", breadcrumb(listOf("canciones", "una canción con un nombre larguísimo")))
    }

    @Test
    fun smallTexts() {
        assertEquals("indexando 1.234/5.012", scanning(1234, 5012))
        assertEquals("mono", channels(1))
        assertEquals("estéreo", channels(2))
        assertEquals("6 canales", channels(6))
        assertEquals("88.2kHz", khz(88200))
    }

    @Test
    fun trackInfo() {
        val t = track("/lib/Coro Austral/2018 - Hielo/01 Glaciar.opus", "Glaciar", albumArtist = "Coro Austral", album = "Hielo",
            year = 2018, genres = "ambient;clásica", codec = "OPUS", bits = null, bitrate = 160, durationMs = 5_000)
            .copy(composer = "Compositora Ficticia", channels = 1)
        val a = Album(t.folder, "Hielo", "Coro Austral", 2018, listOf("ambient", "clásica"), listOf(t, t.copy(path = "/x")))
        assertEquals(
            listOf(
                "título" to "glaciar", "artista" to "coro austral", "álbum" to "hielo (2018)", "pista" to "1/2 · disco 1",
                "género" to "ambient, clásica", "compositor" to "compositora ficticia", "formato" to "OPUS 160k · mono",
                "duración" to "0:05", "ruta" to "Coro Austral/2018 - Hielo/01 Glaciar.opus",
            ),
            info(t, a, File("/lib")),
        )
    }
}
