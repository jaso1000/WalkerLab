package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.LibItem
import com.jaso1000.walkerlab.data.TmdbItem
import com.jaso1000.walkerlab.data.poster
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/** The menu for a Discover title (hold it, or hold OK). `added` is a title of the library already. */
fun titleMenu(app: AppState, nav: Nav, sheets: Sheets, type: String, id: Int, title: String) {
    val kind = if (type == "movie") Kind.MOVIE else Kind.TV
    val have = app.library.find(type, id)
    sheets.menu(title, buildList {
        add(Act("Open", icon = Ion.informationCircleOutline) { nav.go(Screen.Title(type, id)) })
        if (have != null) add(Act("Open in Library", icon = serviceIcon(kind), tint = kind.tint) { nav.go(Screen.Item(kind, have.id)) })
        else if (app.arr(kind) != null) add(Act("Add to ${kind.label}", icon = Ion.add, tint = kind.tint) { quickAdd(app, sheets, type, id, title) })
    })
}

/** Adds a title with the usual choices, asking only what has no usual answer: whether to keep it or stream it. */
fun quickAdd(app: AppState, sheets: Sheets, type: String, id: Int, title: String) {
    fun go(stream: Boolean) { app.act("Added “$title”") { app.library.quickAdd(type, id, stream) } }
    if (!app.library.streaming.on) { go(false); return }
    sheets.menu("Add “$title”", listOf(
        Act("Keep", "Download a copy to your library", Ion.downloadOutline) { go(false) },
        Act("Stream", "Play it from Usenet, using no disk space", Ion.cloudOutline, C.info) { go(true) },
    ))
}

fun serviceIcon(k: Kind) = when (k) { Kind.TV -> Ion.tvOutline; Kind.MOVIE -> Ion.filmOutline; Kind.MUSIC -> Ion.musicalNotesOutline }
val Kind.tint get() = when (this) { Kind.TV -> C.sonarr; Kind.MOVIE -> C.accent; Kind.MUSIC -> C.lidarr }

/** A Discover title as a poster, marked with how it stands in the library. */
@Composable
fun TitleCard(app: AppState, nav: Nav, t: TmdbItem, type: String, rowKey: String, subtitle: String? = null, initial: Boolean = false, width: Dp = posterWidth(LocalTv.current), onHero: (HeroTarget) -> Unit = {}) {
    val sheets = LocalSheets.current
    // Read so the mark changes with the library.
    val movies by app.library.movies.collectAsState(); val shows by app.library.shows.collectAsState(); val gone by app.library.deleted.collectAsState(); val tags by app.library.tags.collectAsState()
    val mark = androidx.compose.runtime.remember(movies, shows, gone, tags, t.id, type) { app.library.standing(type, t.id).mark() }
    PosterCard(
        t.label, Img.poster(t.posterPath), subtitle, rating = t.voteAverage, mark = mark, width = width, memoryKey = "$rowKey-$type-${t.id}", initial = initial,
        onFocus = { onHero(HeroTarget(type, t.id)) }, onLongClick = { titleMenu(app, nav, sheets, type, t.id, t.label) },
    ) { nav.go(Screen.Title(type, t.id)) }
}

/** A title of the library as a poster. */
@Composable
fun LibraryCard(app: AppState, nav: Nav, kind: Kind, i: LibItem, rowKey: String, initial: Boolean = false, width: Dp = posterWidth(LocalTv.current), subtitle: String? = null, onHero: (HeroTarget) -> Unit = {}) {
    val shows by app.library.shows.collectAsState(); val tags by app.library.tags.collectAsState()
    val tmdb = androidx.compose.runtime.remember(shows, i) { if (kind == Kind.TV) shows.entries.find { it.value.id == i.id }?.key else i.tmdbId.takeIf { it > 0 } }
    val mark = androidx.compose.runtime.remember(tags, i) { app.library.standing(kind, i).mark() }
    PosterCard(
        i.name, picture(app, kind, i), subtitle ?: i.year.takeIf { it > 0 && (LocalTv.current || i.rating == null) }?.toString(), rating = i.rating, mark = mark, width = width, memoryKey = "$rowKey-${kind.name}-${i.id}", initial = initial,
        onFocus = { if (tmdb != null && kind != Kind.MUSIC) onHero(HeroTarget(kind.tmdb, tmdb)) },
    ) { nav.go(Screen.Item(kind, i.id)) }
}
fun picture(app: AppState, kind: Kind, i: LibItem): String? = if (kind == Kind.MUSIC) app.arr(kind)?.picture(i.images, "poster", i.id) else i.images.poster()

/** Scrolls so the focused card sits a set distance from the start (rows glide under the remote). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberSnap(before: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { before.toPx() }
    return remember(px) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                // Anything taller than the list just goes to the top.
                if (size + px > containerSize) offset else offset - px
        }
    }
}

/**
 * For TV pages with a title at the top: whatever fits on the first screenful (with the words under it)
 * keeps the page at its very start, so the title stays in view. Below that, what has focus sits
 * `before` from the top.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberPageSnap(list: LazyListState, before: Dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(list, density) {
        val px = with(density) { before.toPx() }
        val words = with(density) { 60.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val info = list.layoutInfo
                val first = info.visibleItemsInfo.firstOrNull()?.takeIf { it.index == 0 }
                if (first != null) {
                    val scrolled = -first.offset
                    val at = offset + scrolled // where it is on the page
                    if (at + size + words <= containerSize) return -scrolled.toFloat()
                    // A top too tall for the screen: only as far down as it takes.
                    if (at < info.beforeContentPadding + first.size) return minOf(at + size + words - containerSize, at) - scrolled
                }
                return if (size + px > containerSize) offset else offset - px
            }
        }
    }
}

/**
 * TV's usual way of scrolling: only as far as needed, but leaving room for the words under a card
 * (only its picture takes focus) and a little of what comes before.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberRoomy(): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density) {
        val before = with(density) { 40.dp.toPx() }
        val after = with(density) { 84.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
                before + size + after > containerSize || offset < before -> offset - before
                offset + size + after > containerSize -> offset + size + after - containerSize
                else -> 0f
            }
        }
    }
}

/** How many posters fit across, and how wide each is. Fixed size on TV, stretched to fit elsewhere. */
data class GridFit(val columns: Int, val width: Dp, val gap: Dp)
fun gridFit(available: Dp, tv: Boolean): GridFit {
    val gap = if (tv) 18.dp else 12.dp
    val inner = available - (if (tv) SIDE_TV else SIDE_PHONE) * 2
    val n = if (tv) ((inner + gap) / (posterWidth(true) + gap)).toInt().coerceAtLeast(1) else ((inner + gap) / (108.dp + gap)).toInt().coerceAtLeast(3)
    return GridFit(n, if (tv) posterWidth(true) else (inner - gap * (n - 1)) / n, gap)
}

/** One line of a poster grid. */
@Composable
fun <T> GridLine(items: List<T>, fit: GridFit, cell: @Composable (T) -> Unit) {
    Row(Modifier.padding(start = side(), end = side(), bottom = if (LocalTv.current) 20.dp else 16.dp), Arrangement.spacedBy(fit.gap)) { items.forEach { cell(it) } }
}
