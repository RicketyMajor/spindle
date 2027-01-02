package dev.ricketymajor.spindle.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ricketymajor.spindle.library.Album
import dev.ricketymajor.spindle.library.AlbumOrder
import dev.ricketymajor.spindle.library.Catalog
import dev.ricketymajor.spindle.library.Group
import dev.ricketymajor.spindle.library.ScanState
import dev.ricketymajor.spindle.library.Track
import dev.ricketymajor.spindle.library.albumHeader
import dev.ricketymajor.spindle.library.albumLabel
import dev.ricketymajor.spindle.library.breadcrumb
import dev.ricketymajor.spindle.library.duration
import dev.ricketymajor.spindle.library.filterWords
import dev.ricketymajor.spindle.library.info
import dev.ricketymajor.spindle.library.nowText
import dev.ricketymajor.spindle.library.scanning
import dev.ricketymajor.spindle.library.search
import dev.ricketymajor.spindle.library.trackLabel
import dev.ricketymajor.spindle.playback.NowPlaying
import dev.ricketymajor.spindle.playback.PlayContext
import dev.ricketymajor.spindle.playback.Playback
import dev.ricketymajor.spindle.playback.Shelf
import dev.ricketymajor.spindle.userdata.Playlist
import dev.ricketymajor.spindle.ui.tui.Breadcrumb
import dev.ricketymajor.spindle.ui.tui.NowLine
import dev.ricketymajor.spindle.ui.tui.Tui
import dev.ricketymajor.spindle.ui.tui.TuiButton
import dev.ricketymajor.spindle.ui.tui.TuiInput
import dev.ricketymajor.spindle.ui.tui.TuiItem
import dev.ricketymajor.spindle.ui.tui.TuiRow
import java.io.File
import kotlin.random.Random

/** Every screen of the library. A stack of these is the navigation (no navigation library). */
sealed interface Screen {
    data object Root : Screen
    data object Artists : Screen
    data class ArtistAlbums(val artist: String) : Screen
    data object Albums : Screen
    data object Songs : Screen
    data object Genres : Screen
    data class GenreArtists(val genre: String) : Screen
    data class GenreAlbums(val genre: String, val artist: String) : Screen
    data class AlbumView(val folder: String) : Screen
    data class Info(val path: String) : Screen
    data object Sonando : Screen
    data object Cola : Screen
    data class RandomAlbum(val folder: String) : Screen
    data object Lists : Screen
    data class ListView(val name: String) : Screen
}

/** One row: a root menu item (20 sp), a list row (16 sp), a grey label (14 sp) or a row of `[buttons]` (16 sp). */
data class Line(
    val label: String,
    val kind: Kind = Kind.Row,
    val trailing: String? = null,
    val secondary: String? = null,
    val accent: Boolean = false, // the playing track, in amber (F2)
    val buttons: List<Pair<String, () -> Unit>> = emptyList(),
    val hold: (() -> Unit)? = null, // long press
    val open: (() -> Unit)? = null,
) {
    enum class Kind { Menu, Row, Label, Buttons }
}

/** The read-only playlists (design listas): their names, and the one open on screen (null while it loads). */
data class Lists(val names: List<String> = emptyList(), val open: Playlist? = null)

/** What rows can do besides navigating (F2). */
class Actions(
    val now: String? = null, // the playing track's path
    val play: (PlayContext, Int, Boolean?) -> Unit = { _, _, _ -> },
    val hold: (String) -> Unit = {}, // long press on a track
    val menu: String? = null, // the track whose long-press menu is open (decision 12)
    val closeMenu: () -> Unit = {},
    val playNext: (List<String>) -> Unit = {},
    val addToEnd: (List<String>) -> Unit = {},
    val queued: Int = 0, // pending queue entries: the root shows `cola (n)`
    val drawEnabled: Boolean = true, // E4: no draws after `[devolver]` until something is chosen by hand
    val draw: () -> Unit = {},
    val giveBack: () -> Unit = {},
)

/** The breadcrumb segment of each screen, lowercase (decision 5). */
fun Screen.segment(c: Catalog): String = when (this) {
    Screen.Root -> ""
    Screen.Artists -> "artistas"
    is Screen.ArtistAlbums -> artist
    Screen.Albums -> "álbumes"
    Screen.Songs -> "canciones"
    Screen.Genres -> "géneros"
    is Screen.GenreArtists -> genre
    is Screen.GenreAlbums -> artist
    is Screen.AlbumView -> c.album(folder)?.let { a -> a.title + (a.year?.let { " ($it)" } ?: "") }.orEmpty()
    is Screen.RandomAlbum -> c.album(folder)?.let { a -> a.title + (a.year?.let { " ($it)" } ?: "") }.orEmpty()
    is Screen.Info -> c.track(path)?.title.orEmpty()
    Screen.Sonando -> "sonando"
    Screen.Cola -> "cola"
    Screen.Lists -> "listas"
    is Screen.ListView -> name
}.lowercase()

/** Rows of [screen], filtered by [query] on each item's own fields (decision 8). [go] pushes a screen with a starting filter. */
fun lines(
    screen: Screen, c: Catalog, query: String, root: File, order: AlbumOrder, onOrder: () -> Unit,
    go: (Screen, String) -> Unit, actions: Actions = Actions(), lists: Lists = Lists(),
): List<Line> {
    val ctx = screen.playContext(c, query, lists.open)
    // S6: [reproducir] [aleatorio] on top, under the header
    val buttons = ctx?.let { x ->
        Line("", Line.Kind.Buttons, buttons = buildList {
            add("reproducir" to { actions.play(x, 0, false) })
            add("aleatorio" to { actions.play(x, Random.nextInt(x.paths.size), true) })
            if (screen is Screen.AlbumView || screen is Screen.ListView) add("+ cola" to { actions.addToEnd(x.paths) }) // answer 8
        })
    }
    fun trackRows(t: Track, label: String, trailing: String? = null, secondary: String? = null): List<Line> = listOf(Line(
        label, trailing = trailing, secondary = secondary, accent = t.path == actions.now,
        hold = { actions.hold(t.path) },
        open = { if (ctx != null) actions.play(ctx, ctx.paths.indexOf(t.path).coerceAtLeast(0), null) },
    )) + if (t.path != actions.menu) emptyList() else listOf(
        Line("    reproducir a continuación", Line.Kind.Label) { actions.playNext(listOf(t.path)); actions.closeMenu() },
        Line("    agregar al final de la cola", Line.Kind.Label) { actions.addToEnd(listOf(t.path)); actions.closeMenu() },
        Line("    info", Line.Kind.Label) { actions.closeMenu(); go(Screen.Info(t.path), "") },
    )
    fun mark(t: Track, otherwise: String) = if (t.path == actions.now) "▶ " else otherwise
    return when (screen) {
        Screen.Root -> if (query.isBlank()) listOf(
            Line("artistas", Line.Kind.Menu) { go(Screen.Artists, "") },
            Line("álbumes", Line.Kind.Menu) { go(Screen.Albums, "") },
            Line("canciones", Line.Kind.Menu) { go(Screen.Songs, "") },
            Line("géneros", Line.Kind.Menu) { go(Screen.Genres, "") },
        ) + listOfNotNull(
            Line("listas", Line.Kind.Menu) { go(Screen.Lists, "") }.takeIf { lists.names.isNotEmpty() },
            Line("cola (${actions.queued})", Line.Kind.Menu) { go(Screen.Cola, "") }.takeIf { actions.queued > 0 },
            if (actions.drawEnabled) Line("sacar un disco al azar", Line.Kind.Menu, open = actions.draw)
            else Line("› sacar un disco al azar", Line.Kind.Label),
        )
        else search(c, query).let { found ->
            if (found.isEmpty) listOf(Line("sin resultados", Line.Kind.Label)) else buildList {
                // Decision 9: artistas → álbumes → canciones, 3 each, `› ver todos (n)` keeps the query as the list's filter.
                fun <T> group(title: String, g: Group<T>, all: Screen, rows: (T) -> List<Line>) {
                    if (g.total == 0) return
                    add(Line(title, Line.Kind.Label))
                    g.top.forEach { addAll(rows(it)) }
                    if (g.total > g.top.size) add(Line("› ver todos (${g.total})") { go(all, query) })
                }
                group("artistas", found.artists, Screen.Artists) { a -> listOf(Line("› ${a.lowercase()}") { go(Screen.ArtistAlbums(a), "") }) }
                group("álbumes", found.albums, Screen.Albums) { a -> listOf(Line("› ${a.title} · ${a.albumArtist}".lowercase()) { go(Screen.AlbumView(a.folder), "") }) }
                group("canciones", found.songs, Screen.Songs) { t -> trackRows(t, mark(t, "› ") + "${t.title} · ${t.artist}".lowercase()) }
            }
        }
        Screen.Artists -> c.artists.filterWords(query, c::key, { it }).map { a ->
            Line(a.lowercase()) { go(Screen.ArtistAlbums(a), "") }
        }
        is Screen.ArtistAlbums -> listOfNotNull(buttons) + albumsByYear(c.albumsOf(screen.artist), c, query, go)
        Screen.Albums -> listOf(Line("orden: ${order.label}", Line.Kind.Label, open = onOrder)) + // decision 17
            c.albumsBy(order).filterWords(query, c::key, { it.title }).map { a ->
                Line("${a.title} · ${a.albumArtist}".lowercase()) { go(Screen.AlbumView(a.folder), "") }
            }
        Screen.Songs -> listOfNotNull(buttons) + c.songs.filterWords(query, c::key, { it.title }, { it.artist }).flatMap { t ->
            trackRows(t, mark(t, "") + "${t.title} · ${t.artist}".lowercase())
        }
        Screen.Genres -> c.genres.filterWords(query, c::key, { it }).map { g ->
            Line(g) { go(Screen.GenreArtists(g), "") }
        }
        is Screen.GenreArtists -> listOfNotNull(buttons) + c.artistsOf(screen.genre).filterWords(query, c::key, { it }).map { a ->
            Line(a.lowercase()) { go(Screen.GenreAlbums(screen.genre, a), "") }
        }
        is Screen.GenreAlbums -> albumsByYear(c.albumsOf(screen.artist, screen.genre), c, query, go)
        is Screen.AlbumView -> c.album(screen.folder)?.let { a ->
            val label = albumLabel(a.tracks)
            val discs = a.tracks.map { it.discNo ?: 1 }.distinct().size > 1
            buildList {
                add(Line(albumHeader(a), Line.Kind.Label))
                buttons?.let { add(it) }
                var disc: Int? = null
                a.tracks.filterWords(query, c::key, { it.title }).forEach { t ->
                    if (discs && (t.discNo ?: 1) != disc) {
                        disc = t.discNo ?: 1
                        add(Line("disco $disc", Line.Kind.Label))
                    }
                    val n = t.trackNo?.toString() ?: ""
                    val number = if (t.path == actions.now) "▶$n".padStart(2) else n.padStart(2)
                    addAll(trackRows(
                        t, "$number  ${t.title.lowercase()}",
                        trailing = duration(t.durationMs),
                        secondary = trackLabel(t, label)?.let { "[$it]" }, // decision 14
                    ))
                }
            }
        }.orEmpty()
        Screen.Lists -> c.sortNames(lists.names).filterWords(query, c::key, { it }).map { n ->
            Line(n) { go(Screen.ListView(n), "") }
        }
        is Screen.ListView -> lists.open?.takeIf { it.name == screen.name }?.let { l ->
            val tracks = l.tracks(c)
            val missing = l.missing(c)
            buildList {
                add(Line((if (tracks.size == 1) "1 pista" else "${tracks.size} pistas") + " · " + duration(tracks.sumOf { it.durationMs }), Line.Kind.Label))
                if (missing > 0) add(Line(if (missing == 1) "1 entrada no está en la biblioteca" else "$missing entradas no están en la biblioteca", Line.Kind.Label))
                buttons?.let { add(it) }
                tracks.filterWords(query, c::key, { it.title }, { it.artist }).forEach { t ->
                    addAll(trackRows(t, mark(t, "") + "${t.title} · ${t.artist}".lowercase()))
                }
            }
        }.orEmpty()
        is Screen.RandomAlbum -> c.album(screen.folder)?.let { a ->
            listOf(
                Line(albumHeader(a), Line.Kind.Label),
                Line("", Line.Kind.Buttons, buttons = listOf(
                    "poner" to { ctx?.let { actions.play(it, 0, false) } },
                    "devolver" to actions.giveBack,
                )),
            ) + a.tracks.flatMap { t -> trackRows(t, "${(t.trackNo?.toString() ?: "").padStart(2)}  ${t.title.lowercase()}", trailing = duration(t.durationMs)) }
        }.orEmpty()
        is Screen.Info -> c.track(screen.path)?.let { t ->
            info(t, c.album(t.folder), root).map { (k, v) -> Line(k.padEnd(11) + " " + v) }
        }.orEmpty()
        Screen.Sonando, Screen.Cola -> emptyList()
    }
}

/** `2019  señales`: an artist's albums, by year. */
private fun albumsByYear(albums: List<Album>, c: Catalog, query: String, go: (Screen, String) -> Unit) =
    albums.filterWords(query, c::key, { it.title }).map { a ->
        Line("${a.year?.toString() ?: "    "}  ${a.title.lowercase()}") { go(Screen.AlbumView(a.folder), "") }
    }

@Composable
fun LibraryScreen(
    hasAccess: Boolean, root: File, catalog: Catalog?, scan: ScanState, now: NowPlaying?, playback: Playback,
    onRequestAccess: () -> Unit, onReindex: () -> Unit, openNow: Int = 0,
) {
    // ponytail: the manifest's configChanges keeps both across rotation/theme/font; after process death both reset
    // together (a saved filter over a reset stack turned the root into a search). rememberSaveable both if that bites.
    val stack = remember { mutableStateListOf<Screen>(Screen.Root) }
    var query by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf<String?>(null) }
    val go: (Screen, String) -> Unit = { screen, filter -> stack.add(screen); query = filter; menu = null }
    val prefs = LocalContext.current.getSharedPreferences("spindle", Context.MODE_PRIVATE)
    var order by remember { mutableStateOf(AlbumOrder.entries.getOrElse(prefs.getInt("orden_albumes", 0)) { AlbumOrder.TITLE }) }
    val onOrder = {
        order = order.next()
        prefs.edit().putInt("orden_albumes", order.ordinal).apply()
    }
    val shelf = remember { Shelf(Random.Default, returned = prefs.getBoolean("disco_devuelto", false)) }
    var drawEnabled by remember { mutableStateOf(!shelf.returned) }
    fun shelfChanged() {
        drawEnabled = !shelf.returned
        prefs.edit().putBoolean("disco_devuelto", shelf.returned).apply()
    }
    val giveBack = {
        shelf.giveBack()
        shelfChanged()
        if (stack.last() is Screen.RandomAlbum) stack.removeAt(stack.lastIndex)
    }
    val actions = Actions(
        now = now?.path, menu = menu,
        play = { x, from, sh -> shelf.chosenByHand(); shelfChanged(); playback.play(x, from, sh) },
        drawEnabled = drawEnabled,
        draw = { catalog?.let { c -> shelf.draw(c.albums)?.let { go(Screen.RandomAlbum(it.folder), "") } } },
        giveBack = giveBack,
        hold = { p -> menu = if (menu == p) null else p }, closeMenu = { menu = null },
        playNext = playback::playNext, addToEnd = playback::addToEnd, queued = now?.queued?.size ?: 0,
    )
    // Decision 8: Back clears the filter first, then goes up; at the root it leaves the app.
    BackHandler(enabled = query.isNotEmpty() || stack.size > 1) {
        menu = null
        val top = stack.last()
        if (query.isEmpty() && top is Screen.RandomAlbum && now?.track?.folder != top.folder) { // S8: Back = `[devolver]`, unless it was put on
            giveBack()
            return@BackHandler
        }
        if (query.isNotEmpty()) query = "" else stack.removeAt(stack.lastIndex) // not removeLast(): Java 21 API, missing on SDK 34
    }
    LaunchedEffect(openNow) {
        if (openNow > 0 && stack.last() != Screen.Sonando) stack.add(Screen.Sonando)
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Tui.Background)
            .safeDrawingPadding() // system bars + IME (edge-to-edge)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Breadcrumb(breadcrumb(if (catalog == null) emptyList() else stack.drop(1).map { it.segment(catalog) }))
        if (scan is ScanState.Running) BasicText(scanning(scan.done, scan.total), style = Tui.Small)
        Spacer(Modifier.height(12.dp))
        when {
            !hasAccess -> {
                BasicText("spindle necesita acceso a todos los archivos para leer tu biblioteca.", style = Tui.Small)
                Spacer(Modifier.height(8.dp))
                TuiButton("conceder acceso", onRequestAccess)
            }
            !root.isDirectory -> BasicText("no hay biblioteca en Music/Spindle/Biblioteca", style = Tui.Small)
            catalog == null -> Unit // the index is loading
            catalog.songs.isEmpty() && scan == ScanState.Done -> BasicText("la biblioteca está vacía", style = Tui.Small)
            else -> {
                val screen = stack.last()
                if (screen == Screen.Sonando) {
                    if (now != null) NowPlayingScreen(now, catalog, playback, onInfo = { go(Screen.Info(it), "") })
                    else BasicText("nada suena", style = Tui.Small)
                    return@Column
                }
                val fixedLine: @Composable () -> Unit = { // decision 2: every screen but sonando
                    if (now != null) {
                        val title = now.track?.title ?: File(now.path).nameWithoutExtension
                        NowLine(nowText(title, now.track?.artist.orEmpty(), now.playing), duration(livePosition(now)), now.playing) {
                            go(Screen.Sonando, "")
                        }
                    }
                }
                if (screen == Screen.Cola) {
                    Column(Modifier.weight(1f)) {
                        if (now != null && now.queued.isNotEmpty()) QueueScreen(now, catalog, playback)
                        else BasicText("la cola está vacía", style = Tui.Small)
                    }
                    fixedLine()
                    return@Column
                }
                val rows = remember(screen, catalog, query, order, now?.path, menu, now?.queued?.size, drawEnabled) {
                    if (screen == Screen.Root && query.startsWith(":")) {
                        // Decision 10: typed commands, like Bare's `:`.
                        listOf(":reindexar").filter { it.startsWith(query.trim()) }.map { cmd ->
                            Line(cmd) { query = ""; onReindex() }
                        }
                    } else {
                        lines(screen, catalog, query, root, order, onOrder, go, actions)
                    }
                }
                LazyColumn(Modifier.weight(1f)) { items(rows) { LineView(it) } }
                fixedLine()
                TuiInput(
                    value = query,
                    onValueChange = { query = it },
                    onEnter = { rows.firstOrNull { it.kind != Line.Kind.Label && it.open != null }?.open?.invoke() },
                    hint = if (screen == Screen.Root) "escribe para buscar" else null,
                )
            }
        }
    }
}

@Composable
private fun LineView(line: Line) = when (line.kind) {
    Line.Kind.Menu -> TuiItem(line.label, Modifier.fillMaxWidth(), line.open)
    Line.Kind.Label -> BasicText(
        line.label,
        Modifier.padding(top = 8.dp).then(
            line.open?.let { Modifier.heightIn(min = Tui.MinTouch).clickable(onClick = it) } ?: Modifier,
        ),
        style = Tui.Small,
    )
    Line.Kind.Row -> TuiRow(
        line.label, trailing = line.trailing, secondary = line.secondary, accent = line.accent,
        onClick = line.open, onLongClick = line.hold,
    )
    Line.Kind.Buttons -> Row {
        line.buttons.forEach { (label, action) -> TuiButton(label, action, Modifier.padding(end = 12.dp), style = Tui.Detail) }
    }
}
