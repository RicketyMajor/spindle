package dev.ricketymajor.spindle.userdata

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * `Datos/escuchas.tsv` (SPEC 4.3, ADR-009): one `date<TAB>key` line per counted play, appended and fsynced, **never
 * rewritten**: no error can erase the history. A line that can't be written waits in memory and goes out with the next.
 */
class PlayLog(
    private val file: File,
    private val now: () -> String = ::isoNow,
    private val onError: (Exception) -> Unit = {},
) {
    private val pending = mutableListOf<String>()

    @Synchronized
    fun add(key: String) {
        pending += "${now()}\t$key\n"
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).use { out ->
                while (pending.isNotEmpty()) {
                    out.write(pending[0].toByteArray())
                    pending.removeAt(0)
                }
                out.fd.sync()
            }
        } catch (e: IOException) {
            onError(e)
        }
    }
}

/** `2026-11-11T22:41:00-03:00`. */
fun isoNow(): String = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
