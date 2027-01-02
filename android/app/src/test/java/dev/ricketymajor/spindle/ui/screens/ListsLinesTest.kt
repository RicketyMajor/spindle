package dev.ricketymajor.spindle.ui.screens

import dev.ricketymajor.spindle.library.AlbumOrder
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.track
import dev.ricketymajor.spindle.userdata.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ListsLinesTest {
    private val a = "/l/a/1.opus"
    private val b = "/l/b/1.opus"
    private val c = Catalog(listOf(track(a, "Out of Touch", artist = "Hall & Oates"), track(b, "Urgent", artist = "Foreigner", durationMs = 2000)))
    private fun labels(screen: Screen, lists: Lists, query: String = "") =
        lines(screen, c, query, File("/l"), AlbumOrder.TITLE, {}, { _, _ -> }, Actions(), lists).map { it.label }

    @Test
    fun theRootShowsListasOnlyWhenThereAreLists() {
        assertFalse("listas" in labels(Screen.Root, Lists()))
        val withLists = labels(Screen.Root, Lists(names = listOf("gta")))
        assertEquals(withLists.indexOf("géneros") + 1, withLists.indexOf("listas"))
    }

    @Test
    fun listasShowsNamesSortedAndFiltered() {
        assertEquals(listOf("baladas", "éxitos", "metal"), labels(Screen.Lists, Lists(names = listOf("metal", "éxitos", "baladas"))))
        assertEquals(listOf("metal"), labels(Screen.Lists, Lists(names = listOf("metal", "éxitos")), "met"))
    }

    @Test
    fun aListShowsHeaderMissingButtonsAndRowsInFileOrder() {
        val open = Playlist("gta", listOf(b, null, a))
        assertEquals(
            listOf("2 pistas · 0:03", "1 entrada no está en la biblioteca", "", "urgent · foreigner", "out of touch · hall & oates"),
            labels(Screen.ListView("gta"), Lists(open = open)),
        )
    }

    @Test
    fun aListWithNothingMissingHasNoGreyLine() =
        assertTrue(labels(Screen.ListView("gta"), Lists(open = Playlist("gta", listOf(a)))).none { "biblioteca" in it })

    @Test
    fun anotherListStillLoadingShowsNothing() =
        assertEquals(emptyList<String>(), labels(Screen.ListView("otra"), Lists(open = Playlist("gta", listOf(a)))))
}
