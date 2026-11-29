package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScanPlanTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun listsOnlyVisibleAudio() {
        val root = tmp.newFolder("Biblioteca")
        fun touch(rel: String) = File(root, rel).apply { parentFile!!.mkdirs(); writeText("x") }
        touch("A/2019 - B/01 uno.flac")
        touch("A/2019 - B/02 dos.MP3")
        touch("A/2019 - B/cover.jpg")
        touch("A/2019 - B/notes.md")
        touch(".stversions/A/01 uno.flac")
        touch("A/2019 - B/.oculto.flac")
        touch("A/2019 - B/01 uno.sync-conflict-20261109-123456-ABCDEFG.flac")
        assertEquals(listOf("01 uno.flac", "02 dos.MP3"), listAudioFiles(root).map { File(it.path).name }.sorted())
    }

    @Test
    fun plansOnlyWhatChanged() {
        val same = FileStamp("/l/a.flac", 1, 1)
        val changed = FileStamp("/l/b.flac", 2, 2)
        val new = FileStamp("/l/c.flac", 3, 3)
        val plan = planScan(listOf(same, changed, new), listOf(same, FileStamp("/l/b.flac", 2, 1), FileStamp("/l/gone.flac", 9, 9)))
        assertEquals(listOf(changed, new), plan.toRead)
        assertEquals(listOf("/l/gone.flac"), plan.toDelete)
    }

    @Test
    fun fullRereadsEverything() {
        val a = FileStamp("/l/a.flac", 1, 1)
        assertEquals(listOf(a), planScan(listOf(a), listOf(a), full = true).toRead)
        assertEquals(emptyList<FileStamp>(), planScan(listOf(a), listOf(a)).toRead)
    }
}
