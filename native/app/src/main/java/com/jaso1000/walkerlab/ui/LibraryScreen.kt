@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Arr
import com.jaso1000.walkerlab.data.J
import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.LibItem
import com.jaso1000.walkerlab.data.Standing
import com.jaso1000.walkerlab.data.ago
import com.jaso1000.walkerlab.data.art
import com.jaso1000.walkerlab.data.at
import com.jaso1000.walkerlab.data.bytes
import com.jaso1000.walkerlab.data.count
import com.jaso1000.walkerlab.data.countdown
import com.jaso1000.walkerlab.data.happened
import com.jaso1000.walkerlab.data.heading
import com.jaso1000.walkerlab.data.int
import com.jaso1000.walkerlab.data.list
import com.jaso1000.walkerlab.data.long
import com.jaso1000.walkerlab.data.strs
import com.jaso1000.walkerlab.data.dbl
import com.jaso1000.walkerlab.data.day
import com.jaso1000.walkerlab.data.moment
import com.jaso1000.walkerlab.data.month
import com.jaso1000.walkerlab.data.nextOut
import com.jaso1000.walkerlab.data.obj
import com.jaso1000.walkerlab.data.parseDay
import com.jaso1000.walkerlab.data.poster
import com.jaso1000.walkerlab.data.sentence
import com.jaso1000.walkerlab.data.str
import com.jaso1000.walkerlab.data.time
import com.jaso1000.walkerlab.data.with
import com.jaso1000.walkerlab.data.yes
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private val TABS = listOf("All", "Missing", "Upcoming", "Activity", "History", "Server")

/** What a library can be put in order by. Keys are the ones saved choices use. */
private val ORDERS = listOf("title" to "Title", "year" to "Year", "added" to "Date Added", "size" to "Size", "qualityProfile" to "Quality Profile", "genre" to "Genre")

private val MOVIE_ORDERS = ORDERS.flatMap { if (it.first == "added") listOf(it, "digitalRelease" to "Digital Release") else if (it.first == "size") listOf(it, "rating" to "Rating", "popularity" to "Popularity") else listOf(it) } + ("studio" to "Studio")
/** What each kind of library can be put in order by. */
fun orders(k: Kind) = when (k) { Kind.MOVIE -> MOVIE_ORDERS; Kind.TV -> ORDERS; Kind.MUSIC -> ORDERS.filter { it.first != "year" } }
/** These start with the most, and have nothing to group by. */
private val AMOUNTS = setOf("size", "rating", "popularity")
fun Order.next(key: String) = if (this.key == key) copy(up = !up) else Order(key, key !in AMOUNTS)

data class Order(val key: String, val up: Boolean)

/** TV Shows, Movies and Music: everything in the library, what's missing, what's coming, and what's going on. */
@Composable
fun LibraryScreen(app: AppState, nav: Nav, kind: Kind) {
    val tv = LocalTv.current
    val setup by app.setup.collectAsState()
    val arr = remember(setup, kind) { app.arr(kind) }
    if (arr == null) { SectionPage(app, kind.section) { NotSetUp(nav, kind.service, kind.label) }; return }
    val lib = rememberLoad("library", kind) { app.library.load(kind, fresh = true) }
    val all = app.library.items.collectAsState().value[kind]
    val profiles = rememberLoad("profiles", kind) { arr.profiles() }
    val saved = remember(kind) { app.store.read<J>("walkerlab_sort_${kind.service}")?.let { j -> Order(j.str("sortKey") ?: "title", j.yes("sortAsc")) } }
    var order by keep("order") { mutableStateOf((saved ?: Order("title", true)).let { o -> if (orders(kind).any { it.first == o.key }) o else Order("title", true) }) }
    var usual by remember { mutableStateOf(saved ?: Order("title", true)) }
    var groups by keep("groups") { mutableStateOf(app.store["walkerlab_group_${kind.service}"] != "false") }
    var query by rememberSaveable { mutableStateOf("") }
    BackClearsSearch(query) { query = "" }
    var sorting by remember { mutableStateOf(false) }

    val named = remember(profiles.value) { profiles.value.orEmpty().associate { (it.int("id") ?: 0) to (it.str("name") ?: "") } }
    val shown = remember(all, query, order, named) { sort(all.orEmpty().filter { query.isBlank() || it.name.contains(query.trim(), true) }, order, named) }

    val tools: @Composable (Int) -> Unit = { tab ->
        if (tab < 2) Row(Modifier.padding(horizontal = if (tv) 28.dp else 16.dp, vertical = if (tv) 2.dp else 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            PickButton(orders(kind).first { it.first == order.key }.second, if (order.up) Ion.arrowUp else Ion.arrowDown, kind.tint) { sorting = true }
            if (all != null && tv) Text(count((if (tab == 0) shown else shown.filter { it.missing(kind) }).size, kind.word), color = C.textMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    SectionPage(app, kind.section, {
        if (tv) Field(query, { query = it }, Modifier.widthIn(max = 260.dp), "Search library", Ion.search, imeAction = ImeAction.Search)
        if (tv) RoundButton(Ion.add, "Add ${kind.word}", kind.tint) { nav.go(Screen.Add(kind)) }
    }) {
        if (!tv) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Field(query, { query = it }, Modifier.weight(1f), "Search library", Ion.search, imeAction = ImeAction.Search, background = C.surface)
            PlusSquare("Add ${kind.word}", kind.tint) { nav.go(Screen.Add(kind)) }
        }
        TabPages(TABS, kind.tint, under = tools) { tab ->
            when (tab) {
                0, 1 -> {
                    val l = if (tab == 0) shown else remember(shown) { shown.filter { it.missing(kind) } }
                    if (all == null) Ready(lib) {}
                    else if (tv) Wall(app, nav, kind, l, order, named)
                    else Pull(lib.data.busy, lib.again) { Listing(app, nav, kind, l, order, groups, named, if (tab == 1) "Nothing missing" else if (query.isNotBlank()) "Nothing here matches “${query.trim()}”." else "Your library is empty.") }
                }
                2 -> Upcoming(app, nav, arr)
                3 -> Activity(app, nav, arr)
                4 -> History(nav, arr)
                else -> ServerTab(app, nav, arr, all.orEmpty())
            }
        }
    }
    if (sorting) Menu("Sort by", { sorting = false }) {
        orders(kind).forEach { (k, label) ->
            MenuItem(label, if (order.key == k) direction(k, order.up) + " · choose again to turn around" else null, order.key == k) { order = order.next(k) }
        }
        if (order != usual) MenuItem("Always start with this", icon = Ion.bookmarkOutline) { usual = order; app.store.write("walkerlab_sort_${kind.service}", obj("sortKey" to order.key, "sortAsc" to order.up)) }
        if (!tv) MenuItem("Show group headings", icon = if (groups) Ion.checkbox else Ion.squareOutline) { groups = !groups; app.store["walkerlab_group_${kind.service}"] = "$groups" }
        ActionButton("Done", primary = true, modifier = Modifier.fillMaxWidth().padding(10.dp)) { sorting = false }
    }
}

private fun direction(key: String, up: Boolean) = when (key) { "year" -> if (up) "Oldest first" else "Newest first"; "added", "digitalRelease" -> if (up) "Newest first" else "Oldest first"; "rating" -> if (up) "Lowest first" else "Highest first"; "popularity" -> if (up) "Least popular first" else "Most popular first"; "size" -> if (up) "Smallest first" else "Biggest first"; else -> if (up) "A to Z" else "Z to A" }

fun sort(l: List<LibItem>, o: Order, profiles: Map<Int, String>): List<LibItem> {
    val by: Comparator<LibItem> = when (o.key) {
        "year" -> compareBy { it.year }
        "added" -> compareByDescending { it.added ?: "" }
        // The nearest to today first, whichever side of it: those with no date come last.
        "digitalRelease" -> { val now = LocalDate.now(); compareBy { i -> parseDay(i.digitalRelease)?.let { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it, now)) } ?: Long.MAX_VALUE } }
        "size" -> compareBy { it.size }
        "rating" -> compareBy { it.rating ?: 0.0 }
        "popularity" -> compareBy { it.popularity ?: 0.0 }
        "studio" -> compareBy { it.studio?.lowercase() ?: "" }
        "qualityProfile" -> compareBy { profiles[it.qualityProfileId]?.lowercase() ?: "" }
        "genre" -> compareBy { it.genres.firstOrNull()?.lowercase() ?: "" }
        else -> compareBy { "" }
    }
    // Titles worked out once each, not at every comparison.
    val names = l.associateWith { sortTitle(it.name) }
    val named = compareBy<LibItem> { names[it] }
    return l.sortedWith(if (o.key == "title") (if (o.up) named else named.reversed()) else (if (o.up) by else by.reversed()).then(named))
}
private fun group(i: LibItem, key: String, profiles: Map<Int, String>): String = when (key) {
    "title" -> "${titleLetter(i.name)}"
    "year" -> i.year.takeIf { it > 0 }?.toString() ?: "Unknown"
    "added" -> moment(i.added)?.month() ?: "Unknown"
    "digitalRelease" -> moment(i.digitalRelease)?.month() ?: "Unknown"
    "studio" -> i.studio ?: "Unknown"
    "qualityProfile" -> profiles[i.qualityProfileId] ?: "Unknown"
    "genre" -> i.genres.firstOrNull() ?: "Unknown"
    else -> ""
}

/** How much of it there is, on a badge with its size beside it. */
private fun standing(app: AppState, k: Kind, i: LibItem): Say {
    val first = when {
        k == Kind.MOVIE -> if (i.hasFile) (if (app.library.streamed(k, i)) "Streaming" to C.info else "Downloaded" to C.success) else movieStands(i)
        i.total == 0 -> sentence(i.status) to C.textSecondary
        i.have >= i.total -> (if (app.library.streamed(k, i)) "Streaming" to C.info else "Complete" to C.success)
        i.have == 0 -> "Missing" to C.danger
        else -> "${i.have}/${i.total} ${if (k == Kind.TV) "eps" else "tracks"}" to k.tint
    }
    val soon = (if (k == Kind.TV) i.nextAiring else if (k == Kind.MOVIE && !i.hasFile) nextOut(i)?.second else null)?.let { countdown(it) }?.lowercase()
    return Say(first.first, first.second, listOfNotNull(i.size.takeIf { it > 0 }?.let { bytes(it) }, if (!i.monitored) "Not monitored" else null).joinToString(" · "), soon?.let { it to C.info })
}

private fun itemMenu(app: AppState, nav: Nav, sheets: Sheets, k: Kind, i: LibItem) {
    val arr = app.arr(k) ?: return
    val again: suspend () -> Unit = { app.library.load(k, fresh = true) }
    sheets.menu(i.name, listOf(
        Act("Open", icon = Ion.informationCircleOutline) { nav.go(Screen.Item(k, i.id)) },
        Act("Search for it", "${k.label} picks the release", Ion.flashOutline) { app.act("Searching for “${i.name}”") { arr.search(i.id) } },
        Act(if (i.monitored) "Stop monitoring" else "Monitor", icon = if (i.monitored) Ion.bookmark else Ion.bookmarkOutline) { app.act(if (i.monitored) "No longer monitored" else "Monitored", again) { arr.monitor(listOf(i.id), !i.monitored) } },
        Act("Remove from library", icon = Ion.trashOutline, danger = true) { removeItem(app, sheets, k, i) {} },
    ))
}

/** Asks whether the files go too. */
fun removeItem(app: AppState, sheets: Sheets, k: Kind, i: LibItem, after: () -> Unit) {
    fun go(files: Boolean) {
        app.act("Removed “${i.name}”", after = { runCatching { app.library.load(k, fresh = true) }; after() }) { (app.arr(k) ?: return@act).remove(i.id, files); app.library.markDeleted(k, i, true) }
    }
    sheets.ask("Remove “${i.name}” from ${k.label}?", "Its files can stay where they are, or go too. Deleted files can’t be brought back.",
        Act("Remove only", "Keeps the files", Ion.closeCircle) { go(false) }, Act("Remove and delete files", icon = Ion.trashOutline, danger = true) { go(true) })
}

@Composable
private fun Listing(app: AppState, nav: Nav, kind: Kind, l: List<LibItem>, order: Order, groups: Boolean, profiles: Map<Int, String>, nothing: String) {
    val sheets = LocalSheets.current
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val shown = remember { arrayOf(order) }
    if (shown[0] != order) { shown[0] = order; state.requestScrollToItem(0) }
    var closed by remember(order.key) { mutableStateOf(emptySet<String>()) }
    val heads = groups && order.key !in AMOUNTS
    val blocks = remember(l, order, heads, profiles) { if (heads) l.groupBy { group(it, order.key, profiles) }.toList() else listOf("" to l) }
    val letters = order.key == "title" && l.size >= 40
    // Where each letter starts, counting headings and leaving out closed groups.
    val starts = remember(blocks, closed, letters) {
        if (!letters) emptyMap() else buildMap {
            var at = 0
            blocks.forEach { (g, items) ->
                if (heads) { putIfAbsent(titleLetter(items.first().name), at); at++ }
                if (g !in closed) items.forEach { putIfAbsent(titleLetter(it.name), at); at++ }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        RowGrid(state, end = if (letters) 14.dp else 0.dp) {
            if (l.isEmpty()) empty(nothing)
            blocks.forEach { (g, items) ->
                if (heads && items.isNotEmpty()) wide("head-$g") {
                    Focusable(zoom = 1f, onClick = { closed = if (g in closed) closed - g else closed + g }) {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Text(g, color = C.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
                            Text(count(items.size, kind.word), color = C.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Icon(if (g in closed) Ion.chevronForward else Ion.chevronDown, 16.dp, kind.tint)
                        }
                    }
                }
                if (g !in closed) items(items, key = { it.id }) { i ->
                    RowCard(i.name + (i.year.takeIf { it > 0 }?.let { " ($it)" } ?: ""), picture(app, kind, i), badge = standing(app, kind, i), stars = i.rating, tint = kind.tint, square = kind == Kind.MUSIC, memoryKey = "item-${i.id}", onLongClick = { itemMenu(app, nav, sheets, kind, i) }) { nav.go(Screen.Item(kind, i.id)) }
                }
            }
        }
        if (letters) LetterStrip(starts.keys, kind.tint, Modifier.align(Alignment.CenterEnd).padding(bottom = LocalClearance.current)) { c -> scope.launch { state.scrollToItem(starts[c] ?: return@launch) } }
    }
}

@Composable
private fun Wall(app: AppState, nav: Nav, kind: Kind, l: List<LibItem>, order: Order, profiles: Map<Int, String>) {
    val sheets = LocalSheets.current
    val tags by app.library.tags.collectAsState()
    val items = remember(l, tags, order) {
        l.map { i ->
            val line = when {
                order.key == "size" -> bytes(i.size)
                order.key == "rating" -> i.rating?.let { "★ %.1f".format(it) }
                order.key == "studio" -> i.studio
                order.key == "digitalRelease" -> moment(i.digitalRelease)?.day()
                kind == Kind.MOVIE && !i.hasFile && nextOut(i) != null -> nextOut(i)!!.let { (how, at) -> "$how ${countdown(at)?.lowercase()}" }
                order.key == "qualityProfile" -> profiles[i.qualityProfileId]
                kind != Kind.MOVIE && i.total > 0 && i.have < i.total -> "${i.have} of ${i.total}"
                else -> i.year.takeIf { it > 0 }?.toString()
            }
            WallItem("${i.id}", i.name, picture(app, kind, i), line, app.library.standing(kind, i).takeIf { it != Standing.Have || kind == Kind.MOVIE }.mark(), i.name, { itemMenu(app, nav, sheets, kind, i) }) { nav.go(Screen.Item(kind, i.id)) }
        }
    }
    val memory = LocalFocusMemory.current
    PosterWall(items, order.key == "title", order to l.size, initial = memory.key == null) { Centered { Text("Nothing here.", color = C.textSecondary, fontSize = 15.sp) } }
}

// ---- What's coming ----
@Composable
private fun Upcoming(app: AppState, nav: Nav, arr: Arr) {
    val k = arr.kind
    val library = app.library.items.collectAsState().value[k].orEmpty()
    val tags by app.library.tags.collectAsState()
    fun here(id: Int?, has: Boolean): Say? = if (!has) null else if (tags.isNotEmpty() && library.find { it.id == id }?.let { app.library.streamed(k, it) } == true) Say("Streaming", C.info) else Say("Downloaded", C.success)
    val l = rememberLoad("upcoming", k) {
        val from = LocalDate.now().atStartOfDay(ZoneId.systemDefault())
        arr.calendar(from.toInstant().toString(), from.plusDays(60).toInstant().toString()).mapNotNull { x -> due(k, x)?.let { it to x } }.sortedBy { it.first }
    }
    Ready(l) { all ->
        Pull(l.data.busy, l.again) {
            RowGrid {
                if (all.isEmpty()) empty("Nothing in the next two months.")
                all.groupBy { it.first.toLocalDate() }.forEach { (day, items) ->
                    wide("day-$day") { Text(items.first().first.heading(), color = if (LocalTv.current) C.text else C.textSecondary, fontSize = if (LocalTv.current) 17.sp else 15.sp, fontWeight = if (LocalTv.current) FontWeight.ExtraBold else FontWeight.Bold, modifier = Modifier.padding(top = if (LocalTv.current) 4.dp else 10.dp, bottom = 4.dp)) }
                    items(items, key = { "${it.second.int("id")}" }) { (at, x) ->
                        when (k) {
                            Kind.TV -> RowCard(x.at("series").str("title") ?: "", (x.at("series") as? J)?.art()?.poster(), listOf("S${x.int("seasonNumber")} E${x.int("episodeNumber")} · ${x.str("title") ?: ""}" to C.textSecondary, at.time() to k.tint), badge = here(x.int("seriesId"), x.yes("hasFile")), memoryKey = "up-${x.int("id")}") { nav.go(Screen.Item(k, x.int("seriesId") ?: return@RowCard, x.int("seasonNumber"))) }
                            Kind.MOVIE -> RowCard(x.str("title") ?: "", x.art().poster(), listOf(howOut(x, at.toLocalDate()) to k.tint), badge = here(x.int("id"), x.yes("hasFile")), memoryKey = "up-${x.int("id")}") { nav.go(Screen.Item(k, x.int("id") ?: return@RowCard)) }
                            Kind.MUSIC -> RowCard(x.str("title") ?: "", arr.picture(x.art(), "cover", x.int("id") ?: 0, "album", 250), listOf((x.at("artist").str("artistName") ?: "") to C.textSecondary), square = true, memoryKey = "up-${x.int("id")}") { nav.go(Screen.Album(x.int("artistId") ?: return@RowCard, x.int("id") ?: return@RowCard)) }
                        }
                    }
                }
            }
        }
    }
}
/** When it's out: a movie has up to three dates, and the next one is what matters. */
private fun due(k: Kind, x: J) = when (k) {
    Kind.TV -> moment(x.str("airDateUtc"))
    Kind.MUSIC -> moment(x.str("releaseDate"))
    Kind.MOVIE -> listOf("inCinemas", "digitalRelease", "physicalRelease").mapNotNull { moment(x.str(it)) }.filter { it.toLocalDate() >= LocalDate.now() }.minOrNull()
}
private fun howOut(x: J, day: LocalDate) = when (day) { moment(x.str("inCinemas"))?.toLocalDate() -> "In Theaters"; moment(x.str("digitalRelease"))?.toLocalDate() -> "Digital Release"; else -> "Disc Release" }

// ---- What's going on ----
@Composable
private fun Activity(app: AppState, nav: Nav, arr: Arr) {
    val k = arr.kind
    val sheets = LocalSheets.current
    val tv = LocalTv.current
    val l = rememberLoad("activity", k, every = 10) { arr.queue() }
    Ready(l) { all ->
        Pull(l.data.busy, l.again) {
            RowGrid {
                if (all.isEmpty()) empty("Nothing is downloading.")
                itemsIndexed(all, key = { _, x -> "${x.int("id")}" }) { n, x ->
                    val size = x.dbl("size") ?: 0.0
                    val done = if (size > 0) (1 - (x.dbl("sizeleft") ?: 0.0) / size).toFloat() else 0f
                    val bad = x.str("trackedDownloadStatus")
                    val tone = if (bad == "error") C.danger else if (bad == "warning") C.accent else C.success
                    val said = x.list("statusMessages").flatMap { it.strs("messages") }.firstOrNull() ?: x.str("errorMessage")
                    val whose = x.at(k.one) as? J
                    val what = when (k) { Kind.TV -> x.at("episode")?.let { e -> "S${e.int("seasonNumber")} E${e.int("episodeNumber")} · ${e.str("title") ?: ""}" }; Kind.MUSIC -> x.at("album").str("title"); else -> null }
                    RowCard(
                        whose.str("title") ?: whose.str("artistName") ?: x.str("title") ?: "", if (k == Kind.MUSIC) whose?.let { arr.picture(it.art(), "poster", it.int("id") ?: 0) } else whose?.art()?.poster(),
                        listOf((what ?: "") to C.textSecondary, (if (tv) "" else x.str("title") ?: "") to C.textSecondary),
                        badge = Say(sentence(x.str("trackedDownloadState") ?: x.str("status")), tone, listOfNotNull("${(done * 100).toInt()}%", x.str("timeleft")?.takeIf { tv && it != "00:00:00" }, bytes(x.long("size"))).joinToString(" · ")),
                        under = listOf((x.str("timeleft")?.takeIf { !tv && it != "00:00:00" }?.let { "$it left" } ?: "") to C.textSecondary, (if (tv || said == null) said ?: "" else "• $said") to if (tv) C.textSecondary else tone),
                        square = k == Kind.MUSIC, memoryKey = "q-${x.int("id")}", initial = n == 0, progress = done.takeIf { tv }, tint = tone, onLongClick = { queueMenu(app, nav, sheets, arr, x, l.again) },
                        trailing = if (tv) null else ({ IconTap(Ion.ellipsisVertical, "Download menu", C.textSecondary) { queueMenu(app, nav, sheets, arr, x, l.again) } }),
                    ) { val whole = x.int("${k.one}Id"); if (tv || whole == null) queueMenu(app, nav, sheets, arr, x, l.again) else nav.go(Screen.Item(k, whole)) }
                }
            }
        }
    }
}

private fun queueMenu(app: AppState, nav: Nav, sheets: Sheets, arr: Arr, x: J, again: () -> Unit) {
    val k = arr.kind
    val name = x.str("title") ?: "Download"
    fun remove(block: Boolean) { app.act("Removed from the queue", after = { again() }) { arr.removeQueued(x.int("id") ?: 0, block) } }
    sheets.menu(name, listOfNotNull(
        x.str("downloadId")?.takeIf { k != Kind.MUSIC }?.let { d -> Act("Manual import", "Choose what each file is yourself", Ion.downloadOutline) { nav.go(Screen.Import(k, d, name)) } },
        x.int("${k.one}Id")?.let { id -> Act("Open ${k.word}", icon = serviceIcon(k)) { nav.go(Screen.Item(k, id)) } },
        Act("Remove from queue", icon = Ion.trashOutline, danger = true) {
            sheets.ask("Remove from the queue?", "“$name” stops downloading, and what’s been downloaded of it is deleted.",
                Act("Remove only", icon = Ion.trashOutline) { remove(false) }, Act("Remove and block this release", "${k.label} won’t pick it again, and looks for another", Ion.closeCircle, danger = true) { remove(true) })
        },
    ), note = (x.list("statusMessages").flatMap { it.strs("messages") } + listOfNotNull(x.str("errorMessage"))).distinct().joinToString("\n") { "• $it" }.ifEmpty { null })
}

@Composable
private fun History(nav: Nav, arr: Arr) {
    val k = arr.kind
    val l = rememberLoad("history", k) { arr.history() }
    Ready(l) { all ->
        Pull(l.data.busy, l.again) {
            RowGrid {
                if (all.isEmpty()) empty("Nothing has happened yet.")
                itemsIndexed(all, key = { _, x -> "${x.int("id")}" }) { n, x ->
                    val event = x.str("eventType") ?: ""
                    val tone = when { event == "grabbed" -> k.tint; "Deleted" in event || "ailed" in event -> C.danger; "Renamed" in event || "Retagged" in event -> C.textMuted; else -> C.success }
                    val whose = x.at(k.one) as? J
                    val what = when (k) { Kind.TV -> x.at("episode")?.let { e -> "S${e.int("seasonNumber")} E${e.int("episodeNumber")} · ${e.str("title") ?: ""}" }; Kind.MUSIC -> x.at("album").str("title"); else -> null }
                    RowCard(
                        whose.str("title") ?: whose.str("artistName") ?: x.str("sourceTitle") ?: "", if (k == Kind.MUSIC) whose?.let { arr.picture(it.art(), "poster", it.int("id") ?: 0) } else whose?.art()?.poster(),
                        listOf((what ?: "") to C.textSecondary), badge = Say(happened(event), tone), corner = moment(x.str("date"))?.day()?.let { it to k.tint },
                        under = listOf(listOfNotNull(x.at("quality").at("quality").str("name"), moment(x.str("date"))?.ago()?.takeIf { LocalTv.current }, x.at("data").let { it.str("downloadClientName") ?: it.str("downloadClient") }).joinToString(" · ") to C.textSecondary),
                        square = k == Kind.MUSIC, memoryKey = "h-${x.int("id")}", initial = n == 0,
                    ) { x.int("${k.one}Id")?.let { nav.go(Screen.Item(k, it)) } }
                }
            }
        }
    }
}

// ---- Sonarr, Radarr or Lidarr itself ----
@Composable
private fun ServerTab(app: AppState, nav: Nav, arr: Arr, all: List<LibItem>) {
    val k = arr.kind
    val sheets = LocalSheets.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val l = rememberLoad("server", k) { coroutineScope { val v = async { arr.version() ?: "" }; val d = arr.disks(); v.await() to d } }
    if (!LocalTv.current) { PhoneServer(app, nav, arr, all, l); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 10.dp).padding(bottom = LocalClearance.current), Arrangement.spacedBy(14.dp)) {
        CardBlock(Modifier.widthIn(max = 720.dp)) {
            ListRow("Update library", "Checks every ${k.word}’s files and details again", icon = Ion.refresh, tint = k.tint, divider = false, initial = true) { app.act("Updating the whole library") { arr.refreshAll() } }
            ListRow("Search for everything missing", "Can start a lot of downloads at once", icon = Ion.search, tint = k.tint) { sheets.confirm("Search for everything missing?", "${k.label} looks for every monitored ${if (k == Kind.TV) "episode" else if (k == Kind.MUSIC) "album" else "movie"} you don’t have.", "Search") { app.act("Searching for everything missing") { arr.searchMissing() } } }
            val have = all.filter { it.monitored && (it.have > 0 || it.hasFile) }
            ListRow("Stop monitoring what’s downloaded", "No more looking for better copies or new ${if (k == Kind.TV) "episodes" else "releases"}", icon = Ion.bookmarkOutline, tint = k.tint) {
                if (have.isEmpty()) app.say("Nothing downloaded is being monitored.")
                else sheets.confirm("Stop monitoring ${count(have.size, k.word)}?", "They stay in your library with their files. ${k.label} just stops looking for more.", "Stop monitoring") { app.act("Stopped monitoring ${count(have.size, k.word)}", { app.library.load(k, fresh = true) }) { arr.monitor(have.map { it.id }, false) } }
            }
            ListRow("${k.label} settings", "Its address, key and name", icon = Ion.settingsOutline, tint = k.tint, chevron = true) { nav.go(Screen.Settings("service", k.service)) }
            val web = arr.svc.config.baseUrl.takeIf { it.isNotBlank() && !LocalTv.current }
            if (web != null) ListRow("Open ${k.label} on the web", web.substringAfter("://"), icon = Ion.openOutline, tint = k.tint) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(web))) }.onFailure { app.say("There’s no browser to open this in.", true) } }
        }
        val some = listOf(
            k.many.replaceFirstChar { it.uppercase() } to "${all.size}", (if (k == Kind.TV) "Episodes" else if (k == Kind.MUSIC) "Tracks" else "Downloaded") to if (k == Kind.MOVIE) "${all.count { it.hasFile }}" else "${all.sumOf { it.have }} of ${all.sumOf { it.total }}",
            "Missing" to (if (k == Kind.MOVIE) "${all.count { !it.hasFile }}" else count(all.sumOf { (it.total - it.have).coerceAtLeast(0) }, if (k == Kind.TV) "episode" else "track")), "Monitored" to "${all.count { it.monitored }}", "Size" to bytes(all.sumOf { it.size }), "${k.label} version" to (l.value?.first ?: "…"),
        )
        CardBlock(Modifier.widthIn(max = 720.dp)) { some.forEachIndexed { i, (a, b) -> FactRow(a, b, i > 0) } }
        l.data.error?.let { Text(it, color = C.danger, fontSize = 13.sp) }
        l.value?.second?.takeIf { it.isNotEmpty() }?.let { disks ->
            GroupLabel("DISK SPACE")
            CardBlock(Modifier.widthIn(max = 720.dp)) {
                disks.forEachIndexed { i, d ->
                    val total = d.long("totalSpace") ?: 0; val free = d.long("freeSpace") ?: 0
                    val used = if (total > 0) (total - free).toFloat() / total else 0f
                    if (i > 0) Hairline()
                    Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
                        Row { Text(d.str("path") ?: "", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text("${bytes(free)} free of ${bytes(total)}", color = C.textSecondary, fontSize = 13.sp) }
                        ProgressLine(used, color = if (used > 0.92f) C.danger else k.tint)
                    }
                }
            }
        }
    }
}

/** The same on a phone, laid out like the web: what it is, four numbers, its disks, and what can be done. */
@Composable
private fun PhoneServer(app: AppState, nav: Nav, arr: Arr, all: List<LibItem>, l: Load<Pair<String, List<J>>>) {
    val k = arr.kind
    val sheets = LocalSheets.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Pull(l.data.busy, l.again) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 28.dp, bottom = LocalClearance.current + 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Icon(when (k) { Kind.TV -> Ion.tv; Kind.MOVIE -> Ion.film; Kind.MUSIC -> Ion.musicalNotes }, 56.dp, k.tint)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(k.label, color = C.text, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("Version ${l.value?.first ?: "…"}", color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
            }
            NumberCard(listOf(
                k.many.replaceFirstChar { it.uppercase() } to "${all.size}", (if (k == Kind.TV) "Episodes" else if (k == Kind.MUSIC) "Tracks" else "Downloaded") to if (k == Kind.MOVIE) "${all.count { it.hasFile }}" else "${all.sumOf { it.have }}",
                "Missing" to if (k == Kind.MOVIE) "${all.count { !it.hasFile }}" else "${all.sumOf { (it.total - it.have).coerceAtLeast(0) }}", "On Disk" to bytes(all.sumOf { it.size }),
            ))
            l.data.error?.let { Text(it, color = C.danger, fontSize = 13.sp) }
            l.value?.second?.takeIf { it.isNotEmpty() }?.let { disks ->
                Column(Modifier.fillMaxWidth().border(1.dp, C.border, RoundedCornerShape(14.dp)).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    SmallHead("DISK SPACE")
                    disks.forEach { d ->
                        val total = d.long("totalSpace") ?: 0; val free = d.long("freeSpace") ?: 0
                        val used = if (total > 0) (total - free).toFloat() / total else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(d.str("path") ?: "", color = C.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                            ThinBar(used, if (used > 0.92f) C.danger else k.tint, height = 6)
                            Text("${bytes(free)} free of ${bytes(total)}", color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
            CardBlock {
                MenuRow("${k.label} Settings", Ion.settingsOutline, k.tint, first = true) { nav.go(Screen.Settings("service", k.service)) }
                arr.svc.config.baseUrl.takeIf { it.isNotBlank() }?.let { web -> MenuRow("View ${k.label} on Web", Ion.openOutline, k.tint) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(web))) }.onFailure { app.say("There’s no browser to open this in.", true) } } }
            }
            CardBlock {
                MenuRow("Update Library", Ion.refresh, k.tint, first = true) { app.act("Updating the whole library") { arr.refreshAll() } }
                MenuRow("Search All Missing", Ion.search, k.tint) { sheets.confirm("Search for everything missing?", "${k.label} looks for every monitored ${if (k == Kind.TV) "episode" else if (k == Kind.MUSIC) "album" else "movie"} you don’t have. This can start a lot of downloads at once.", "Search") { app.act("Searching for everything missing") { arr.searchMissing() } } }
                MenuRow("Unmonitor All Downloaded", Ion.bookmarkOutline, k.tint) {
                    val have = all.filter { it.monitored && (it.have > 0 || it.hasFile) }
                    if (have.isEmpty()) app.say("Nothing downloaded is being monitored.")
                    else sheets.confirm("Stop monitoring ${count(have.size, k.word)}?", "They stay in your library with their files. ${k.label} just stops looking for more.", "Stop monitoring") { app.act("Stopped monitoring ${count(have.size, k.word)}", { app.library.load(k, fresh = true) }) { arr.monitor(have.map { it.id }, false) } }
                }
            }
        }
    }
}
