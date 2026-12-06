package dev.ricketymajor.spindle.library

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScanPlanTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun list(root: File) = runBlocking { listAudioFiles(root) }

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
        assertEquals(listOf("01 uno.flac", "02 dos.MP3"), list(root).map { File(it.path).name }.sorted())
    }

    @Test
    fun stampsMatchTheFileApi() {
        val root = tmp.newFolder("Biblioteca")
        val audio = listOf("A/2019 - B/01 uno.flac", "A/2019 - B/CD2/02 dos.opus", "C/x.m4a").mapIndexed { i, rel ->
            File(root, rel).apply {
                parentFile!!.mkdirs()
                writeText("x".repeat(i + 1))
                setLastModified(1_700_000_000_123L + i * 1_001L)
            }
        }
        File(root, "C/.stfolder/y.flac").apply { parentFile!!.mkdirs(); writeText("x") }
        File(root, "C/cover.png").writeText("x")
        val expected = audio.map { FileStamp(it.path, it.length(), it.lastModified()) }.sortedBy { it.path }
        assertEquals(expected, list(root).sortedBy { it.path })
    }

    @Test
    fun walksEveryArtistFolderWithTheSameRules() {
        val root = tmp.newFolder("Biblioteca")
        val audio = listOf(
            "suelto.mp3", // audio at the root
            "A/2019 - B/01 uno.flac",
            "A/2019 - B/CD2/02 dos.opus",
            "A/2021 - C/01 tres.wav",
            "D/Sencillos/x.m4a",
            "E/2000 - F/01 y.ogg",
            "G/2001 - H/01 z.MP3",
        ).mapIndexed { i, rel ->
            File(root, rel).apply {
                parentFile!!.mkdirs()
                writeText("x".repeat(i + 1))
                setLastModified(1_700_000_000_123L + i * 1_001L)
            }
        }
        fun touch(rel: String) = File(root, rel).apply { parentFile!!.mkdirs(); writeText("x") }
        touch(".stversions/A/01 uno.flac") // dot folder at the root
        touch("A/.stfolder/y.flac") // dot folder inside an artist
        touch(".oculto.flac")
        touch("A/2019 - B/01 uno.sync-conflict-20261109-123456-ABCDEFG.flac")
        touch("A/2019 - B/cover.jpg")
        touch("notas.md")
        File(root, "vacío").mkdirs()
        val expected = audio.map { FileStamp(it.path, it.length(), it.lastModified()) }.sortedBy { it.path }
        assertEquals(expected, list(root).sortedBy { it.path })
    }

    @Test
    fun skipsFilesGoneSinceTheWalk() {
        val root = tmp.newFolder("Biblioteca")
        File(root, "A/2019 - B/01 uno.flac").apply { parentFile!!.mkdirs(); writeText("x") }
        val walked = list(root)
        val gone = FileStamp(File(root, "A/2019 - B/02 dos.flac").path, 1, 1) // Syncthing or beets moved it mid-scan
        val (tracks, _) = readTracks(root, walked + gone)
        assertEquals(walked.map { it.path }, tracks.map { it.path })
    }

    @Test
    fun missingRootIsEmpty() {
        assertEquals(emptyList<FileStamp>(), list(File(tmp.root, "no-existe")))
    }

    @Test
    fun plansOnlyWhatChanged() {
        val same = FileStamp("/l/a.flac", 1, 1)
        val changed = FileStamp("/l/b.flac", 2, 2)
        val new = FileStamp("/l/c.flac", 3, 3)
        val plan = planScan(listOf(same, changed, new), listOf(same, FileStamp("/l/b.flac", 2, 1), FileStamp("/l/gone.flac", 9, 9)))
        assertEquals(listOf(changed, new), plan.toRead)
        assertEquals(listOf("/l/gone.flac"), plan.toDelete)
        assertFalse(plan.showsProgress) // decision 10: after the first scan, scans are silent
    }

    @Test
    fun fullRereadsEverything() {
        val a = FileStamp("/l/a.flac", 1, 1)
        assertEquals(listOf(a), planScan(listOf(a), listOf(a), full = true).toRead)
        assertEquals(emptyList<FileStamp>(), planScan(listOf(a), listOf(a)).toRead)
        assertTrue(planScan(listOf(a), listOf(a), full = true).showsProgress) // `:reindexar`
    }

    @Test
    fun firstScanShowsProgress() {
        assertTrue(planScan(listOf(FileStamp("/l/a.flac", 1, 1)), emptyList()).showsProgress)
    }
}
