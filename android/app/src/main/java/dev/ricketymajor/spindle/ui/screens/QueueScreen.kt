package dev.ricketymajor.spindle.ui.screens

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.duration
import dev.ricketymajor.spindle.playback.NowPlaying
import dev.ricketymajor.spindle.playback.Playback
import dev.ricketymajor.spindle.ui.tui.Tui
import dev.ricketymajor.spindle.ui.tui.TuiButton
import dev.ricketymajor.spindle.ui.tui.TuiRow
import java.io.File
import kotlin.math.roundToInt

/**
 * The pending queue (answer 7): long press and drag to reorder; tap → `[quitar] [reproducir ahora]`; `[vaciar]`.
 * ponytail: rows of fixed height dragged by hand (~40 lines); `sh.calvin.reorderable` (Apache-2.0) if this gets hard.
 */
@Composable
fun QueueScreen(now: NowPlaying, catalog: Catalog, playback: Playback) {
    var open by remember { mutableStateOf<Int?>(null) }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { Tui.MinTouch.toPx() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        now.queued.forEachIndexed { i, path ->
            val t = catalog.track(path)
            Box(
                Modifier
                    .zIndex(if (dragging == i) 1f else 0f)
                    .offset { IntOffset(0, if (dragging == i) offset.roundToInt() else 0) }
                    .pointerInput(i, now.queued.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragging = i; offset = 0f; open = null },
                            onDragEnd = {
                                val to = (i + (offset / rowPx).roundToInt()).coerceIn(0, now.queued.lastIndex)
                                dragging = null
                                offset = 0f
                                if (to != i) playback.moveQueued(i, to)
                            },
                            onDragCancel = { dragging = null; offset = 0f },
                        ) { change, drag ->
                            change.consume()
                            offset += drag.y
                        }
                    },
            ) {
                TuiRow(
                    "${t?.title ?: File(path).nameWithoutExtension} · ${t?.artist.orEmpty()}".lowercase(),
                    Modifier.height(Tui.MinTouch),
                    trailing = t?.let { duration(it.durationMs) },
                    // The row sees the release before the Box's drag detector: a long press held still isn't a tap.
                    onClick = { if (dragging == null) open = if (open == i) null else i },
                )
            }
            if (open == i) Row {
                TuiButton("quitar", { open = null; playback.removeQueued(i) }, style = Tui.Detail)
                Spacer(Modifier.width(12.dp))
                TuiButton("reproducir ahora", { open = null; playback.playQueued(i) }, style = Tui.Detail)
            }
        }
        BasicText(now.afterQueue, style = Tui.Small)
        Spacer(Modifier.height(8.dp))
        TuiButton("vaciar", playback::clearQueue, style = Tui.Detail)
    }
}
