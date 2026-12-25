@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.CATEGORY_LABELS
import com.jaso1000.walkerlab.data.Filters
import com.jaso1000.walkerlab.data.HOME_GENRES
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.LibItem
import com.jaso1000.walkerlab.data.Music
import com.jaso1000.walkerlab.data.Named
import com.jaso1000.walkerlab.data.TmdbItem
import com.jaso1000.walkerlab.data.category
import com.jaso1000.walkerlab.data.releaseLabel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TABS = listOf("all" to "All", "movie" to "Movies", "tv" to "TV Shows", "music" to "Music")

private class Rows(val titles: Map<String, List<TmdbItem>>, val services: List<Named>, val studios: List<Named>)
private class MusicRows(val top: List<String>, val new: List<Triple<String, String, String?>>, val genres: List<String>)

/** Back from further down a TV page goes to its first card; only from there does it leave the page. */
@Composable
fun BackToTop(first: String?, list: LazyListState, row: LazyListState? = null) {
    val memory = LocalFocusMemory.current
    val scope = rememberCoroutineScope()
    BackHandler(LocalTv.current && first != null && memory.key != null && memory.key != first) {
        scope.launch {
            list.scrollToItem(0); row?.scrollToItem(0)
            // The card needs a moment to be there.
            repeat(12) { delay(25); if (runCatching { memory.cards[first]?.requestFocus() }.getOrNull() == true) return@launch }
            memory.key = first // never keep someone here over a card that won't take focus
        }
    }
}

@Composable
fun DiscoverScreen(app: AppState, nav: Nav) {
    val tv = LocalTv.current
    val setup by app.setup.collectAsState()
    if (setup.configs["tmdb"] == null || !setup.isOn("tmdb")) {
        SectionPage(app, "discover") { NotSetUp(nav, "tmdb", "Discover") }
        return
    }
    LaunchedEffect(setup.active) { app.library.loadForDiscover(); if (app.arr(Kind.MUSIC) != null) runCatching { app.library.load(Kind.MUSIC) } }
    if (tv) {
        var tab by keep("tab") { mutableStateOf("all") }
        var hero by remember { mutableStateOf<HeroTarget?>(null) }
        // The banner is behind the rows, and the tabs sit above both.
        Box(Modifier.fillMaxSize()) {
            if (tab != "music") Hero(app, hero)
            Column(Modifier.fillMaxSize()) {
                Tabs(TABS.filter { it.first != "music" || app.svc("lastfm") != null }, tab, C.green) { tab = it; hero = null }
                key(tab) { if (tab == "music") MusicTab(app, nav) else TitleTab(app, nav, tab) { hero = it } }
            }
        }
        return
    }
    SectionPage(app, "discover") {
        val tabs = TABS
        // Looks like the search page's field, and opens it.
        Focusable(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), zoom = 1f, shape = RoundedCornerShape(10.dp), onClick = { nav.go(Screen.Search()) }) {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().height(48.dp).background(C.surface).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ion.search, 18.dp, C.textSecondary, label = "Search"); Text("Search movies & TV shows", color = C.textMuted, fontSize = 16.sp) }
        }
        TabPages(tabs.map { it.second }, C.green, refresh = false) { i -> if (tabs[i].first == "music") MusicTab(app, nav) else TitleTab(app, nav, tabs[i].first) {} }
    }
}

@Composable
private fun TitleTab(app: AppState, nav: Nav, media: String, onHero: (HeroTarget) -> Unit) {
    val tv = LocalTv.current
    val region by app.region.collectAsState()
    val rows = rememberLoad("rows-$media", region) {
        coroutineScope {
            val names = listOf("trending", "popular", "upcoming") + if (media == "movie") listOf("recent") else emptyList()
            val titles = names.map { c -> c to async { runCatching { app.tmdb.category(c, media, 1).items.filter { it.posterPath != null }.take(20) } } }
            val services = async { runCatching { app.tmdb.providers(media.takeIf { it != "all" }, region) }.getOrDefault(emptyList()) }
            val studios = async { if (media == "tv") emptyList() else runCatching { app.tmdb.studios() }.getOrDefault(emptyList()) }
            val got = titles.map { (c, r) -> c to r.await() }
            // Only when nothing at all came is it worth saying what went wrong.
            if (got.all { it.second.isFailure }) throw got.first().second.exceptionOrNull()!!
            Rows(got.associate { (c, r) -> c to r.getOrDefault(emptyList()) }, services.await(), studios.await())
        }
    }
    val library by app.library.items.collectAsState()
    val recent = remember(library, media) {
        listOf(Kind.MOVIE, Kind.TV).filter { media == "all" || it.tmdb == media }.flatMap { k -> library[k].orEmpty().map { k to it } }.sortedByDescending { it.second.added ?: "" }.take(15)
    }
    val r = rows.value
    if (r == null && recent.isEmpty()) { Ready(rows) {}; return }
    val list = rememberLazyListState()
    val firstRow = rememberLazyListState()
    val lead = recent.firstOrNull()?.let { (k, i) -> "recent-${k.name}-${i.id}" } ?: r?.titles?.get("trending")?.firstOrNull()?.let { "trending-${it.typeOr(media)}-${it.id}" }
    BackToTop(lead, list, firstRow)
    val shows by app.library.shows.collectAsState()
    // The banner starts on the first card, before anything has focus.
    val opening = recent.firstOrNull()?.let { (k, i) -> if (k == Kind.MOVIE) i.tmdbId.takeIf { it > 0 }?.let { HeroTarget("movie", it) } else shows.entries.find { it.value.id == i.id }?.let { HeroTarget("tv", it.key) } }
        ?: r?.titles?.get("trending")?.firstOrNull()?.let { HeroTarget(it.typeOr(media), it.id) }
    LaunchedEffect(opening != null) { if (LocalFocusStart(list, firstRow)) opening?.let(onHero) }
    Shelves(rows, list) {
        if (recent.isNotEmpty()) item("recent") {
            MediaRow("Recently Added", recent, { (k, i) -> "${k.name}${i.id}" }, state = firstRow, onSeeAll = if (media == "all") null else ({ nav.section(if (media == "tv") "tvShows" else "movies") })) { n, (k, i) -> LibraryCard(app, nav, k, i, "recent", n == 0, onHero = onHero) }
        }
        r?.titles?.forEach { (c, items) ->
            if (items.isNotEmpty()) item(c) {
                MediaRow(CATEGORY_LABELS[c], items, { "${it.typeOr(media)}${it.id}" }, onSeeAll = { nav.go(Screen.Category(c, media)) }, state = if (recent.isEmpty() && c == "trending") firstRow else rememberLazyListState()) { n, t ->
                    TitleCard(app, nav, t, t.typeOr(media), c, if (c == "upcoming") releaseLabel(t.date) else null, recent.isEmpty() && c == "trending" && n == 0, onHero = onHero)
                }
            }
        }
        if (!r?.services.isNullOrEmpty()) item("services") {
            MediaRow("Streaming Services", r!!.services, { "${it.id}" }) { _, p -> LogoTile(p.name, Img.badge(p.image), false, "service-${p.id}") { nav.go(Screen.Category("popular", media, p.name, Filters(providers = listOf(p)))) } }
        }
        if (!r?.studios.isNullOrEmpty()) item("studios") {
            MediaRow("Studios", r!!.studios, { "${it.id}" }) { _, p -> LogoTile(p.name, Img.badge(p.image), true, "studio-${p.id}") { nav.go(Screen.Category("popular", "movie", p.name, Filters(studio = p))) } }
        }
        if (r != null) item("genres") {
            MediaRow("Genres", HOME_GENRES.filter { media == "all" || (if (media == "movie") it.movie else it.tv) != null }, { it.name }) { _, g -> LogoTile(g.name, null, false, "genre-${g.name}", GENRE_ICONS[g.name]) { nav.go(Screen.Category("popular", if (media == "all") g.media else media, g.name, g.filters)) } }
        }
        else item("wait") { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { if (rows.data.error != null) Text(rows.data.error!!, color = C.textSecondary, fontSize = 14.sp) else CircularProgressIndicator(color = C.green) } }
    }
}
private fun LocalFocusStart(list: LazyListState, row: LazyListState) = list.firstVisibleItemIndex == 0 && row.firstVisibleItemIndex == 0

/** Rows down a page: on TV they glide under the banner. */
@Composable
private fun Shelves(rows: Load<*>, list: LazyListState, banner: Boolean = true, content: LazyListScope.() -> Unit) {
    if (LocalTv.current) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberSnap(48.dp), LocalShortNames provides true) {
            LazyColumn(Modifier.fillMaxSize().padding(top = if (banner) HERO_HEIGHT - 48.dp else 0.dp).fadeEdges(list, top = false).focusRestorer().focusGroup(), list, contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp), content = content)
        }
    } else Pull(rows.data.busy, rows.again) { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 10.dp, bottom = LocalClearance.current), content = content) }
}

// ---- Music ----
@Composable
private fun MusicTab(app: AppState, nav: Nav) {
    if (app.svc("lastfm") == null) { NotSetUp(nav, "lastfm", "Music"); return }
    val music = remember { Music(app) }
    val rows = rememberLoad("music") {
        coroutineScope {
            val top = async { music.top() }
            val new = async { runCatching { music.newReleases() }.getOrDefault(emptyList()) }
            val genres = async { runCatching { music.genres() }.getOrDefault(emptyList()) }
            MusicRows(top.await(), new.await(), genres.await())
        }
    }
    val library by app.library.items.collectAsState()
    val recent = remember(library) { library[Kind.MUSIC].orEmpty().sortedByDescending { it.added ?: "" }.take(15) }
    Ready(rows) { r ->
        val list = rememberLazyListState()
        val firstRow = rememberLazyListState()
        BackToTop(recent.firstOrNull()?.let { "recent-MUSIC-${it.id}" } ?: r.top.firstOrNull()?.let { "top-$it" }, list, firstRow)
        Shelves(rows, list, banner = false) {
            if (recent.isNotEmpty()) item("recent") { MediaRow("Recently Added", recent, { "${it.id}" }, state = firstRow) { n, i: LibItem -> LibraryCard(app, nav, Kind.MUSIC, i, "recent", n == 0) } }
            item("top") { MediaRow("Top Artists", r.top, { it }, onSeeAll = { nav.go(Screen.MusicCategory()) }, state = if (recent.isEmpty()) firstRow else rememberLazyListState()) { n, a -> ArtistCard(app, nav, a, "top", initial = recent.isEmpty() && n == 0) } }
            if (r.new.isNotEmpty()) item("new") { MediaRow("Top Albums", r.new.withIndex().toList(), { "${it.index}" }) { _, (i, x) -> PosterCard(x.first, x.third, x.second, memoryKey = "new-$i") { nav.go(Screen.MusicArtist(x.second)) } } }
            if (r.genres.isNotEmpty()) item("genres") { MediaRow("Genres", r.genres, { it }) { _, g -> LogoTile(g.replaceFirstChar { it.uppercase() }, null, false, "tag-$g", Ion.musicalNotes) { nav.go(Screen.MusicCategory(g)) } } }
        }
    }
}

/** An artist on Last.fm, with a cover of theirs for a picture. */
@Composable
fun ArtistCard(app: AppState, nav: Nav, name: String, rowKey: String, width: Dp = posterWidth(LocalTv.current), initial: Boolean = false) {
    val picture by produceState<String?>(null, name) { value = Music(app).picture(name) }
    val library by app.library.items.collectAsState()
    val have = remember(library, name) { library[Kind.MUSIC].orEmpty().any { it.name.equals(name, true) } }
    PosterCard(name, picture, mark = if (have) Mark.Have else null, width = width, memoryKey = "$rowKey-$name", initial = initial) { nav.go(Screen.MusicArtist(name)) }
}

/** Every top artist, or every one of a genre. */
@Composable
fun MusicCategoryScreen(app: AppState, nav: Nav, tag: String?) {
    val tv = LocalTv.current
    val music = remember { Music(app) }
    val items = keep("items") { mutableStateListOf<String>() }
    val page = keep("page") { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val near = list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 3 }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(near, attempt) {
        while (near && page.intValue < 20) {
            val more = try { if (tag == null) music.top(page.intValue + 1) else music.genre(tag, page.intValue + 1) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.message; return@LaunchedEffect }
            page.intValue = if (more.isEmpty()) 99 else page.intValue + 1
            items += more.filter { it !in items }
            error = null
            delay(200)
        }
    }
    Page(tag?.replaceFirstChar { it.uppercase() } ?: "Top Artists", { nav.back() }) {
        if (items.isEmpty()) { if (error != null) Problem(error!!) { attempt++ } else Loading(); return@Page }
        BoxWithConstraints {
            val fit = gridFit(maxWidth, tv)
            CompositionLocalProvider(LocalBringIntoViewSpec provides if (tv) rememberSnap(16.dp) else LocalBringIntoViewSpec.current) {
                LazyColumn(Modifier.fillMaxSize().fadeEdges(list), list, contentPadding = PaddingValues(top = 10.dp, bottom = LocalClearance.current + 30.dp)) {
                    itemsIndexed(items.toList().chunked(fit.columns)) { row, line -> GridLine(line, fit) { a -> ArtistCard(app, nav, a, "all", fit.width, row == 0 && a == line.first()) } }
                }
            }
        }
    }
}
