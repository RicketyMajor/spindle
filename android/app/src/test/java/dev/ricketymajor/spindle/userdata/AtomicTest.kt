package dev.ricketymajor.spindle.userdata

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun replacesTheWholeFileAndLeavesNoTemp() {
        val f = tmp.root.resolve("sub/sonando.json")
        writeAtomic(f, "uno".toByteArray())
        writeAtomic(f, "dos".toByteArray())
        assertEquals("dos", f.readText())
        assertEquals(listOf("sonando.json"), f.parentFile!!.list()!!.toList())
    }
}
