package dev.ricketymajor.spindle.library

import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private val ES_CL: Locale = Locale.forLanguageTag("es-CL")
private val LOSSLESS = setOf("FLAC", "ALAC", "WAV")

/** `44.1kHz`, `48kHz`. */
fun khz(rate: Int): String = if (rate % 1000 == 0) "${rate / 1000}kHz" else String.format(Locale.ROOT, "%.1fkHz", rate / 1000.0)

/** Decision 14: `FLAC 16-bit/44.1kHz`; `FLAC 44.1kHz` when the header was unreadable; lossy shows TagLib's average bitrate, VBR too. */
fun techLabel(t: Track): String = when {
    t.codec !in LOSSLESS -> if (t.bitrate > 0) "${t.codec} ${t.bitrate}k" else t.codec
    t.bits != null -> "${t.codec} ${t.bits}-bit/${khz(t.sampleRate)}"
    else -> "${t.codec} ${khz(t.sampleRate)}"
}

/**
 * The album's label: its most common codec (a tie goes to the first track's). Lossy codecs show that codec's average
 * bitrate (`OPUS 192k`), lossless ones their most common full label (decision 14, amended 2026-11-09).
 */
fun albumLabel(tracks: List<Track>): String {
    val codecs = tracks.groupingBy { it.codec }.eachCount()
    val codec = tracks.maxBy { codecs.getValue(it.codec) }.codec // maxBy keeps the first of equal maxima
    val same = tracks.filter { it.codec == codec }
    if (codec !in LOSSLESS) {
        val kbps = same.filter { it.bitrate > 0 }.map { it.bitrate }.average()
        return if (kbps.isNaN()) codec else "$codec ${kbps.roundToInt()}k"
    }
    val labels = same.map(::techLabel)
    val counts = labels.groupingBy { it }.eachCount()
    return labels.maxBy { counts.getValue(it) }
}

/** The grey per-track line: only for another codec, or a lossless track whose format differs. Lossy bitrates live in `info`. */
fun trackLabel(t: Track, album: String): String? {
    val label = techLabel(t)
    return when {
        t.codec != album.substringBefore(' ') -> label
        t.codec in LOSSLESS && label != album -> label
        else -> null
    }
}

/** `3:57`, `42:39`, `1:02:03`. */
fun duration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** `[FLAC 16-bit/44.1kHz] · 3 pistas · 0:15 · rock` (SPEC 5.3). */
fun albumHeader(a: Album): String = listOfNotNull(
    "[${albumLabel(a.tracks)}]",
    if (a.tracks.size == 1) "1 pista" else "${a.tracks.size} pistas",
    duration(a.tracks.sumOf { it.durationMs }),
    a.genres.joinToString(", ").ifEmpty { null },
).joinToString(" · ")

fun channels(n: Int): String = when (n) {
    1 -> "mono"
    2 -> "estéreo"
    else -> "$n canales"
}

/** `indexando 1.234/5.012` (decision 10). */
fun scanning(done: Int, total: Int): String = String.format(ES_CL, "indexando %,d/%,d", done, total)

/** ponytail: columns at 24 sp on the 393 dp phone (JetBrains Mono ≈ 0.6 em); re-measure on another phone. */
const val PATH_COLS = 23

/** `spindle › artistas › ensayo uno`, trimmed from the left (`… › ensayo uno`) to fit [cols]. */
fun breadcrumb(path: List<String>, cols: Int = PATH_COLS): String {
    val parts = listOf("spindle") + path
    for (i in parts.indices) {
        val s = (if (i == 0) parts else listOf("…") + parts.drop(i)).joinToString(" › ")
        if (s.length <= cols) return s
    }
    return "… › " + parts.last() // still too long: the UI cuts the end with …
}

/** The `info` view (decision 4). Lowercase except `ruta`, a file name (decision 5). */
fun info(t: Track, album: Album?, root: File): List<Pair<String, String>> = listOfNotNull(
    "título" to t.title.lowercase(),
    "artista" to t.artist.lowercase(),
    "álbum" to (t.album + (t.year?.let { " ($it)" } ?: "")).lowercase(),
    t.trackNo?.let { n -> "pista" to "$n/${album?.tracks?.size ?: "?"}" + (t.discNo?.let { " · disco $it" } ?: "") },
    t.genreList.takeIf { it.isNotEmpty() }?.let { "género" to it.joinToString(", ") },
    t.composer?.let { "compositor" to it.lowercase() },
    "formato" to "${techLabel(t)} · ${channels(t.channels)}",
    "duración" to duration(t.durationMs),
    "ruta" to File(t.path).relativeTo(root).invariantSeparatorsPath,
)
