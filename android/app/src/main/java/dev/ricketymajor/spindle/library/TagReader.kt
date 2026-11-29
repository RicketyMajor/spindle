package dev.ricketymajor.spindle.library

import android.os.ParcelFileDescriptor
import com.kyant.taglib.TagLib
import java.io.File

/** Tags and audio properties from TagLib (ADR-005), without pictures. Null if TagLib can't read the file. */
fun readTags(file: File): RawTags? = runCatching {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        // PixelPlayer's pattern: TagLib takes ownership of a detached duplicate fd.
        val props = TagLib.getAudioProperties(pfd.dup().detachFd())
        val meta = TagLib.getMetadata(pfd.dup().detachFd(), false)
        RawTags(
            tags = meta?.propertyMap.orEmpty().mapValues { it.value.toList() },
            durationMs = props?.length?.toLong() ?: 0L,
            bitrate = props?.bitrate ?: 0,
            sampleRate = props?.sampleRate ?: 0,
            channels = props?.channels ?: 0,
        )
    }
}.getOrNull()
