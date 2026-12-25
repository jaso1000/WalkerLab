package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---- A title on Discover ----
@Composable
fun TitleScreen(app: AppState, nav: Nav, type: String, id: Int) {
    val movie = type == "movie"
    val kind = if (movie) Kind.MOVIE else Kind.TV
    val setup by app.setup.collectAsState()
    val region by app.region.collectAsState()
    val movies by app.library.movies.collectAsState(); val shows by app.library.shows.collectAsState()
    val gone by app.library.deleted.collectAsState(); val tags by app.library.tags.collectAsState()
    val l = rememberLoad("title", type, id) { app.tmdb.detail(type, id, full = true) }
    val more by produceState(emptyList<TmdbItem>()) { value = runCatching { app.tmdb.recommendations(type, id) }.getOrDefault(emptyList()) }
    LaunchedEffect(Unit) { app.library.loadForDiscover() }
    val d = l.value ?: app.tmdb.peek(type, id)
    if (d == null) { Page("", { nav.back() }) { Ready(l) {} }; return }
    val scores by produceState<Scores?>(null, d.imdbId, d.externalIds) { value = app.scores(d.imdbId ?: d.externalIds?.imdbId) }
    val have = (if (movie) movies else shows)[id]
    val stands = remember(have, gone, tags) { app.library.standing(type, id) }
    val look = Look(
        d.label, d.posterPath, d.backdropPath, d.logo()?.let { Img.logo(it) },
        listOfNotNull(d.year, contentRating(d, region), if (movie) minutes(d.runtime) else seasonCount(d.numberOfSeasons), if (LocalTv.current) null else d.networks.firstOrNull()?.name) + if (!LocalTv.current) emptyList() else listOfNotNull(d.voteAverage?.takeIf { it > 0 }?.let { "★ %.1f".format(it) }, scores?.imdb?.let { "IMDb $it" }, scores?.tomatoes?.let { "🍅 $it" }),
        d.genres.take(4).joinToString(" / ") { it.name }.ifEmpty { null }, d.overview, cinemaNotice(d, movie, region, streaming = d.watchProviders?.results?.get(region)?.flatrate?.isNotEmpty() == true),
        state = when (stands) {
            Standing.Have -> "In your library" to C.success
            Standing.Streaming -> "Streaming" to C.info
            Standing.Waiting -> (if (have!!.monitored) "Waiting in ${kind.label}" else "In ${kind.label}, not monitored") to C.accent
            Standing.Deleted -> "You had this before and deleted it" to C.danger
            null -> null
        },
    ).let { if (LocalTv.current) it else it.copy(top = it.state, kind = d.genres.take(4).joinToString(" · ") { g -> g.name }.ifEmpty { null }, stars = listOfNotNull(d.voteAverage?.takeIf { v -> v > 0 }?.let { v -> "%.1f".format(v) }, scores?.tomatoes?.let { t -> "  🍅 $t" }).joinToString(" ").ifEmpty { null }) }
    val main = when {
        have != null -> PageButton("Open in Library", serviceIcon(kind), primary = true) { nav.go(Screen.Item(kind, have.id)) }
        !setup.isOn(kind.service) || setup.configs[kind.service] == null -> PageButton("Set up ${kind.label}", Ion.settingsOutline, primary = true) { nav.go(Screen.Settings("service", kind.service)) }
        else -> PageButton("Add to ${kind.label}", Ion.add, primary = true, tint = kind.tint) { nav.go(Screen.AddTitle(kind, id)) }
    }
    val art = PageButton("Artwork", Ion.imageOutline) { nav.go(Screen.Gallery(d.label, type, id)) }
    CompositionLocalProvider(LocalTint provides if (have != null || !LocalTv.current) C.green else kind.tint) {
        val tv = LocalTv.current
        TitlePage(nav, look, listOf(main) + if (LocalTv.current) listOf(art) else emptyList(), art.onClick) {
            reviews(app, d.label, type, id, d.imdbId ?: d.externalIds?.imdbId, scores, null, d.voteAverage)
            if (tv) { castAndCrew(nav, d); whereToStream(nav, d, type, region) }
            if (more.isNotEmpty() && tv) item("more") { MediaRow("More Like This", more, { "${it.id}" }) { _, t -> TitleCard(app, nav, t, type, "more", t.date?.take(4)) } }
            item("facts") {
                val dates = d.releaseDates?.results?.let { r -> r.find { it.country == region } ?: r.find { it.country == "US" } }?.dates.orEmpty()
                fun out(vararg types: Int) = dates.filter { it.type in types }.minByOrNull { it.date }?.let { moment(it.date)?.day() }
                Facts(listOf(
                    "In Theaters" to if (movie) out(2, 3) ?: moment(d.releaseDate)?.day() else null, "Digital" to if (movie) out(4) else null, "Disc" to if (movie) out(5) else null,
                    "Network" to d.networks.firstOrNull()?.name, "First aired" to moment(d.firstAirDate)?.day(), "Last aired" to moment(d.lastAirDate)?.day(),
                    "Studio" to d.companies.firstOrNull()?.name, "Status" to d.status, "Language" to language(d.originalLanguage), "Country" to d.countries.firstOrNull()?.name, "Metacritic" to scores?.metacritic?.takeIf { tv },
                ).mapNotNull { (a, b) -> b?.let { a to it } }, d.tags, movie = movie) { ProviderRow(nav, d, type, region) }
            }
            if (!tv) {
                item("people") { CastBox(nav, d) }
                if (more.isNotEmpty()) item("more") { Box(Modifier.padding(top = 12.dp)) { MediaRow("More Like This", more, { "${it.id}" }) { _, t -> TitleCard(app, nav, t, type, "more", t.date?.take(4)) } } }
            }
        }
    }
}

// ---- Adding ----
private val MONITOR_TV = listOf("all" to "All episodes", "future" to "Future episodes", "missing" to "Missing episodes", "existing" to "Existing episodes", "pilot" to "Pilot episode", "firstSeason" to "First season", "lastSeason" to "Latest season", "none" to "None")
private val MONITOR_MUSIC = listOf("all" to "All albums", "future" to "Future albums", "missing" to "Missing albums", "existing" to "Existing albums", "latest" to "Latest album", "first" to "First album", "none" to "None")

private class Ways(val found: J, val profiles: List<J>, val folders: List<J>, val tags: List<J>, val metadata: List<J>)

/** What a lookup found is called, and its picture. */
private fun J.called() = str("title") ?: str("artistName") ?: ""
private fun J.face() = str("remotePoster") ?: art().poster()

/** Quality, where it goes, what to look out for: then add. */
@Composable
fun AddTitleScreen(app: AppState, nav: Nav, s: Screen.AddTitle) {
    val k = s.kind
    val sheets = LocalSheets.current
    val streaming = app.library.streaming
    val l = rememberLoad("ways", k, s.tmdb) {
        val arr = app.arr(k) ?: throw ApiError("${k.label} isn’t set up yet. Add it in Settings.")
        coroutineScope {
            val f = async { s.found ?: app.library.match(k.tmdb, s.tmdb!!) }
            val p = async { arr.profiles() }; val r = async { arr.folders() }; val t = async { arr.tags() }; val m = async { arr.metadataProfiles() }
            Ways(f.await(), p.await(), r.await(), t.await(), m.await())
        }
    }
    CompositionLocalProvider(LocalTint provides k.tint) {
        Page("Add to ${k.label}", { nav.back() }) {
            Ready(l) { w ->
                val keep = streaming.keepFolders(w.folders)
                val to = streaming.setup(w.tags, w.folders)
                var profile by rememberSaveable { mutableIntStateOf(app.library.lastProfile(k)?.takeIf { id -> w.profiles.any { it.int("id") == id } } ?: w.profiles.firstOrNull()?.int("id") ?: 0) }
                var stream by rememberSaveable { mutableStateOf(false) }
                var folder by rememberSaveable { mutableStateOf(keep.firstOrNull() ?: "") }
                var monitored by rememberSaveable { mutableStateOf(true) }
                var monitor by rememberSaveable { mutableStateOf("all") }
                var availability by rememberSaveable { mutableStateOf("released") }
                var metadata by rememberSaveable { mutableIntStateOf(w.metadata.firstOrNull()?.int("id") ?: 0) }
                var search by rememberSaveable { mutableStateOf(true) }
                var busy by remember { mutableStateOf(false) }
                val name = w.found.called()
                val here = w.found.int("id")?.takeIf { it > 0 }
                val add = {
                    busy = true
                    app.act("Added “$name”") {
                        try {
                            val made = app.library.add(k, w.found, profile, if (stream) to!!.folder else folder, if (stream) listOf(to!!.tag) else emptyList(), monitored, search, monitor, availability, metadata.takeIf { k == Kind.MUSIC })
                            if (!stream) app.library.rememberProfile(k, profile)
                            made.int("id")?.let { if (nav.top.screen == s) nav.swap(Screen.Item(k, it)) }
                        } finally { busy = false }
                    }
                    Unit
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 10.dp).padding(bottom = LocalClearance.current).widthIn(max = 720.dp), Arrangement.spacedBy(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(80.dp).height(if (k == Kind.MUSIC) 80.dp else 120.dp).clip(RoundedCornerShape(10.dp)).background(C.surfaceAlt)) { w.found.face()?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                            Text(name, color = C.text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text(listOfNotNull(w.found.int("year")?.takeIf { it > 0 }?.toString(), w.found.str("network") ?: w.found.str("studio"), w.found.str("disambiguation")?.ifBlank { null }).joinToString(" · "), color = C.textSecondary, fontSize = 13.sp)
                        }
                    }
                    w.found.str("overview")?.takeIf { it.isNotBlank() }?.let { Story(name, it, 4) }
                    if (here != null) { ActionButton("Open in Library", serviceIcon(k), primary = true, initial = true) { nav.swap(Screen.Item(k, here)) }; return@Column }
                    ActionButton("Add to ${k.label}", Ion.add, primary = true, modifier = if (LocalTv.current) Modifier else Modifier.fillMaxWidth(), busy = busy, initial = true, enabled = w.profiles.isNotEmpty() && (stream || folder.isNotEmpty()), onClick = add)
                    if (!stream && folder.isEmpty()) Text("${k.label} has no root folder yet. Add one in ${k.label} first.", color = C.danger, fontSize = 14.sp)
                    CardBlock {
                        var first = true
                        @Composable fun row(label: String, value: String, vararg from: Pair<String, () -> Unit>) { val f = first; first = false; ListRow(label, value = value, chevron = true, divider = !f) { sheets.menu(label, from.map { (n, go) -> Act(n, selected = n == value, onClick = go) }) } }
                        row("Quality profile", w.profiles.find { it.int("id") == profile }?.str("name") ?: "None", *w.profiles.map { p -> (p.str("name") ?: "") to { profile = p.int("id") ?: 0 } }.toTypedArray())
                        if (k == Kind.MUSIC) row("Metadata profile", w.metadata.find { it.int("id") == metadata }?.str("name") ?: "None", *w.metadata.map { p -> (p.str("name") ?: "") to { metadata = p.int("id") ?: 0 } }.toTypedArray())
                        if (to != null) row("Storage", if (stream) "Stream from Usenet" else "Keep a copy", "Keep a copy" to { stream = false }, "Stream from Usenet" to { stream = true; bestProfile(w.profiles)?.let { profile = it } })
                        if (!stream) row("Root folder", folder, *keep.map { f -> f to { folder = f } }.toTypedArray())
                        if (k == Kind.MOVIE) { row("Minimum availability", AVAILABILITY.first { it.first == availability }.second, *AVAILABILITY.map { (v, n) -> n to { availability = v } }.toTypedArray()); ListRow("Monitored", toggle = monitored) { monitored = !monitored } }
                        else (if (k == Kind.TV) MONITOR_TV else MONITOR_MUSIC).let { o -> row("Monitor", o.first { it.first == monitor }.second, *o.map { (v, n) -> n to { monitor = v } }.toTypedArray()) }
                        ListRow("Search when added", "Starts looking for it straight away", toggle = search) { search = !search }
                    }
                }
            }
        }
    }
}

/** Looking for something new for a library. */
@Composable
fun AddScreen(app: AppState, nav: Nav, s: Screen.Add) {
    val k = s.kind
    val sheets = LocalSheets.current
    var query by rememberSaveable { mutableStateOf(s.term) }
    val found = keep("found") { Loaded<List<J>>() }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { found.value = null; return@LaunchedEffect }
        if (found.value != null && !found.busy && found.error == null && shownFor[found] == q) return@LaunchedEffect
        delay(450)
        found.load { (app.arr(k) ?: throw ApiError("${k.label} isn’t set up yet.")).lookup(q).also { shownFor[found] = q } }
    }
    CompositionLocalProvider(LocalTint provides k.tint) {
        Page("Add ${k.word}", { nav.back() }) {
            Field(query, { query = it }, Modifier.padding(horizontal = side(), vertical = 4.dp).widthIn(max = 560.dp), "Search ${k.label}", Ion.search, imeAction = ImeAction.Search, background = C.surface)
            val all = found.value
            if (found.busy && all == null) Loading()
            else if (found.error != null) Problem(found.error!!) { val q = query; query = ""; query = q }
            else RowGrid {
                if (all == null) empty("Type a name to look for.") else if (all.isEmpty()) empty("Nothing found for “${query.trim()}”.")
                itemsIndexed(all.orEmpty().distinctBy { it.int("tvdbId") ?: it.int("tmdbId") ?: it.str("foreignArtistId") }, key = { n, x -> "${x.int("tvdbId") ?: x.int("tmdbId") ?: x.str("foreignArtistId") ?: n}" }) { n, x ->
                    val here = x.int("id")?.takeIf { it > 0 }
                    RowCard(
                        x.called() + (x.int("year")?.takeIf { it > 0 }?.let { " ($it)" } ?: ""), x.face(),
                        listOf((x.str("network") ?: x.str("studio") ?: x.str("disambiguation") ?: "") to C.textSecondary, (if (here != null) "In your library" else "") to C.success, (x.str("overview") ?: "") to C.textSecondary),
                        square = k == Kind.MUSIC, memoryKey = "add-$n", onLongClick = { x.str("overview")?.let { sheets.read(x.called(), it) } },
                    ) { if (here != null) nav.go(Screen.Item(k, here)) else look(app, nav, k, x) }
                }
            }
        }
    }
}
/** A result's own page first, where what it's about, who's in it and Add are. Straight to adding when TMDB can't say. */
private fun look(app: AppState, nav: Nav, k: Kind, x: J) {
    if (k == Kind.MUSIC || !app.tmdb.ready) { nav.go(Screen.AddTitle(k, found = x)); return }
    val from = nav.top.screen
    app.act {
        val id = x.int("tmdbId")?.takeIf { it > 0 } ?: runCatching { app.tmdb.fromTvdb(x.int("tvdbId") ?: 0) }.getOrNull()
        if (nav.top.screen == from) nav.go(if (id != null) Screen.Title(k.tmdb, id) else Screen.AddTitle(k, found = x))
    }
}
/** What each list of results was looked for with, so coming back doesn't look again. */
private val shownFor = java.util.WeakHashMap<Any, String>()

// ---- An artist on Discover ----
@Composable
fun MusicArtistScreen(app: AppState, nav: Nav, name: String) {
    val sheets = LocalSheets.current
    val music = remember { Music(app) }
    val l = rememberLoad("artist", name) { music.artist(name) as? J ?: throw ApiError("Last.fm doesn’t know this artist.") }
    val pic by produceState<String?>(null) { value = music.picture(name) }
    val tracks by produceState(emptyList<J>()) { value = runCatching { music.tracks(name) }.getOrDefault(emptyList()) }
    val similar by produceState(emptyList<String>()) { value = runCatching { music.similar(name) }.getOrDefault(emptyList()) }
    LaunchedEffect(Unit) { runCatching { app.library.load(Kind.MUSIC) } }
    val have = app.library.items.collectAsState().value[Kind.MUSIC]?.find { it.name.equals(name, true) }
    val a = l.value
    if (a == null) { Page(name, { nav.back() }) { Ready(l) {} }; return }
    val main = when {
        have != null -> PageButton("Open in Library", Ion.musicalNotesOutline, primary = true) { nav.go(Screen.Item(Kind.MUSIC, have.id)) }
        app.arr(Kind.MUSIC) == null -> PageButton("Set up Lidarr", Ion.settingsOutline, primary = true) { nav.go(Screen.Settings("service", "lidarr")) }
        else -> PageButton("Add to Lidarr", Ion.add, primary = true, tint = C.lidarr) {
            app.act {
                val all = app.arr(Kind.MUSIC)!!.lookup(name)
                val hit = all.find { it.str("artistName").equals(name, true) } ?: throw ApiError("Lidarr couldn’t find “$name”.")
                nav.go(Screen.AddTitle(Kind.MUSIC, found = hit))
            }
        }
    }
    val heard = listOfNotNull(a.at("stats").long("listeners")?.let { "%,d listeners".format(it) }, a.at("stats").long("playcount")?.let { "%,d plays".format(it) })
    val tv = LocalTv.current
    val tags = a.at("tags").list("tag").take(8).mapNotNull { it.str("name") }
    CompositionLocalProvider(LocalTint provides if (have != null || !tv) C.green else C.lidarr) {
        TitlePage(nav, Look(name, pic, pic, facts = heard, heading = "About", top = have?.let { "In your library" to C.success }, kind = tags.takeIf { tv }?.joinToString(" / ")?.ifEmpty { null }, overview = plain(a.at("bio").str("content") ?: a.at("bio").str("summary")), square = true, state = have?.let { "In your library" to C.success }), listOf(main)) {
            if (!tv) item("tags") { TagBox(tags) }
            if (tracks.isNotEmpty() && tv) item("tracks") { Facts(tracks.mapIndexed { i, t -> "${i + 1}. ${t.str("name")}" to (t.long("listeners")?.let { "%,d listeners".format(it) } ?: "") }, title = "Top Songs") }
            if (similar.isNotEmpty()) item("similar") { MediaRow("Similar Artists", similar, { it }) { _, n -> ArtistCard(app, nav, n, "similar") } }
            if (tracks.isNotEmpty() && !tv) item("tracks") {
                CardBlock(CARD) { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
                    CardTitle("Top Tracks", Modifier.padding(bottom = 10.dp))
                    tracks.forEach { t -> IconFact(t.str("name") ?: "", t.long("listeners")?.let { "%,d listeners".format(it) } ?: "", C.green, Ion.musicalNote) }
                } }
            }
        }
    }
}

// ---- Choosing a release ----
@Composable
fun ReleasesScreen(app: AppState, nav: Nav, s: Screen.Releases) {
    val k = s.kind
    val sheets = LocalSheets.current
    val l = rememberLoad("releases") { (app.arr(k) ?: throw ApiError("${k.label} isn’t set up.")).releases(s.params) }
    var query by rememberSaveable { mutableStateOf("") }
    BackClearsSearch(query) { query = "" }
    fun grab(r: J) = app.act("Sent to your download client") { app.arr(k)!!.grab(r); if (nav.top.screen == s) nav.back() }
    CompositionLocalProvider(LocalTint provides k.tint) {
        val tv = LocalTv.current
        Page(if (tv) "Choose a release" else "Releases" + (l.value?.let { " (${it.size})" } ?: ""), { nav.back() }, close = true) {
            Text(s.title, color = C.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = side()))
            if (l.value == null && l.data.error == null) { Centered { androidx.compose.material3.CircularProgressIndicator(color = k.tint); Text("Asking your indexers. This can take a minute.", color = C.textSecondary, fontSize = 14.sp) }; return@Page }
            Ready(l) { all ->
                Field(query, { query = it }, Modifier.padding(horizontal = side(), vertical = 8.dp).widthIn(max = 560.dp), "Search releases", Ion.search, imeAction = ImeAction.Search, background = C.surface)
                val shown = remember(all, query) { all.filter { query.isBlank() || it.str("title").orEmpty().contains(query.trim(), true) } }
                RowGrid(min = 420.dp) {
                    if (shown.isEmpty()) empty("No releases found.")
                    itemsIndexed(shown, key = { n, r -> "$n-${r.str("guid")}" }) { n, r ->
                        val bad = r.yes("rejected")
                        val age = r.dbl("age")?.let { count(Math.round(it).toInt(), "day") }
                        RowCard(r.str("title") ?: "", showPicture = false, initial = n == 0, memoryKey = "release-$n",
                            badge = if (tv) null else Say(r.at("quality").at("quality").str("name") ?: "Unknown", k.tint, listOfNotNull(r.long("size")?.let { bytes(it) }, age, r.str("indexer"), r.int("seeders")?.let { "$it seeders" }).joinToString(" · "), icon = if (bad) Ion.alertCircle to C.danger else null),
                            under = if (!tv && bad) listOf((r.strs("rejections").firstOrNull() ?: "Not recommended") to C.danger) else emptyList(),
                            lines = if (!tv) emptyList() else listOf(
                            listOfNotNull(r.at("quality").at("quality").str("name"), r.long("size")?.let { bytes(it) }, age).joinToString(" · ") to k.tint,
                            listOfNotNull(r.str("indexer"), r.int("seeders")?.let { "$it seeders" }).joinToString(" · ") to C.textSecondary, (if (bad) r.strs("rejections").firstOrNull() ?: "Not recommended" else "") to C.danger,
                        )) {
                            if (!bad) sheets.confirm("Download this release?", r.str("title") ?: "", "Download") { grab(r) }
                            else sheets.confirm("${k.label} wouldn’t pick this one", r.strs("rejections").joinToString("\n") { "• $it" }.ifEmpty { "It didn’t say why." }, "Download anyway") { grab(r) }
                        }
                    }
                }
            }
        }
    }
}

// ---- Putting a finished download where it belongs ----
private class Files(val files: List<J>, val qualities: List<J>, val episodes: Map<Int, List<J>>)

@Composable
fun ImportScreen(app: AppState, nav: Nav, s: Screen.Import) {
    val k = s.kind
    val sheets = LocalSheets.current
    val l = rememberLoad("files") {
        val arr = app.arr(k) ?: throw ApiError("${k.label} isn’t set up.")
        coroutineScope {
            val q = async { arr.qualities() }
            val f = arr.imports(s.download)
            val e = if (k == Kind.TV) f.mapNotNull { it.at("series").int("id") }.distinct().map { id -> async { id to arr.episodes(id) } }.associate { it.await() } else emptyMap()
            Files(f, q.await(), e)
        }
    }
    CompositionLocalProvider(LocalTint provides k.tint) {
        val tv = LocalTv.current
        Page("Manual Import", { nav.back() }, close = true) {
            Ready(l) { x ->
                fun sure(f: J) = f.at(k.one) != null && (k != Kind.TV || f.list("episodes").isNotEmpty())
                var picked by remember(x) { mutableStateOf(x.files.indices.filter { sure(x.files[it]) }.toSet()) }
                var episode by remember(x) { mutableStateOf(emptyMap<Int, J>()) }
                var quality by remember(x) { mutableStateOf(emptyMap<Int, J>()) }
                val go = {
                                val chosen = picked.sorted()
                                if (chosen.any { x.files[it].at(k.one) == null }) { app.say("One of those files matches no ${k.word}. Leave it out, or import it in ${k.label} itself.", true) }
                                else app.act("Importing") {
                                    app.arr(k)!!.command("ManualImport", "importMode" to "auto", "files" to chosen.map { n ->
                                        val f = x.files[n]
                                        val q = quality[n]?.let { obj("quality" to it.at("quality"), "revision" to f.at("quality").at("revision")) } ?: f.at("quality")
                                        val common = arrayOf("path" to f.str("path"), "folderName" to f.str("folderName"), "quality" to q, "languages" to f.at("languages"), "releaseGroup" to f.str("releaseGroup"), "downloadId" to (f.str("downloadId") ?: s.download))
                                        if (k == Kind.TV) some(*common, "seriesId" to f.at("series").int("id"), "seasonNumber" to f.int("seasonNumber"), "episodeIds" to (episode[n]?.let { listOf(it.int("id")) } ?: f.list("episodes").map { it.int("id") }))
                                        else some(*common, "movieId" to f.at("movie").int("id"))
                                    })
                                    if (nav.top.screen == s) nav.back()
                                }
                }
                Box(Modifier.fillMaxSize()) {
                RowGrid(min = 420.dp) {
                    wide("go") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(s.title, color = C.textSecondary, fontSize = 14.sp, lineHeight = 19.sp)
                            if (tv) ActionButton("Import ${count(picked.size, "file")}", Ion.downloadOutline, primary = true, enabled = picked.isNotEmpty(), initial = true) { go() }
                        }
                    }
                    if (x.files.isEmpty()) empty("There are no files to import in this download.")
                    itemsIndexed(x.files) { n, f ->
                        val whose = f.at(k.one)
                        CardBlock {
                            val on = n in picked
                            ListRow(f.str("name") ?: f.str("relativePath") ?: f.str("path") ?: "", listOfNotNull(whose.str("title") ?: "Matches nothing", f.long("size")?.let { bytes(it) }, f.str("releaseGroup")).joinToString(" · "), icon = if (on) Ion.checkbox else Ion.squareOutline, tint = if (on) k.tint else C.textSecondary, divider = false, memoryKey = "file-$n") { picked = if (on) picked - n else picked + n }
                            if (k == Kind.TV) {
                                val season = x.episodes[whose.int("id")].orEmpty().filter { it.int("seasonNumber") == f.int("seasonNumber") }
                                val now = episode[n]?.let { listOf(it) } ?: f.list("episodes")
                                ListRow("Episode", value = now.joinToString { "S${it.int("seasonNumber")} E${it.int("episodeNumber")}" }.ifEmpty { "Choose" }, chevron = true, memoryKey = "episode-$n") {
                                    if (season.isEmpty()) app.say("There’s no list of episodes for this season.", true)
                                    else sheets.menu("Which episode?", season.map { e -> Act("${e.int("episodeNumber")}. ${e.str("title")}", selected = now.singleOrNull()?.int("id") == e.int("id")) { episode = episode + (n to e); if (whose != null) picked = picked + n } })
                                }
                            }
                            ListRow("Quality", value = (quality[n] ?: f.at("quality")).at("quality").str("name") ?: "Unknown", chevron = true, memoryKey = "quality-$n") { sheets.menu("Quality", x.qualities.map { q -> Act(q.str("title") ?: "") { quality = quality + (n to q) } }) }
                            f.list("rejections").mapNotNull { it.str("reason") }.takeIf { it.isNotEmpty() }?.let { r -> Hairline(); Text(r.joinToString("\n") { "• $it" }, color = C.danger, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(14.dp)) }
                        }
                    }
                    // Room to scroll the last file clear of the button.
                    if (!tv) wide("room") { Box(Modifier.height(64.dp)) }
                }
                if (!tv) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(C.background).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = LocalClearance.current + 12.dp)) { ActionButton("Import Selected (${picked.size})", null, primary = true, modifier = Modifier.fillMaxWidth(), enabled = picked.isNotEmpty()) { go() } }
                }
            }
        }
    }
}
