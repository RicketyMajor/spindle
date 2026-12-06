package dev.ricketymajor.spindle.library

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** SPEC 5.9. */
val AUDIO_EXTENSIONS = setOf("flac", "mp3", "opus", "ogg", "m4a", "wav")

/**
 * Audio under [root] with size and date, skipping dot entries (Syncthing's `.stfolder`, `.stversions`) and
 * `*.sync-conflict-*`. One attribute read per entry: on `/sdcard` (FUSE) every `File.isFile`/`length`/`lastModified`
 * is its own syscall (~0.3 ms each), which made the unchanged rescan miss 3 s (F1 Task 19).
 * Unreadable or missing folders are skipped, like `File.walkTopDown` did.
 */
fun listAudioFiles(root: File): List<FileStamp> {
    val found = ArrayList<FileStamp>()
    val start = root.toPath()
    Files.walkFileTree(start, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
            if (dir != start && dir.fileName.toString().startsWith(".")) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            val name = file.fileName.toString()
            if (attrs.isRegularFile && !name.startsWith(".") && ".sync-conflict-" !in name &&
                name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
            ) {
                found += FileStamp(file.toString(), attrs.size(), attrs.lastModifiedTime().toMillis())
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
    })
    return found
}

/** [showsProgress]: `indexando n/N` only on the first scan and on `:reindexar`; later scans are silent (decision 10). */
data class ScanPlan(val toRead: List<FileStamp>, val toDelete: List<String>, val showsProgress: Boolean)

/**
 * Reads [toRead] into tracks; also returns how many TagLib couldn't read. [progress] gets the done count every 50 files.
 * A file gone since the walk (Syncthing or beets moved it) is skipped, not indexed as a ghost row; the next scan
 * drops it from the index (F1.md § Errores y casos borde).
 */
fun readTracks(root: File, toRead: List<FileStamp>, progress: (done: Int) -> Unit = {}): Pair<List<Track>, Int> {
    var errors = 0
    val tracks = toRead.mapIndexedNotNull { i, stamp ->
        if (i % 50 == 0) progress(i)
        val file = File(stamp.path)
        val raw = readTags(file)
        if (raw == null && !file.exists()) return@mapIndexedNotNull null
        if (raw == null) errors++
        toTrack(root, stamp, raw, readAudioHeader(file))
    }
    return tracks to errors
}

/** New or changed `(size, mtime)` → read; gone → delete. [full] re-reads everything (`:reindexar`). */
fun planScan(files: List<FileStamp>, indexed: List<FileStamp>, full: Boolean = false): ScanPlan {
    val known = indexed.associateBy { it.path }
    val present = files.mapTo(HashSet()) { it.path }
    return ScanPlan(
        toRead = if (full) files else files.filter { known[it.path] != it },
        toDelete = indexed.map { it.path }.filter { it !in present },
        showsProgress = full || indexed.isEmpty(),
    )
}
