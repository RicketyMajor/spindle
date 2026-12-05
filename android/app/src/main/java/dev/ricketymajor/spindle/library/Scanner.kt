package dev.ricketymajor.spindle.library

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

sealed interface ScanState {
    /** Before this process's first scan ends. */
    data object Waiting : ScanState
    data class Running(val done: Int, val total: Int) : ScanState
    data object Done : ScanState
}

/** Indexes [root] into [dao]: only new or changed files are read, and the index changes once, at the end. */
class Scanner(private val root: File, private val dao: TrackDao) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Waiting)
    val state: StateFlow<ScanState> = _state
    private val mutex = Mutex()
    @Volatile private var lastScanAt = 0L

    /** On open, and when coming back after 10 minutes (SPEC 5.9). */
    fun scanIfStale(scope: CoroutineScope) {
        val stale = lastScanAt == 0L || SystemClock.elapsedRealtime() - lastScanAt > STALE_MS
        if (stale && !mutex.isLocked) scope.launch { scan() }
    }

    /** [full] re-reads every file (`:reindexar`). ponytail: one thread, ~17 s for 5,000 files at TagLib's 3.3 ms; `Dispatchers.IO.limitedParallelism(4)` if F1's < 60 s check fails. */
    suspend fun scan(full: Boolean = false) {
        mutex.withLock { withContext(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            var mark = t0
            fun lap(): Long = SystemClock.elapsedRealtime().let { now -> (now - mark).also { mark = now } }
            try {
                // Phases timed apart for Task 19 (unchanged rescan > 3 s); measure before optimizing.
                val found = findAudioFiles(root)
                val walkMs = lap()
                val files = found.map(::stampOf)
                val statMs = lap()
                val indexed = dao.stamps()
                val dbMs = lap()
                val plan = planScan(files, indexed, full)
                val diffMs = lap()
                var errors = 0
                val read = plan.toRead.mapIndexed { i, stamp ->
                    if (i % 50 == 0) _state.value = ScanState.Running(i, plan.toRead.size)
                    val file = File(stamp.path)
                    val raw = readTags(file)
                    if (raw == null) errors++
                    toTrack(root, stamp, raw, readAudioHeader(file))
                }
                val readMs = lap()
                if (read.isNotEmpty() || plan.toDelete.isNotEmpty()) dao.apply(read, plan.toDelete)
                val writeMs = lap()
                // Counts and timings only, never titles or paths.
                Log.i(
                    TAG,
                    "scan archivos=${files.size} leídos=${read.size} borrados=${plan.toDelete.size} errores=$errors " +
                        "ms=${SystemClock.elapsedRealtime() - t0} walk=$walkMs stat=$statMs db=$dbMs diff=$diffMs read=$readMs write=$writeMs",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "scan falló: ${e.javaClass.simpleName}") // the next scan retries; never crash over the index
            } finally {
                lastScanAt = SystemClock.elapsedRealtime()
                _state.value = ScanState.Done
            }
        } }
    }

    private companion object {
        const val TAG = "SpindleScan"
        const val STALE_MS = 10 * 60_000L
    }
}
