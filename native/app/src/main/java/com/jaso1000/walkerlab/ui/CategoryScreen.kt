package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The pages of a See all list loaded so far. */
private class Pages {
    val items = mutableStateListOf<TmdbItem>()
    var page = 0
    var total = 1
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var loadedFor: Any? = null
    var job: Job? = null

    fun reset(forWhat: Any) { job?.cancel(); items.clear(); page = 0; total = 1; error = null; loading = false; loadedFor = forWhat }

    fun more(scope: CoroutineScope, load: suspend (Int) -> Paged) {
        if (loading || page >= total) return
        loading = true
        job = scope.launch {
            try {
                // A page can come back empty once duplicates are taken out: keep going a little.
                var added = 0
                var tries = 0
                while (added == 0 && page < total && tries++ < 4) {
                    val p = load(page + 1)
                    page++
                    total = p.totalPages
                    val have = items.map { "${it.typeOr("movie")}:${it.id}" }.toHashSet()
                    p.items.filter { it.posterPath != null && have.add("${it.typeOr("movie")}:${it.id}") }.let { added = it.size; items.addAll(it) }
                }
                error = null
                loading = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not load"
                loading = false
            }
        }
    }
}

/** See all: a whole category, streaming service, studio or person, with sort and filters. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CategoryScreen(app: AppState, nav: Nav, s: Screen.Category) {
    val tv = LocalTv.current
    val pages = keep("pages") { Pages() }
    var filters by keep("filters") { mutableStateOf(s.preset) }
    var media by rememberSaveable { mutableStateOf(s.media) }
    var releases by keep("releases") { mutableStateOf(RELEASES.keys.toSet()) }
    val sheets = LocalSheets.current
    var sorting by remember { mutableStateOf(false) }
    var filtering by remember { mutableStateOf(false) }
    val region by app.region.collectAsState()
    LaunchedEffect(Unit) { app.library.loadForDiscover() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // Untouched, a category is TMDB's own list; sorting or filtering switches to Discover.
    val plain = filters == Filters()
    val load: suspend (Int) -> Paged = { p -> if (plain) app.tmdb.category(s.category, media, p, releases) else app.tmdb.filtered(filters, media, region, p) }
    LaunchedEffect(filters, media, releases) {
        val want = Triple(filters, media, releases)
        // Not scrollToItem: that waits for the list to be on screen, and there's no list until something
        // has loaded, so the page would sit on its spinner for ever.
        if (pages.loadedFor != want) { pages.reset(want); list.requestScrollToItem(0) }
        // A load cut short by leaving the page starts again.
        pages.loading = false
        if (pages.items.isEmpty()) pages.more(scope, load)
    }
    val near by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(near, pages.items.size) { if (near && pages.items.isNotEmpty()) pages.more(scope, load) }

    val extra = (filters.count - s.preset.count).coerceAtLeast(0)
    val more = s.media == "all" || (s.category == "recent" && plain)
    Page(s.title ?: CATEGORY_LABELS[s.category] ?: "", { nav.back() }, trailing = {
        if (!tv) {
            IconTap(Ion.swapVertical, "Sort", if (plain) C.text else LocalTint.current) { sorting = true }
            IconTap(Ion.optionsOutline, "Filters", if (extra > 0) LocalTint.current else C.text) { filtering = true }
        }
    }) {
        if (tv || more) Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (s.media == "all") {
                val next = mapOf("all" to "movie", "movie" to "tv", "tv" to "all")
                ToolButton(mapOf("all" to "Movies & TV", "movie" to "Movies", "tv" to "TV Shows")[media]!!, if (media == "tv") Ion.tvOutline else Ion.filmOutline, media != "all") { media = next[media]!! }
            }
            if (s.category == "recent" && plain) ToolButton(if (releases.size == RELEASES.size) "All releases" else RELEASES.filterKeys { it in releases }.values.joinToString(" & "), Ion.calendarOutline, releases.size < RELEASES.size) {
                sheets.show { close ->
                    Menu("Show movies out", close, cancel = false) {
                        // At least one stays on.
                        RELEASES.forEach { (k, name) -> MenuItem(name, icon = if (k in releases) Ion.checkbox else Ion.squareOutline, tint = if (k in releases) LocalTint.current else C.textSecondary) { (if (k in releases) releases - k else releases + k).takeIf { it.isNotEmpty() }?.let { releases = it } } }
                        ActionButton("Done", primary = true, modifier = Modifier.fillMaxWidth().padding(10.dp), onClick = close)
                    }
                }
            }
            if (tv) ToolButton(if (extra > 0) "Filters · $extra" else "Filters", Ion.optionsOutline, extra > 0) { filtering = true }
            if (tv) ToolButton(if (plain) "Sort" else filters.sort.label, Ion.swapVertical, false, plain = true) { sorting = true }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = gridFit(maxWidth, tv)
            val error = pages.error
            when {
                pages.items.isEmpty() && error != null -> Problem(error) { pages.more(scope, load) }
                pages.items.isEmpty() && (pages.loading || pages.page == 0) -> Loading()
                pages.items.isEmpty() -> Centered {
                    Text("Nothing matches these filters.", color = C.textSecondary, fontSize = 15.sp)
                    if (extra > 0) ActionButton("Clear filters", initial = true) { filters = s.preset }
                }
                else -> CompositionLocalProvider(LocalBringIntoViewSpec provides if (tv) rememberSnap(16.dp) else LocalBringIntoViewSpec.current) {
                    LazyColumn(Modifier.fillMaxSize().fadeEdges(list), list, contentPadding = PaddingValues(top = 10.dp, bottom = LocalClearance.current + 30.dp)) {
                        itemsIndexed(pages.items.toList().chunked(fit.columns), key = { i, _ -> i }) { row, line ->
                            GridLine(line, fit) { t ->
                                key(t.typeOr("movie"), t.id) {
                                    TitleCard(app, nav, t, t.typeOr("movie"), "cat", if (s.category == "upcoming" && plain) releaseLabel(t.date) else null, initial = row == 0 && t === line.first(), width = fit.width)
                                }
                            }
                        }
                        if (pages.loading) item(key = "more") { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = LocalTint.current) } }
                        else if (error != null) item(key = "error") { Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { Text(error, color = C.textSecondary); ActionButton("Try again") { pages.more(scope, load) } } }
                    }
                }
            }
        }
    }
    if (sorting) Menu("Sort by", { sorting = false }) { SORTS.forEach { o -> MenuItem(o.label, selected = !plain && filters.sort == o) { filters = filters.copy(sort = o); sorting = false } } }
    if (filtering) FilterSheet(app, media, filters, s.preset, { filtering = false }) { filters = it; filtering = false }
}

private fun <T> List<T>.toggled(x: T) = if (x in this) this - x else this + x

/** Every Discover filter. Changes apply together with Show results. */
@Composable
fun FilterSheet(app: AppState, media: String, start: Filters, preset: Filters, onDismiss: () -> Unit, onApply: (Filters) -> Unit) {
    var f by remember { mutableStateOf(start) }
    var picking by remember { mutableStateOf<String?>(null) }
    val movies = media != "tv"
    val shows = media != "movie"
    val region by app.region.collectAsState()
    var movieGenres by remember { mutableStateOf<List<Named>>(emptyList()) }
    var tvGenres by remember { mutableStateOf<List<Named>>(emptyList()) }
    var services by remember { mutableStateOf<List<Named>>(emptyList()) }
    var allServices by remember { mutableStateOf(false) }
    val where = f.region?.code ?: region
    LaunchedEffect(Unit) {
        runCatching { movieGenres = app.tmdb.genres("movie") }
        runCatching { tvGenres = app.tmdb.genres("tv") }
    }
    LaunchedEffect(where) { runCatching { services = app.tmdb.providers(if (media == "all") null else media, where) } }

    Menu(null, onDismiss, cancel = false) {
        SheetHead("Filters", f.count > preset.count || f.sort != preset.sort, "Clear") { f = preset }
        if (movies && movieGenres.isNotEmpty()) ChoiceGroup(if (shows) "MOVIE GENRES" else "GENRES") { movieGenres.forEach { g -> Choice(g.name, g in f.movieGenres) { f = f.copy(movieGenres = f.movieGenres.toggled(g)) } } }
        if (shows && tvGenres.isNotEmpty()) ChoiceGroup(if (movies) "TV GENRES" else "GENRES") { tvGenres.forEach { g -> Choice(g.name, g in f.tvGenres) { f = f.copy(tvGenres = f.tvGenres.toggled(g)) } } }
        PickRow("Released from", f.dateFrom?.let { longDate(it) }, { f = f.copy(dateFrom = null) }) { picking = "from" }
        PickRow("Released up to", f.dateTo?.let { longDate(it) }, { f = f.copy(dateTo = null) }) { picking = "to" }
        PickRow("Actors", names(f.actors), { f = f.copy(actors = emptyList()) }) { picking = "actors" }
        PickRow("Keywords", names(f.keywords), { f = f.copy(keywords = emptyList()) }) { picking = "keywords" }
        PickRow("Exclude keywords", names(f.excludeKeywords), { f = f.copy(excludeKeywords = emptyList()) }) { picking = "exclude" }
        if (movies) PickRow("Studio", f.studio?.name, { f = f.copy(studio = null) }) { picking = "studio" }
        PickRow("Original language", f.language?.name, { f = f.copy(language = null) }) { picking = "language" }
        Range("Length", f.runtimeMin?.toFloat(), f.runtimeMax?.toFloat(), 300f, 5f, { "${it.toInt()}m" }) { a, b -> f = f.copy(runtimeMin = a?.toInt(), runtimeMax = b?.toInt()) }
        Range("TMDB score", f.ratingMin?.toFloat(), f.ratingMax?.toFloat(), 10f, 0.5f, { "%.1f".format(it) }) { a, b -> f = f.copy(ratingMin = a?.toDouble(), ratingMax = b?.toDouble()) }
        Range("Number of votes", f.votesMin?.toFloat(), f.votesMax?.toFloat(), 20_000f, 250f, { "%,d".format(it.toInt()) }) { a, b -> f = f.copy(votesMin = a?.toInt(), votesMax = b?.toInt()) }
        if (movies) {
            PickRow("US rating from", f.certMin, { f = f.copy(certMin = null) }) { picking = "certMin" }
            PickRow("US rating up to", f.certMax, { f = f.copy(certMax = null) }) { picking = "certMax" }
        }
        PickRow("Region for streaming", f.region?.name ?: java.util.Locale("", region).getDisplayCountry(java.util.Locale.ENGLISH), if (f.region != null) ({ f = f.copy(region = null) }) else null) { picking = "region" }
        if (services.isNotEmpty()) ChoiceGroup("STREAMING SERVICES") {
            (f.providers.filter { it !in services.take(15) } + if (allServices) services.filter { it !in f.providers || services.indexOf(it) < 15 } else services.take(15)).distinctBy { it.id }.forEach { p -> Choice(p.name, f.providers.any { it.id == p.id }) { f = f.copy(providers = if (f.providers.any { it.id == p.id }) f.providers.filter { it.id != p.id } else f.providers + p) } }
            if (services.size > 15) Choice(if (allServices) "Show fewer" else "Show all ${services.size}", false) { allServices = !allServices }
        }
        ActionButton("Show results", primary = true, modifier = Modifier.fillMaxWidth().padding(10.dp)) { onApply(f) }
    }
    val close = { picking = null }
    when (picking) {
        "actors" -> FindMenu("Actors", f.actors, app.tmdb::findPeople, close) { f = f.copy(actors = it) }
        "keywords" -> FindMenu("Keywords", f.keywords, app.tmdb::findKeywords, close) { f = f.copy(keywords = it) }
        "exclude" -> FindMenu("Exclude keywords", f.excludeKeywords, app.tmdb::findKeywords, close) { f = f.copy(excludeKeywords = it) }
        "studio" -> FindMenu("Studio", listOfNotNull(f.studio), app.tmdb::findStudios, close, one = true) { f = f.copy(studio = it.firstOrNull()) }
        "language" -> ListMenu("Original language", f.language?.code, { app.tmdb.languages() }, close) { f = f.copy(language = it) }
        "region" -> ListMenu("Region for streaming", where, { app.tmdb.regions() }, close) { f = f.copy(region = it, providers = emptyList()) }
        "certMin", "certMax" -> {
            val low = picking == "certMin"
            ListMenu(if (low) "US rating from" else "US rating up to", if (low) f.certMin else f.certMax, { app.tmdb.movieCertificates().mapIndexed { i, c -> Named(i, c, c) } }, close) { f = if (low) f.copy(certMin = it.code) else f.copy(certMax = it.code) }
        }
        "from" -> DateMenu("Released from", f.dateFrom, close) { f = f.copy(dateFrom = it) }
        "to" -> DateMenu("Released up to", f.dateTo, close) { f = f.copy(dateTo = it) }
    }
}

private fun names(l: List<Named>) = l.joinToString(", ") { it.name }.ifEmpty { null }

@Composable
private fun PickRow(label: String, value: String?, onClear: (() -> Unit)?, onPick: () -> Unit) {
    Hairline()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Focusable(Modifier.weight(1f), zoom = 1f, onClick = onPick) { focused ->
            Row(Modifier.fillMaxWidth().background(if (focused) C.surfaceAlt else C.surface).padding(horizontal = 10.dp, vertical = 13.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(label, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(value ?: "Any", color = if (value != null && onClear != null) LocalTint.current else C.textSecondary, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Icon(Ion.chevronForward, 16.dp, C.textSecondary)
            }
        }
        if (value != null && onClear != null) Focusable(onClick = onClear) { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(Ion.closeCircle, 18.dp, C.textMuted, label = "Clear") } }
    }
}

/** A from–to range: a slider on phones, − / + steps with the remote on TV. */
@Composable
private fun Range(label: String, min: Float?, max: Float?, end: Float, step: Float, text: (Float) -> String, onChange: (Float?, Float?) -> Unit) {
    val a = min ?: 0f
    val b = max ?: end
    Hairline()
    Column(Modifier.padding(horizontal = 10.dp, vertical = 11.dp)) {
        Row {
            Text(label, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (min == null && max == null) "Any" else "${text(a)} – ${text(b)}${if (max == null) "+" else ""}", color = if (min == null && max == null) C.textSecondary else LocalTint.current, fontSize = 14.sp)
        }
        fun put(x: Float, y: Float) {
            val lo = (Math.round(x / step) * step).coerceIn(0f, end)
            val hi = (Math.round(y / step) * step).coerceIn(lo, end)
            onChange(lo.takeIf { it > 0f }, hi.takeIf { it < end })
        }
        if (LocalTv.current) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            // Bigger steps than the slider's, so a remote gets there.
            val jump = step * if (end / step > 40) 4 else 1
            Choice("From −", false) { put(a - jump, b) }
            Choice("From +", false) { put((a + jump).coerceAtMost(b), b) }
            Choice("To −", false) { put(a, (b - jump).coerceAtLeast(a)) }
            Choice("To +", false) { put(a, b + jump) }
        } else RangeSlider(a..b, { put(it.start, it.endInclusive) }, valueRange = 0f..end, colors = SliderDefaults.colors(thumbColor = LocalTint.current, activeTrackColor = LocalTint.current, inactiveTrackColor = C.surfaceAlt))
    }
}

/** Type to find actors, keywords or studios. */
@Composable
private fun FindMenu(title: String, picked: List<Named>, find: suspend (String) -> List<Named>, onDismiss: () -> Unit, one: Boolean = false, onChange: (List<Named>) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Named>>(emptyList()) }
    LaunchedEffect(q) { delay(350); results = if (q.isBlank()) emptyList() else runCatching { find(q.trim()) }.getOrDefault(emptyList()).take(20) }
    Menu(title, onDismiss) {
        Field(q, { q = it }, Modifier.padding(10.dp), "Search", Ion.search)
        picked.forEach { p -> MenuItem(p.name, selected = true) { onChange(picked - p) } }
        results.filter { r -> picked.none { it.id == r.id } }.forEach { r -> MenuItem(r.name) { onChange(if (one) listOf(r) else picked + r); if (one) onDismiss() } }
        if (!one) ActionButton("Done", primary = true, modifier = Modifier.fillMaxWidth().padding(10.dp), onClick = onDismiss)
    }
}

/** Pick one from a list that's loaded first. */
@Composable
fun ListMenu(title: String, current: String?, load: suspend () -> List<Named>, onDismiss: () -> Unit, onPick: (Named) -> Unit) {
    var all by remember { mutableStateOf<List<Named>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { runCatching { load() }.onSuccess { all = it }.onFailure { error = it.message } }
    Menu(title, onDismiss) {
        val l = all
        if (error != null) Text(error!!, color = C.danger, modifier = Modifier.padding(14.dp))
        else if (l == null) CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally), color = LocalTint.current)
        else {
            if (l.size > 25) Field(q, { q = it }, Modifier.padding(10.dp), "Search", Ion.search)
            // Where you are now first, then the rest.
            l.filter { it.name.contains(q.trim(), true) }.sortedByDescending { it.code == current }.take(if (q.isBlank()) 200 else 60).forEach { n -> MenuItem(n.name, selected = n.code == current) { onPick(n); onDismiss() } }
        }
    }
}

/** Year, then month, then day: easy with a remote, and no typing. */
@Composable
private fun DateMenu(title: String, current: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val from = parseDay(current) ?: LocalDate.now()
    var date by remember { mutableStateOf(from) }
    Menu(title, onDismiss) {
        @Composable
        fun step(label: String, value: String, change: (Int) -> LocalDate) = Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(label, color = C.textSecondary, fontSize = 15.sp, modifier = Modifier.width(64.dp))
            ToolButton("", Ion.chevronBack, false) { date = change(-1) }
            Text(value, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
            ToolButton("", Ion.chevronForward, false) { date = change(1) }
        }
        step("Decade", "${date.year / 10 * 10}s") { date.plusYears(it * 10L) }
        step("Year", "${date.year}") { date.plusYears(it.toLong()) }
        step("Month", date.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)) { date.plusMonths(it.toLong()) }
        step("Day", "${date.dayOfMonth}") { date.plusDays(it.toLong()) }
        ActionButton("Use ${longDate(date.toString())}", primary = true, modifier = Modifier.fillMaxWidth().padding(10.dp)) { onPick(date.toString()); onDismiss() }
    }
}
