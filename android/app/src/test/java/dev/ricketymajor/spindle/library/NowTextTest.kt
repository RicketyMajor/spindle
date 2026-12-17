package dev.ricketymajor.spindle.library

import org.junit.Assert.assertEquals
import org.junit.Test

class NowTextTest {
    @Test
    fun theLine() { // decision 2
        assertEquals("▶ nude · radiohead", nowText("Nude", "Radiohead", playing = true))
        assertEquals("‖ nude · radiohead", nowText("Nude", "Radiohead", playing = false))
        assertEquals("▶ nude", nowText("Nude", "", playing = true))
    }

    @Test
    fun theBar() { // SPEC 5.4
        assertEquals("[██████████░░░░░░░░░░]", progressBar(2_000, 4_000))
        assertEquals("[░░░░░░░░░░░░░░░░░░░░]", progressBar(0, 0))
        assertEquals("[████████████████████]", progressBar(5_000, 4_000))
    }
}
