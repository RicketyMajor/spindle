package dev.ricketymajor.spindle.playback

import dev.ricketymajor.spindle.userdata.writeAtomic
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

@Serializable
data class SavedPlayback(val version: Int = 1, val queue: QueueState, val positionMs: Long)

/** `files/sonando.json` (ADR-009): the model and the position, written atomically. */
class Saved(private val file: File, private val onError: (Exception) -> Unit = {}) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Null or an empty model deletes the file: nothing to resume. */
    fun write(s: SavedPlayback?) {
        if (s == null || s.queue.items.isEmpty()) {
            file.delete()
            return
        }
        try {
            writeAtomic(file, json.encodeToString(SavedPlayback.serializer(), s).toByteArray())
        } catch (e: IOException) { // disk full: the old file stays; thrown, it would crash a coroutine or onDestroy
            onError(e)
        }
    }

    /** Null when there's nothing usable. A file that can't be read is deleted and Spindle starts empty (design § Errores). */
    fun read(exists: (String) -> Boolean): SavedPlayback? {
        if (!file.exists()) return null
        val s = try {
            json.decodeFromString(SavedPlayback.serializer(), file.readText())
        } catch (e: Exception) {
            file.delete()
            return null
        }
        return s.keepOnly(exists)
    }
}

/** Drops paths no longer in the index. If the current one went, the next survivor plays from 0:00. */
fun SavedPlayback.keepOnly(exists: (String) -> Boolean): SavedPlayback? {
    val kept = queue.items.withIndex().filter { exists(it.value.path) }
    if (kept.isEmpty()) return null
    val same = kept.indexOfFirst { it.index == queue.index }
    val index = if (same >= 0) same else kept.indexOfFirst { it.index > queue.index }.takeIf { it >= 0 } ?: kept.lastIndex
    return copy(queue = queue.copy(items = kept.map { it.value }, index = index), positionMs = if (same >= 0) positionMs else 0)
}
