package dev.ricketymajor.spindle.userdata

import java.io.File

/** A read-only M3U8 list (design listas, ADR-011): one entry per non-comment line, null when it can't be a library track. */
data class Playlist(val name: String, val entries: List<String?>)

private val EXT = Regex("""\.m3u8?$""", RegexOption.IGNORE_CASE)
private val DRIVE = Regex("^[A-Za-z]:/")

/** `.m3u8`/`.m3u`, but not Syncthing's conflict copies or temporary files. */
fun isListFile(fileName: String): Boolean =
    EXT.containsMatchIn(fileName) && "sync-conflict" !in fileName &&
        !fileName.startsWith(".syncthing.") && !fileName.startsWith("~syncthing~")

/** Text-only `.`/`..` handling (same on the Windows JVM and Android). Null when `..` climbs above the prefix. */
private fun normalize(path: String): String? {
    val prefix = path.substringBefore('/') // "" for "/storage/…", "C:" for "C:/…"
    val out = ArrayList<String>()
    for (part in path.substringAfter('/').split('/')) when (part) {
        "", "." -> Unit
        ".." -> if (out.isEmpty()) return null else out.removeAt(out.lastIndex)
        else -> out.add(part)
    }
    return prefix + "/" + out.joinToString("/")
}

fun resolveM3u(text: String, listDir: String, libraryRoot: String): List<String?> {
    val root = libraryRoot.trimEnd('/') + "/"
    return text.removePrefix("\uFEFF").lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { line ->
            val entry = line.replace('\\', '/')
            val path = when {
                "://" in entry -> null
                entry.startsWith("/") || DRIVE.containsMatchIn(entry) -> normalize(entry)
                else -> normalize(listDir.trimEnd('/') + "/" + entry)
            }
            path?.takeIf { it.startsWith(root) }
        }
        .toList()
}

/** List names (file name without extension); empty on any failure, never throws (design listas § Lectura). */
fun listNames(dir: File, onError: (Exception) -> Unit = {}): List<String> = try {
    dir.listFiles().orEmpty().filter { it.isFile && isListFile(it.name) }.map { it.name.replace(EXT, "") }
} catch (e: Exception) {
    onError(e)
    emptyList()
}

fun readList(dir: File, name: String, libraryRoot: String, onError: (Exception) -> Unit = {}): Playlist = try {
    val file = dir.listFiles().orEmpty().firstOrNull { it.isFile && isListFile(it.name) && it.name.replace(EXT, "") == name }
    Playlist(name, file?.let { resolveM3u(it.readText(Charsets.UTF_8), dir.invariantSeparatorsPath, libraryRoot) }.orEmpty())
} catch (e: Exception) {
    onError(e)
    Playlist(name, emptyList())
}
