package dev.ricketymajor.spindle.library

import java.io.File

/** SPEC 5.9. */
val AUDIO_EXTENSIONS = setOf("flac", "mp3", "opus", "ogg", "m4a", "wav")

/** Audio under [root], skipping dot entries (Syncthing's `.stfolder`, `.stversions`) and `*.sync-conflict-*`. */
fun findAudioFiles(root: File): List<File> = root.walkTopDown()
    .onEnter { it == root || !it.name.startsWith(".") }
    .filter {
        it.isFile && !it.name.startsWith(".") && ".sync-conflict-" !in it.name && it.extension.lowercase() in AUDIO_EXTENSIONS
    }
    .toList()

fun stampOf(file: File) = FileStamp(file.path, file.length(), file.lastModified())

/** [findAudioFiles] with sizes and dates. The scanner calls the two halves apart to time them. */
fun listAudioFiles(root: File): List<FileStamp> = findAudioFiles(root).map(::stampOf)

data class ScanPlan(val toRead: List<FileStamp>, val toDelete: List<String>)

/** New or changed `(size, mtime)` → read; gone → delete. [full] re-reads everything (`:reindexar`). */
fun planScan(files: List<FileStamp>, indexed: List<FileStamp>, full: Boolean = false): ScanPlan {
    val known = indexed.associateBy { it.path }
    val present = files.mapTo(HashSet()) { it.path }
    return ScanPlan(
        toRead = if (full) files else files.filter { known[it.path] != it },
        toDelete = indexed.map { it.path }.filter { it !in present },
    )
}
