package dev.ricketymajor.spindle.library

/** `▶ nude · radiohead` while playing, `‖ …` in pause (design F2, decision 2). */
fun nowText(title: String, artist: String, playing: Boolean): String =
    (if (playing) "▶ " else "‖ ") + listOf(title, artist).filter { it.isNotBlank() }.joinToString(" · ").lowercase()

/** `[██████████░░░░░░░░░░]`: [cells] cells of text, no drawing (SPEC 5.1). */
fun progressBar(positionMs: Long, durationMs: Long, cells: Int = 20): String {
    val filled = if (durationMs <= 0) 0 else (positionMs.coerceIn(0, durationMs) * cells / durationMs).toInt()
    return "[" + "█".repeat(filled) + "░".repeat(cells - filled) + "]"
}
