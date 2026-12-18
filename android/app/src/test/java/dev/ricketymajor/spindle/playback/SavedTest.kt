package dev.ricketymajor.spindle.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavedTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file get() = tmp.root.resolve("sonando.json")
    private val state = SavedPlayback(
        queue = QueueState(
            "del álbum",
            listOf(Item("/m/a", Slot.CONTEXT, 0), Item("/m/b", Slot.CONTEXT, 1), Item("/m/x", Slot.END), Item("/m/c", Slot.CONTEXT, 2)),
            index = 1, shuffle = false, repeat = Repeat.ALL,
        ),
        positionMs = 61_000,
    )

    @Test
    fun roundTrip() {
        Saved(file).write(state)
        assertEquals(state, Saved(file).read { true })
    }

    @Test
    fun pathsNoLongerInTheIndexAreDropped() {
        Saved(file).write(state)
        val s = Saved(file).read { it != "/m/a" }!!
        assertEquals(listOf("/m/b", "/m/x", "/m/c"), s.queue.items.map { it.path })
        assertEquals(0, s.queue.index)
        assertEquals(61_000, s.positionMs)
    }

    @Test
    fun aMissingCurrentTrackResumesTheNextAtZero() {
        Saved(file).write(state)
        val s = Saved(file).read { it != "/m/b" }!!
        assertEquals("/m/x", s.queue.items[s.queue.index].path)
        assertEquals(0, s.positionMs)
    }

    @Test
    fun nothingLeftIsNothing() {
        Saved(file).write(state)
        assertNull(Saved(file).read { false })
    }

    @Test
    fun aBrokenFileIsDeletedAndStartsEmpty() {
        file.writeText("""{"version":1,"queue":""")
        assertNull(Saved(file).read { true })
        assertFalse(file.exists())
    }

    @Test
    fun anEmptyModelDeletesTheFile() {
        Saved(file).write(state)
        Saved(file).write(null)
        assertFalse(file.exists())
    }

    @Test
    fun aWriteThatFailsIsReportedNotThrown() { // a coroutine or onDestroy would crash the app
        val errors = mutableListOf<Exception>()
        Saved(File(tmp.newFile("no-es-carpeta"), "sonando.json"), onError = { errors += it }).write(state)
        assertEquals(1, errors.size)
    }
}
