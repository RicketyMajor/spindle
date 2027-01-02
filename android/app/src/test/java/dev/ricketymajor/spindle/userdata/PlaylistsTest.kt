package dev.ricketymajor.spindle.userdata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaylistsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val lib = "/storage/emulated/0/Music/Spindle/Biblioteca"
    private val dir = "/storage/emulated/0/Music/Spindle/Datos/listas"

    @Test
    fun relativeEntriesResolveFromTheListsFolder() = assertEquals(
        listOf("$lib/Hall & Oates/1984 - Big Bam Boom/01 Out of Touch.opus"),
        resolveM3u("../../Biblioteca/Hall & Oates/1984 - Big Bam Boom/01 Out of Touch.opus", dir, lib),
    )

    @Test
    fun bomCrlfCommentsAndBlanksAreSkipped() = assertEquals(
        listOf("$lib/A/x.opus", "$lib/B/y.opus"),
        resolveM3u("﻿#EXTM3U\r\n#EXTINF:123,A - x\r\n../../Biblioteca/A/x.opus\r\n\r\n  ../../Biblioteca/B/y.opus  \r\n", dir, lib),
    )

    @Test
    fun windowsSeparatorsAndDotsAreNormalized() = assertEquals(
        listOf("$lib/A/x.opus"),
        resolveM3u("..\\..\\Biblioteca\\.\\B\\..\\A\\x.opus", dir, lib),
    )

    @Test
    fun unusableEntriesAreNullSoTheyCount() = assertEquals(
        listOf(null, null, "$lib/A/x.opus", null, null),
        resolveM3u(
            listOf(
                "https://example.com/a.opus",          // URL
                "/sdcard/Other/a.opus",                // absolute, outside the library
                "$lib/A/x.opus",                       // absolute, inside: accepted
                "../../Biblioteca/../../../etc/a.opus", // climbs out
                "../Otra/a.opus",                      // relative, outside the library
            ).joinToString("\n"),
            dir, lib,
        ),
    )

    @Test
    fun onlyListFilesAreLists() {
        assertTrue(isListFile("vice city · éxitos.m3u8"))
        assertTrue(isListFile("viejo.M3U"))
        assertFalse(isListFile("x.sync-conflict-20261124-101010-ABCDEFG.m3u8"))
        assertFalse(isListFile(".syncthing.x.m3u8.tmp"))
        assertFalse(isListFile("~syncthing~x.m3u8.tmp"))
        assertFalse(isListFile("notas.txt"))
    }

    @Test
    fun namesComeFromFilesOnlyAndAMissingFolderIsEmpty() {
        val d = tmp.newFolder("listas")
        java.io.File(d, "uno.m3u8").writeText("#EXTM3U\n")
        java.io.File(d, "dos.m3u").writeText("")
        java.io.File(d, "carpeta.m3u8").mkdir()
        assertEquals(setOf("uno", "dos"), listNames(d).toSet())
        assertEquals(emptyList<String>(), listNames(java.io.File(d, "no-existe")))
    }

    @Test
    fun aListThatCannotBeReadIsEmptyNotACrash() {
        val d = tmp.newFolder("listas")
        java.io.File(d, "rara.m3u8").mkdir() // reading a folder throws
        assertEquals(Playlist("rara", emptyList()), readList(d, "rara", lib))
        assertEquals(Playlist("falta", emptyList()), readList(d, "falta", lib))
    }

    @Test
    fun readListUsesTheRealFile() {
        val d = tmp.newFolder("listas")
        java.io.File(d, "uno.m3u8").writeText("#EXTM3U\n../../Biblioteca/A/x.opus\n", Charsets.UTF_8)
        val listDir = d.invariantSeparatorsPath
        val root = listDir.substringBeforeLast("/").substringBeforeLast("/") + "/Biblioteca"
        assertEquals(Playlist("uno", listOf("$root/A/x.opus")), readList(d, "uno", root))
    }
}
