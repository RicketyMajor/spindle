package dev.ricketymajor.spindle.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.techLabel
import dev.ricketymajor.spindle.playback.NowPlaying
import dev.ricketymajor.spindle.playback.Playback
import dev.ricketymajor.spindle.ui.tui.Tui
import dev.ricketymajor.spindle.ui.tui.TuiButton
import dev.ricketymajor.spindle.ui.tui.TuiProgress
import kotlinx.coroutines.delay
import java.io.File

/**
 * The position now. Like Bare's line: it ticks once a second only while drawn and playing; withFrameMillis suspends
 * while the activity is stopped (Compose pauses the frame clock), so it never runs in the background.
 */
@Composable
fun livePosition(now: NowPlaying): Long {
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(now.playing, now.at) {
        while (now.playing) {
            withFrameMillis { tick = SystemClock.elapsedRealtime() }
            delay(1_000)
        }
    }
    if (!now.playing) return now.positionMs
    val p = now.positionMs + (tick - now.at).coerceAtLeast(0)
    return if (now.durationMs > 0) p.coerceAtMost(now.durationMs) else p
}

/** Sonando (SPEC 5.4, design § Sonando). */
@Composable
fun NowPlayingScreen(now: NowPlaying, catalog: Catalog, playback: Playback, onInfo: (String) -> Unit) {
    val t = now.track
    val album = t?.let { catalog.album(it.folder) }
    val color = if (now.playing) Tui.Accent else Tui.Secondary
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        BasicText(
            (if (now.playing) "▶ " else "‖ ") + (t?.title ?: File(now.path).nameWithoutExtension).lowercase(),
            style = Tui.Item.copy(color = color), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (t != null) BasicText(
            "  " + "${t.artist} — ${t.album}".lowercase() + (t.trackNo?.let { n -> " · $n/${album?.tracks?.size ?: "?"}" } ?: ""),
            style = Tui.Detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.padding(start = 16.dp)) { TuiProgress(livePosition(now), now.durationMs, playback::seek) }
        if (t != null) BasicText("  [${techLabel(t)}]", style = Tui.Small)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TuiButton(" ant ", playback::previous)
            TuiButton(if (now.playing) " pausa " else " seguir ", playback::toggle) // S7
            TuiButton(" sig ", playback::next)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tap("aleatorio: ${if (now.shuffle) "sí" else "no"}") { playback.setShuffle(!now.shuffle) }
            BasicText(" · ", style = Tui.Detail)
            Tap("repetir: ${now.repeat.label}", playback::cycleRepeat)
        }
        BasicText(now.despues, style = Tui.Small)
        now.error?.let { BasicText(it, style = Tui.Small) }
        Spacer(Modifier.height(16.dp))
        TuiButton("info", { onInfo(now.path) }, style = Tui.Detail)
    }
}

/** A 16 sp word that changes something when tapped, 48 dp tall. */
@Composable
private fun Tap(text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = Tui.MinTouch).clickable(onClick = onClick), contentAlignment = Alignment.CenterStart) {
        BasicText(text, style = Tui.Detail)
    }
}
