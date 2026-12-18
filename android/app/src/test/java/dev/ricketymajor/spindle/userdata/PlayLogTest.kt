package dev.ricketymajor.spindle.userdata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlayLogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun appendsOneLinePerPlayAndKeepsWhatWasThere() {
        val f = tmp.root.resolve("Datos/escuchas.tsv")
        f.parentFile!!.mkdirs()
        f.writeText("2026-11-01T10:00:00-03:00\tyt:old\n")
        val log = PlayLog(f, now = { "2026-11-11T22:41:00-03:00" })
        log.add("mb:6f2a")
        log.add("yt:FXIyse1sFnc")
        assertEquals(
            "2026-11-01T10:00:00-03:00\tyt:old\n2026-11-11T22:41:00-03:00\tmb:6f2a\n2026-11-11T22:41:00-03:00\tyt:FXIyse1sFnc\n",
            f.readText(),
        )
    }

    @Test
    fun aLineThatCantBeWrittenGoesOutWithTheNext() {
        val datos = tmp.root.resolve("Datos")
        datos.writeText("a file, not a folder") // no way to write, in effect
        val f = datos.resolve("escuchas.tsv")
        val errors = mutableListOf<Exception>()
        val log = PlayLog(f, now = { "T" }, onError = { errors += it })
        log.add("k1")
        assertEquals(1, errors.size)
        datos.delete()
        log.add("k2")
        assertEquals("T\tk1\nT\tk2\n", f.readText())
    }

    @Test
    fun datesCarryTheOffset() =
        assertTrue(Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d([+-]\d\d:\d\d|Z)""").matches(isoNow()))
}
