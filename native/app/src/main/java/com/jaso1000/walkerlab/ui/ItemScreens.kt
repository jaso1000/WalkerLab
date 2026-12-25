@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import kotlinx.serialization.json.JsonElement
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.ApiError
import com.jaso1000.walkerlab.data.CinemaNotice
import com.jaso1000.walkerlab.data.cinemaNotice
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Arr
import com.jaso1000.walkerlab.data.Http
import com.jaso1000.walkerlab.data.J
import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.LibItem
import com.jaso1000.walkerlab.data.Music
import com.jaso1000.walkerlab.data.art
import com.jaso1000.walkerlab.data.at
import com.jaso1000.walkerlab.data.backdrop
import com.jaso1000.walkerlab.data.bytes
import com.jaso1000.walkerlab.data.count
import com.jaso1000.walkerlab.data.countdown
import com.jaso1000.walkerlab.data.day
import com.jaso1000.walkerlab.data.dbl
import com.jaso1000.walkerlab.data.int
import com.jaso1000.walkerlab.data.ints
import com.jaso1000.walkerlab.data.json
import com.jaso1000.walkerlab.data.list
import com.jaso1000.walkerlab.data.logo
import com.jaso1000.walkerlab.data.long
import com.jaso1000.walkerlab.data.moment
import com.jaso1000.walkerlab.data.objects
import com.jaso1000.walkerlab.data.poster
import com.jaso1000.walkerlab.data.rated
import com.jaso1000.walkerlab.data.scores
import com.jaso1000.walkerlab.data.sentence
import com.jaso1000.walkerlab.data.still
import com.jaso1000.walkerlab.data.str
import com.jaso1000.walkerlab.data.strs
import com.jaso1000.walkerlab.data.with
import com.jaso1000.walkerlab.data.yes
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.ZonedDateTime

private class Item(val item: J, val parts: List<J>, val profiles: List<J>) {
    val lib: LibItem by lazy { json.decodeFromJsonElement<LibItem>(item) }
}

// ---- What every library page can do ----
private class Doing(val app: AppState, val nav: Nav, val sheets: Sheets, val arr: Arr, val x: Item, val again: () -> Unit) {
    val k get() = arr.kind
    val id get() = x.lib.id
    val name get() = x.lib.name

    fun change(done: String? = null, work: suspend () -> Unit) { app.act(done, after = { again(); runCatching { app.library.load(k, fresh = true) } }) { work() } }

    fun monitored() = PageButton(if (x.lib.monitored) "Monitored" else "Monitor", if (x.lib.monitored) Ion.bookmark else Ion.bookmarkOutline, tint = if (x.lib.monitored) k.tint else null) {
        change(if (x.lib.monitored) "No longer monitored" else "Monitored") { arr.update(x.item.with("monitored" to !x.lib.monitored)) }
    }
    fun quality(): PageButton {
        val now = x.profiles.find { it.int("id") == x.lib.qualityProfileId }?.str("name")
        return PageButton(now ?: "Quality", Ion.optionsOutline) {
            sheets.menu("Quality profile", x.profiles.map { p -> Act(p.str("name") ?: "", selected = p.int("id") == x.lib.qualityProfileId) { change("Quality profile changed") { arr.update(x.item.with("qualityProfileId" to p.int("id"))) } } })
        }
    }
    fun search(primary: Boolean = false) = PageButton("Search", Ion.search, primary) {
        sheets.menu("Search", listOf(
            Act("Automatic search", "${k.label} picks the release", Ion.flashOutline) { app.act("Searching for “$name”") { arr.search(id) } },
            Act("Interactive search", "Choose a release yourself", Ion.listOutline) { nav.go(Screen.Releases(k, name, mapOf("${k.one}Id" to id))) },
        ))
    }
    fun remove() = Act("Remove from library", icon = Ion.trashOutline, danger = true) { removeItem(app, sheets, k, x.lib) { if ((nav.top.screen as? Screen.Item)?.id == id) nav.back() } }
    fun deleteFiles(ids: List<Int>, what: String) {
        if (ids.isEmpty()) { app.say("There are no files for $what."); return }
        sheets.confirm("Delete ${count(ids.size, "file")}?", "The files for $what are deleted for good. ${if (k == Kind.TV) "The show" else name} stays in your library.", "Delete") { change("Deleted ${count(ids.size, "file")}") { arr.deleteFiles(ids) } }
    }
    fun fileDetails(title: String, fileId: Int, what: String) = app.act { val f = arr.file(fileId); sheets.file(title, f) { deleteFiles(listOf(fileId), what) } }
}

@Composable
private fun loadItem(app: AppState, k: Kind, id: Int, parts: suspend Arr.() -> List<J>): Pair<Arr?, Load<Item>> {
    val setup by app.setup.collectAsState()
    val arr = remember(setup) { app.arr(k) }
    val l = rememberLoad("item", k, id) {
        if (arr == null) throw ApiError("${k.label} isn’t set up.")
        coroutineScope {
            val p = async { arr.parts() }
            val q = async { runCatching { arr.profiles() }.getOrDefault(emptyList()) }
            Item(arr.item(id), p.await(), q.await())
        }
    }
    LaunchedEffect(Unit) { runCatching { app.library.load(k) } }
    return arr to l
}

private fun Item.score(imdb: String?) = listOfNotNull((imdb?.toDoubleOrNull() ?: lib.rating)?.let { "★ %.1f".format(it) })
@Composable
private fun scoresOf(app: AppState, imdb: String?) = produceState<com.jaso1000.walkerlab.data.Scores?>(null, imdb) { value = app.scores(imdb) }.value

// ---- Opening it in the app that plays it (TV) ----
private const val WHOLPHIN = "com.github.damontecres.wholphin"
private const val PLEX = "com.plexapp.android"
/** The name of a title's page on Plex: same kind, then the closest title and year (one name can be two shows). */
internal fun plexSlug(r: JsonElement, title: String, year: Int, movie: Boolean): String? {
    fun plain(s: String) = s.lowercase().replace("&", "and").replace(Regex("[^a-z0-9]"), "")
    val want = plain(title)
    return r.at("MediaContainer").list("SearchResults").flatMap { it.list("SearchResult") }.mapNotNull { it.at("Metadata") as? J }.filter { it.str("type") == (if (movie) "movie" else "show") && it.str("slug") != null }.map { h ->
        val t = plain(h.str("title") ?: ""); val y = h.int("year") ?: 0
        val name = if (t == want) 4 else if (t.startsWith(want) || want.startsWith(t)) 2 else 0
        // A year alone says nothing: the name has to match at least in part.
        h to if (name == 0 || t.isEmpty()) 0 else name + if (year == 0 || y == 0) 0 else when (kotlin.math.abs(y - year)) { 0 -> 3; 1 -> 1; else -> -2 }
    }.maxByOrNull { it.second }?.takeIf { it.second >= 3 }?.first.str("slug")
}
private fun installed(ctx: Context, name: String) = runCatching { ctx.packageManager.getPackageInfo(name, 0) }.isSuccess
@Composable
private fun playIn(app: AppState, title: String, year: Int, movie: Boolean): List<PageButton> {
    val ctx = LocalContext.current
    if (!LocalTv.current) return emptyList()
    return remember(title) {
        listOfNotNull(
            if (installed(ctx, WHOLPHIN)) PageButton("Wholphin", Ion.play) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_SEARCH, Uri.parse("wholphin://search?query=" + Uri.encode(title))).setClassName(WHOLPHIN, "$WHOLPHIN.MainActivity").putExtra("query", title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { app.say("Couldn’t open Wholphin.", true) }
            } else null,
            if (installed(ctx, PLEX)) PageButton("Plex", Ion.play) {
                app.act {
                    val slug = plexSlug(Http.plex(title, movie), title, year, movie) ?: throw ApiError("Couldn’t find “$title” on Plex.")
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://watch.plex.tv/${if (movie) "movie" else "show"}/$slug")).setClassName(PLEX, "tv.plex.app.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } else null,
        )
    }
}

// ---- A movie ----
@Composable
fun MovieScreen(app: AppState, nav: Nav, id: Int) {
    val sheets = LocalSheets.current
    val (arr, l) = loadItem(app, Kind.MOVIE, id) { emptyList() }
    Whole(nav, l, C.accent) { x ->
        val m = x.item; val i = x.lib; val d = Doing(app, nav, sheets, arr!!, x, l.again)
        val s = scoresOf(app, m.str("imdbId"))
        val streamed = app.library.tags.collectAsState().value.let { app.library.streamed(Kind.MOVIE, i) }
        val file = m.int("movieFileId")?.takeIf { it > 0 }
        val about = aboutTitle(app, "movie", i.tmdbId)
        val region by app.region.collectAsState()
        val f by produceState(m.at("movieFile") as? J, file) { value = file?.let { n -> runCatching { arr.file(n) }.getOrNull() ?: value } }
        val look = Look(
            i.title, i.images.poster(), i.images.backdrop(), i.images.logo(), listOfNotNull(i.year.takeIf { it > 0 }?.toString(), rated(m.str("certification")), minutes(m.int("runtime"))) + (if (LocalTv.current) x.score(s?.imdb) + listOfNotNull(s?.tomatoes?.let { "🍅 $it" }) else emptyList()),
            i.genres.take(4).joinToString(" / ").ifEmpty { null }, m.str("overview"), cinemaNotice(i),
            state = when {
                i.hasFile -> if (streamed) "Streaming" to C.info else "Downloaded · ${bytes(i.size)}" to C.success
                streamed -> "Streaming · not found yet" to C.accent
                !i.monitored -> "Not downloaded" to C.textSecondary
                else -> movieStands(i)
            },
        ).let { if (LocalTv.current) it else it.copy(top = it.state!!.first.substringBefore(" · ").let { w -> if (streamed && !i.hasFile) "Streaming · Not found yet" else w } to it.state.second, facts = listOfNotNull(rated(m.str("certification")), i.year.takeIf { y -> y > 0 }?.toString(), minutes(m.int("runtime"))), kind = i.genres.take(4).joinToString(" · ").ifEmpty { null }) }
        fun availability() = sheets.menu("Minimum availability", AVAILABILITY.map { (k, n) -> Act(n, selected = m.str("minimumAvailability") == k) { d.change("Changed") { arr.update(m.with("minimumAvailability" to k)) } } })
        fun deleteFile() = d.deleteFiles(listOfNotNull(file), "“${i.title}”")
        val more = PageButton("More", Ion.ellipsisHorizontal) {
            sheets.menu(i.title, listOfNotNull(
                Act("Minimum availability", AVAILABILITY.find { it.first == m.str("minimumAvailability") }?.second ?: sentence(m.str("minimumAvailability")), Ion.timeOutline) { availability() },
                Act("Update from disk", "Checks its file and details again", Ion.refresh) { app.act("Updating “${i.title}”") { arr.command("RefreshMovie", "movieIds" to listOf(id)) } },
                if (i.tmdbId > 0) Act("Open in Discover", "More like it, and where to stream it", Ion.compassOutline, C.green) { nav.go(Screen.Title("movie", i.tmdbId)) } else null,
                file?.let { Act("Delete file", "Keeps the movie in your library", Ion.documentOutline, danger = true) { deleteFile() } },
                d.remove(),
            ))
        }
        val tv = LocalTv.current
        TitlePage(nav, look, if (tv) playIn(app, i.title, i.year, true) + listOf(d.search(), d.monitored(), d.quality(), more) else listOf(d.monitored(), d.quality(), d.search(), more), { gallery(app, nav, i, "movie", i.tmdbId) },
            first = f?.takeIf { file != null && !tv }?.let { x -> { FileBox(fileName(x), x, streamed) { deleteFile() } } }) {
            reviews(app, i.title, "movie", i.tmdbId, m.str("imdbId"), s, m.at("ratings").at("imdb").dbl("value"), m.at("ratings").at("tmdb").dbl("value"))
            if (tv) {
                f?.takeIf { file != null }?.let { item("file") { Facts(fileFacts(it, streamed), title = "File") } }
                castAndCrew(nav, about)
                whereToStream(nav, about, "movie", region)
            }
            item("facts") {
                Facts(some(
                    "Status" to sentence(i.status).takeIf { tv }, "In Theaters" to moment(i.inCinemas)?.day(), "Digital" to moment(i.digitalRelease)?.day(), "Disc" to moment(i.physicalRelease)?.day(),
                    "Studio" to m.str("studio"), "Language" to (m.at("originalLanguage").str("name") ?: language(about?.originalLanguage)), "Country" to about?.countries?.firstOrNull()?.name,
                    "Added" to moment(i.added)?.day(), (if (tv) "Available from" else "Min. Availability") to AVAILABILITY.find { it.first == m.str("minimumAvailability") }?.second, "Metacritic" to s?.metacritic?.takeIf { com.jaso1000.walkerlab.BuildConfig.TV },
                    "Storage" to if (streamed) "Streamed from Usenet" else null, "Folder" to i.path,
                ), about.tags, tap = mapOf("Min. Availability" to { availability() }), movie = true) { ProviderRow(nav, about, "movie", region) }
            }
            if (!tv) item("people") { CastBox(nav, about) }
        }
    }
}
private fun some(vararg all: Pair<String, String?>) = all.mapNotNull { (a, b) -> b?.takeIf { it.isNotBlank() }?.let { a to it } }

/** Why a movie that's looked out for isn't here yet. */
fun movieStands(i: LibItem): Pair<String, Color> = when (i.status) {
    "inCinemas" -> "In Theaters" to C.accent
    "announced", "tba" -> "Announced" to C.accent
    else -> "Missing" to C.danger
}
val AVAILABILITY = listOf("announced" to "Announced", "inCinemas" to "In Theaters", "released" to "Released")
/** Every poster there is of it, or just the library's own when TMDB can't say. */
private fun gallery(app: AppState, nav: Nav, i: LibItem, type: String, tmdb: Int) {
    if (app.tmdb.ready && tmdb > 0) { nav.go(Screen.Gallery(i.name, type, tmdb)); return }
    val all = i.images.mapNotNull { it.remoteUrl?.takeIf { u -> u.startsWith("http") } }; if (all.isNotEmpty()) nav.go(Screen.Gallery(i.name, pictures = all))
}

/** Spinner or problem until a page has something to show, with a way back on phones. */
@Composable
private fun <T : Any> Whole(nav: Nav, l: Load<T>, tint: Color, content: @Composable (T) -> Unit) {
    val v = l.value
    CompositionLocalProvider(LocalTint provides tint) { if (v != null) content(v) else Page("", { nav.back() }) { Ready(l) {} } }
}

// ---- A show ----
private fun J.aired() = moment(str("airDateUtc"))?.isBefore(ZonedDateTime.now()) == true
/** A show's episodes, each with its file. */
private suspend fun Arr.withFiles(series: Int): List<J> = coroutineScope {
    val files = async { runCatching { episodeFiles(series) }.getOrDefault(emptyMap()) }
    val all = episodes(series)
    files.await().let { f -> all.map { e -> f[e.int("episodeFileId")]?.takeIf { e.yes("hasFile") }?.let { e.with("episodeFile" to it) } ?: e } }
}
private fun seasonName(n: Int) = if (n == 0) "Specials" else "Season $n"

@Composable
fun SeriesScreen(app: AppState, nav: Nav, id: Int, from: Int?) {
    val tv = LocalTv.current
    val sheets = LocalSheets.current
    val (arr, l) = loadItem(app, Kind.TV, id) { withFiles(id) }
    Whole(nav, l, C.sonarr) { x ->
        val m = x.item; val i = x.lib; val d = Doing(app, nav, sheets, arr!!, x, l.again)
        val s = scoresOf(app, m.str("imdbId"))
        val streamed = app.library.tags.collectAsState().value.let { app.library.streamed(Kind.TV, i) }
        val seasons = m.list("seasons").sortedByDescending { it.int("seasonNumber") ?: 0 }
        val next = countdown(i.nextAiring)?.let { "Next episode ${it.lowercase()}" }
        val shows by app.library.shows.collectAsState()
        val tmdb = i.tmdbId.takeIf { it > 0 } ?: shows.entries.find { it.value.id == id }?.key ?: 0
        val about = aboutTitle(app, "tv", tmdb)
        val region by app.region.collectAsState()
        val look = Look(
            i.title, i.images.poster(), i.images.backdrop(), i.images.logo(), listOfNotNull(i.year.takeIf { it > 0 }?.toString(), rated(m.str("certification")), seasonCount(seasons.count { (it.int("seasonNumber") ?: 0) > 0 }), m.str("network"), sentence(i.status).ifEmpty { null }) + (if (tv) x.score(s?.imdb) + listOfNotNull(s?.tomatoes?.let { "🍅 $it" }) else if (s == null && about == null) x.score(null) else emptyList()),
            i.genres.take(4).joinToString(" / ").ifEmpty { null }, m.str("overview"),
            moment(m.str("firstAired"))?.takeIf { i.status == "upcoming" && it.isAfter(ZonedDateTime.now()) }?.let { CinemaNotice("Not out yet", "Starts ${it.day()}") },
            state = listOfNotNull(if (streamed) "Streaming" else null, "${i.have} of ${i.total} episodes", i.size.takeIf { it > 0 }?.let { bytes(it) }, next).joinToString(" · ") to if (i.missing(Kind.TV)) C.accent else if (streamed) C.info else C.success,
        ).let { if (tv) it else it.copy(facts = listOfNotNull(i.year.takeIf { y -> y > 0 }?.toString(), rated(m.str("certification")), m.str("network"), i.size.takeIf { b -> b > 0 }?.let { b -> bytes(b) }), kind = i.genres.take(4).joinToString(" · ").ifEmpty { null },
            badge = sentence(i.status).ifEmpty { null }?.let { w -> w to if (i.status == "ended") C.textMuted else if (i.status == "upcoming") C.accent else C.success }, top = ("Streaming" to C.info).takeIf { streamed }, note = moment(i.nextAiring)?.takeIf { t -> t.isAfter(ZonedDateTime.now()) }?.let { t -> "Next episode ${t.day()}" to C.sonarr }) }
        val more = PageButton("More", Ion.ellipsisHorizontal) {
            sheets.menu(i.title, listOfNotNull(
                Act("Update from disk", "Checks its files and details again", Ion.refresh) { app.act("Updating “${i.title}”") { arr.command("RefreshSeries", "seriesId" to id) } },
                if (tmdb > 0) Act("Open in Discover", "More like it, and where to stream it", Ion.compassOutline, C.green) { nav.go(Screen.Title("tv", tmdb)) } else null,
                Act("Delete all episode files", "Keeps the show in your library", Ion.documentOutline, danger = true) { d.deleteFiles(x.parts.filter { it.yes("hasFile") }.mapNotNull { it.int("episodeFileId") }.distinct(), "the whole show") },
                d.remove(),
            ))
        }
        fun seasonMenu(n: Int) = seasonMenu(d, m, n)
        val facts = some(
            "Status" to sentence(i.status), "Network" to m.str("network"), "Airs" to m.str("airTime"), "Type" to sentence(m.str("seriesType")), "First aired" to moment(m.str("firstAired"))?.day(), "Last aired" to moment(about?.lastAirDate)?.day(),
            "Language" to (m.at("originalLanguage").str("name") ?: language(about?.originalLanguage)), "Country" to about?.countries?.firstOrNull()?.name, "Added" to moment(i.added)?.day(), "Metacritic" to s?.metacritic?.takeIf { tv },
            "Storage" to if (streamed) "Streamed from Usenet" else null, "Folder" to i.path,
        )
        val rest: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            if (tv) {
                castAndCrew(nav, about)
                whereToStream(nav, about, "tv", region)
            }
            item("facts") { Facts(if (tv) facts else facts.filter { it.first != "Status" }, about.tags) { ProviderRow(nav, about, "tv", region) } }
            if (!tv) item("people") { CastBox(nav, about) }
        }
        val buttons = if (tv) playIn(app, i.title, i.year, false) + listOf(d.search(), d.monitored(), d.quality(), more) else listOf(d.monitored(), d.quality(), d.search(), more)

        if (tv) {
            val numbers = seasons.mapNotNull { it.int("seasonNumber") }.sortedBy { if (it == 0) Int.MAX_VALUE else it }
            // The latest season with something out, unless the page was opened at one.
            var season by keep("season") { mutableStateOf(from ?: x.parts.filter { it.aired() && it.int("seasonNumber") != 0 }.maxOfOrNull { it.int("seasonNumber") ?: 0 } ?: numbers.firstOrNull() ?: 1) }
            TitlePage(nav, look, buttons, tight = numbers.isNotEmpty(), first = if (numbers.isEmpty()) null else ({ TvSeasons(numbers, seasons, season, { season = it }, ::seasonMenu); key(season) { TvEpisodes(d, x.parts.filter { it.int("seasonNumber") == season }.sortedBy { it.int("episodeNumber") }, streamed) } })) { rest() }
            return@Whole
        }
        TitlePage(nav, look, buttons, { gallery(app, nav, i, "tv", tmdb) }, first = {
                    CardBlock(CARD) {
                        CardTitle("Seasons", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp))
                        seasons.forEach { q ->
                            val no = q.int("seasonNumber") ?: 0
                            val st = q.at("statistics"); val have = st.int("episodeFileCount") ?: 0; val all = st.int("episodeCount") ?: 0
                            Box(Modifier.padding(horizontal = 16.dp)) { Hairline() }
                            Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onLongClick = { seasonMenu(no) }, onClick = { nav.go(Screen.Season(id, no)) }) {
                                Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                                    val on = q.yes("monitored")
                                    IconTap(if (on) Ion.bookmark else Ion.bookmarkOutline, if (on) "Stop monitoring" else "Monitor", C.sonarr) { d.change { monitorSeason(arr, m, no, !on) } }
                                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                                        Text(seasonName(no), color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        st.long("sizeOnDisk")?.takeIf { it > 0 }?.let { Text(bytes(it), color = C.textSecondary, fontSize = 12.sp) }
                                    }
                                    Text("$have/$all", color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    IconTap(Ion.ellipsisVertical, "${seasonName(no)} menu", C.textSecondary) { seasonMenu(no) }
                                }
                            }
                        }
                    }
        }) {
            reviews(app, i.title, "tv", tmdb, m.str("imdbId"), s, null, about?.voteAverage)
            rest()
        }
    }
}

/** What can be done with a whole season. */
private fun seasonMenu(d: Doing, m: J, n: Int) {
    val on = m.list("seasons").find { it.int("seasonNumber") == n }.yes("monitored")
    d.sheets.menu(seasonName(n), listOf(
        Act("Automatic search", "Sonarr picks the releases", Ion.flashOutline) { d.app.act("Searching for ${seasonName(n)}") { d.arr.searchSeason(d.id, n) } },
        Act("Interactive search", "Choose a release yourself", Ion.listOutline) { d.nav.go(Screen.Releases(Kind.TV, "${d.name} · ${seasonName(n)}", mapOf("seriesId" to d.id, "seasonNumber" to n))) },
        Act(if (on) "Stop monitoring" else "Monitor", icon = if (on) Ion.bookmark else Ion.bookmarkOutline) { d.change(if (on) "No longer monitored" else "Monitored") { monitorSeason(d.arr, m, n, !on) } },
        Act("Delete episode files", icon = Ion.trashOutline, danger = true) { d.deleteFiles(seasonFiles(d.x.parts, n), seasonName(n)) },
    ))
}
private fun seasonFiles(eps: List<J>, n: Int) = eps.filter { it.int("seasonNumber") == n && it.yes("hasFile") }.mapNotNull { it.int("episodeFileId") }.distinct()

private suspend fun monitorSeason(arr: Arr, series: J, season: Int, on: Boolean) {
    // Asked for again first: the page's copy may be older than something changed elsewhere.
    val now = arr.item(series.int("id") ?: 0)
    arr.update(now.with("seasons" to now.list("seasons").map { if (it.int("seasonNumber") == season) it.with("monitored" to on) else it }))
}

@Composable
private fun TvSeasons(numbers: List<Int>, seasons: List<J>, at: Int, onPick: (Int) -> Unit, onMenu: (Int) -> Unit) {
    val chosen = remember { FocusRequester() }
    val state = rememberLazyListState((numbers.indexOf(at) - 1).coerceAtLeast(0))
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberRoomy()) {
        LazyRow(Modifier.focusRestorer(chosen).focusGroup(), state, contentPadding = PaddingValues(horizontal = SIDE_TV, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(numbers, key = { it }) { n ->
                val on = n == at
                val st = seasons.find { it.int("seasonNumber") == n }.at("statistics")
                val whole = (st.int("episodeCount") ?: 0) > 0 && (st.int("episodeFileCount") ?: 0) >= (st.int("episodeCount") ?: 0)
                Focusable(shape = RoundedCornerShape(8.dp), zoom = 1.05f, focusRequester = if (on) chosen else null, memoryKey = "season-$n", onLongClick = { onMenu(n) }, onClick = { if (on) onMenu(n) else onPick(n) }) {
                    Row(Modifier.background(if (on) C.sonarr else C.surfaceAlt).padding(horizontal = 11.dp, vertical = 5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        Text(seasonName(n), color = if (on) onTint(C.sonarr) else C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        if (whole) Icon(Ion.checkmarkCircle, 14.dp, if (on) onTint(C.sonarr) else C.success)
                    }
                }
            }
        }
    }
}

/** How an episode stands, in a word. */
private fun state(e: J, streamed: Boolean): Pair<String, Color> = when {
    e.yes("hasFile") -> if (streamed) "Streaming" to C.info else "Downloaded" to C.success
    !e.aired() -> "Not out yet" to C.textSecondary
    !e.yes("monitored") -> "Not monitored" to C.textMuted
    else -> "Missing" to C.danger
}

private fun episodeMenu(d: Doing, e: J) {
    val s = e.int("seasonNumber") ?: 0; val n = e.int("episodeNumber") ?: 0; val id = e.int("id") ?: 0
    val on = e.yes("monitored"); val file = e.int("episodeFileId")?.takeIf { e.yes("hasFile") && it > 0 }
    val name = "S$s E$n · ${e.str("title") ?: ""}"
    d.sheets.menu(name, listOfNotNull(
        e.str("overview")?.takeIf { it.isNotBlank() }?.let { o -> Act("What it’s about", icon = Ion.informationCircleOutline) { d.sheets.read(name, o) } },
        Act("Automatic search", "Sonarr picks the release", Ion.flashOutline) { d.app.act("Searching for S$s E$n") { d.arr.searchEpisodes(listOf(id)) } },
        Act("Interactive search", "Choose a release yourself", Ion.listOutline) { d.nav.go(Screen.Releases(Kind.TV, "${d.name} · S$s E$n", mapOf("episodeId" to id))) },
        Act(if (on) "Stop monitoring" else "Monitor", icon = if (on) Ion.bookmark else Ion.bookmarkOutline) { d.change(if (on) "No longer monitored" else "Monitored") { d.arr.monitorEpisodes(listOf(id), !on) } },
        file?.let { f -> Act("File details", fileLine(e.at("episodeFile") as? J).ifEmpty { null }, Ion.documentOutline) { d.fileDetails(name, f, "S$s E$n") } },
        file?.let { f -> Act("Delete file", icon = Ion.trashOutline, danger = true) { d.deleteFiles(listOf(f), "S$s E$n") } },
    ))
}

@Composable
private fun TvEpisodes(d: Doing, eps: List<J>, streamed: Boolean) {
    if (eps.isEmpty()) { Text("No episodes listed.", color = C.textMuted, modifier = Modifier.padding(horizontal = SIDE_TV, vertical = 12.dp)); return }
    MediaRow(null, eps, { "${it.int("id")}" }) { _, e ->
        val st = state(e, streamed)
        Column(Modifier.width(200.dp).alpha(if (e.aired() || e.yes("hasFile")) 1f else 0.6f)) {
            Focusable(Modifier.fillMaxWidth().aspectRatio(16f / 9f), memoryKey = "ep-${e.int("id")}", onLongClick = { episodeMenu(d, e) }, onClick = { episodeMenu(d, e) }) {
                Box(Modifier.fillMaxSize().background(C.surfaceAlt), contentAlignment = Alignment.Center) {
                    val pic = e.art().still()
                    if (pic != null) AsyncImage(pic, e.str("title"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ion.tvOutline, 30.dp, C.textMuted)
                    MonitorMark(e.yes("monitored"), C.sonarr, Modifier.align(Alignment.TopStart).padding(7.dp))
                    if (e.yes("hasFile")) RoundMark(if (streamed) Mark.Streaming else Mark.Have, Modifier.align(Alignment.TopEnd).padding(7.dp))
                }
            }
            Text("${e.int("episodeNumber")}. ${e.str("title") ?: ""}", color = C.text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Row { Text(st.first, color = st.second, fontSize = 13.sp, lineHeight = 16.sp); moment(e.str("airDateUtc"))?.let { Text(" · ${it.day()}", color = C.textSecondary, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1) } }
        }
    }
}

/** The top of a list to pick from: what it is, a way to look through it, and "Tap to select all". */
@Composable
private fun PickHead(title: String, query: String, onQuery: (String) -> Unit, hint: String, allPicked: Boolean, onAll: () -> Unit) {
    var looking by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.text, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            IconTap(Ion.search, hint, C.textSecondary) { looking = !looking; if (!looking) onQuery("") }
        }
        Focusable(zoom = 1f, onClick = onAll) { Text(if (allPicked) "Tap to select none" else "Tap to select all", color = C.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        if (looking) Field(query, onQuery, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), hint, Ion.search, imeAction = androidx.compose.ui.text.input.ImeAction.Search, background = C.surface)
    }
}
@Composable
private fun PickBox(on: Boolean, name: String, tint: Color, onClick: () -> Unit) = IconTap(if (on) Ion.checkbox else Ion.squareOutline, if (on) "Leave out $name" else "Pick $name", if (on) tint else C.textSecondary, onClick)

/** Phones: a season's episodes. Tapping one opens it out, its bookmark looks out for it or stops, and its box picks it. */
@Composable
fun SeasonScreen(app: AppState, nav: Nav, series: Int, season: Int) {
    val sheets = LocalSheets.current
    val (arr, l) = loadItem(app, Kind.TV, series) { withFiles(series) }
    var open by keep("open") { mutableStateOf(-1) }
    var picked by remember { mutableStateOf(emptySet<Int>()) }
    var query by rememberSaveable { mutableStateOf("") }
    BackClearsSearch(query) { query = "" }
    androidx.activity.compose.BackHandler(picked.isNotEmpty()) { picked = emptySet() }
    CompositionLocalProvider(LocalTint provides C.sonarr) { Page(l.value?.lib?.title ?: "", { nav.back() }, trailing = { IconTap(Ion.refresh, "Refresh", C.text) { l.again() } }) {
        Ready(l) { x ->
            val d = Doing(app, nav, sheets, arr!!, x, l.again)
            val streamed = app.library.tags.collectAsState().value.let { app.library.streamed(Kind.TV, x.lib) }
            val all = x.parts.filter { it.int("seasonNumber") == season }.sortedBy { it.int("episodeNumber") }
            val eps = all.filter { query.isBlank() || it.str("title").orEmpty().contains(query.trim(), true) || it.str("episodeNumber") == query.trim() }
            val every = eps.mapNotNull { it.int("id") }.toSet()
            Box(Modifier.fillMaxSize()) {
                Pull(l.data.busy, l.again) {
                    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = LocalClearance.current + 90.dp)) {
                        item("head") { PickHead(seasonName(season), query, { query = it }, "Search episodes", every.isNotEmpty() && picked.containsAll(every)) { picked = if (picked.containsAll(every)) emptySet() else every } }
                        if (eps.isEmpty()) item { Text(if (all.isEmpty()) "No episodes listed." else "No episode matches “${query.trim()}”.", color = C.textSecondary, modifier = Modifier.padding(24.dp)) }
                        items(eps, key = { it.int("id") ?: 0 }) { e ->
                            val id = e.int("id") ?: 0
                            EpisodeRow(d, e, streamed, open == id, id in picked, { picked = if (id in picked) picked - id else picked + id }) { open = if (open == id) -1 else id }
                        }
                    }
                }
                if (picked.isNotEmpty()) PickBar(picked.size, Modifier.align(Alignment.BottomCenter)) {
                    val chosen = all.filter { it.int("id") in picked }
                    fun go(work: (List<Int>) -> Unit) { val ids = picked.toList(); picked = emptySet(); work(ids) }
                    IconTap(Ion.search, "Search for the picked ones", C.text) { go { ids -> app.act("Searching for ${count(ids.size, "episode")}") { arr.searchEpisodes(ids) } } }
                    IconTap(Ion.bookmark, "Monitor", C.sonarr) { go { ids -> d.change("Monitored") { arr.monitorEpisodes(ids, true) } } }
                    IconTap(Ion.bookmarkOutline, "Stop monitoring", C.text) { go { ids -> d.change("No longer monitored") { arr.monitorEpisodes(ids, false) } } }
                    IconTap(Ion.trashOutline, "Delete files", C.danger) { d.deleteFiles(chosen.filter { it.yes("hasFile") }.mapNotNull { it.int("episodeFileId") }.distinct(), count(chosen.size, "episode")) }
                }
            }
        }
    } }
}

@Composable
private fun EpisodeRow(d: Doing, e: J, streamed: Boolean, open: Boolean, picked: Boolean, onPick: () -> Unit, onClick: () -> Unit) {
    val id = e.int("id") ?: 0; val s = e.int("seasonNumber"); val n = e.int("episodeNumber")
    val on = e.yes("monitored")
    fun watch() = d.change(if (on) "Episode $n is no longer monitored" else "Episode $n is monitored") { d.arr.monitorEpisodes(listOf(id), !on) }
    val file = e.at("episodeFile") as? J
    val st = when {
        e.yes("hasFile") -> listOfNotNull(if (streamed) "Streaming" else null, fileLine(file).ifEmpty { if (streamed) null else "Downloaded" }).joinToString(" · ") to if (streamed) C.info else C.success
        !e.aired() -> "Unaired" to C.sonarr
        else -> "Missing" to C.danger
    }
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onLongClick = onPick, onClick = onClick) {
            Row(Modifier.fillMaxWidth().background(if (picked) C.sonarr.copy(alpha = 0.12f) else Color.Transparent).padding(start = 6.dp, end = 6.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTap(if (on) Ion.bookmark else Ion.bookmarkOutline, if (on) "Stop monitoring episode $n" else "Monitor episode $n", if (on) C.sonarr else C.textMuted, ::watch)
                Box(Modifier.width(94.dp).aspectRatio(16f / 9f).alpha(if (e.aired() || e.yes("hasFile")) 1f else 0.5f).clip(RoundedCornerShape(6.dp)).background(C.surfaceAlt), contentAlignment = Alignment.Center) {
                    val pic = e.art().still()
                    if (pic != null) AsyncImage(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ion.tvOutline, 22.dp, C.textMuted)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp), Arrangement.spacedBy(1.dp)) {
                    Text("E$n · ${e.str("title") ?: ""}", color = C.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    moment(e.str("airDateUtc"))?.let { Text(it.day(), color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1) }
                    Text(st.first, color = st.second, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PickBox(picked, "episode $n", C.sonarr, onPick)
            }
        }
        if (open) Column(Modifier.padding(bottom = 10.dp)) {
            e.str("overview")?.takeIf { it.isNotBlank() }?.let { Text(it, color = C.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 5.dp), Arrangement.spacedBy(8.dp)) {
                Focusable(shape = RoundedCornerShape(10.dp), onClick = ::watch) { Box(Modifier.size(38.dp).background(C.surface), contentAlignment = Alignment.Center) { Icon(if (on) Ion.bookmark else Ion.bookmarkOutline, 16.dp, if (on) C.sonarr else C.textMuted) } }
                SmallTile("Auto", Ion.search) { d.app.act("Searching for S$s E$n") { d.arr.searchEpisodes(listOf(id)) } }
                SmallTile("Manual", Ion.documentTextOutline) { d.nav.go(Screen.Releases(Kind.TV, "${d.name} · S$s E$n", mapOf("episodeId" to id))) }
            }
            if (file != null) FileBox("%s - S%02dE%02d - %s".format(d.name, s, n, e.str("title") ?: ""), file, streamed, open = true) { d.deleteFiles(listOfNotNull(file.int("id")), "S$s E$n") }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SmallTile(label: String, icon: String, tint: Color = C.text, onClick: () -> Unit) = Focusable(Modifier.weight(1f), shape = RoundedCornerShape(10.dp), onClick = onClick) {
    Row(Modifier.fillMaxWidth().background(C.surface).height(38.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(icon, 15.dp, tint); Text(label, color = C.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

// ---- An artist ----
/** Last.fm's words come with links in them. */
fun plain(html: String?): String? = html?.replace(Regex("<a [^>]*>.*?</a>\\.?.*$", RegexOption.DOT_MATCHES_ALL), "")?.replace(Regex("<[^>]+>"), "")?.replace("&quot;", "\"")?.replace("&amp;", "&")?.trim()?.ifEmpty { null }

@Composable
fun ArtistScreen(app: AppState, nav: Nav, id: Int) {
    val sheets = LocalSheets.current
    val (arr, l) = loadItem(app, Kind.MUSIC, id) { albums(id) }
    Whole(nav, l, C.lidarr) { x ->
        val m = x.item; val i = x.lib; val d = Doing(app, nav, sheets, arr!!, x, l.again)
        val albums = x.parts.sortedByDescending { it.str("releaseDate") ?: "" }
        fun cover(a: J, size: Int = 250) = arr.picture(a.art(), "cover", a.int("id") ?: 0, "album", size)
        val stand = remember(x) { albums.firstOrNull { a -> a.art().any { it.coverType == "cover" } }?.let { cover(it, 500) } }
        val poster = i.images.firstOrNull { it.coverType == "poster" }?.let { arr.picture(i.images, "poster", id) } ?: stand
        val bio by produceState(m.str("overview"), i.name) { if (app.svc("lastfm") != null) runCatching { plain(Music(app).artist(i.name).at("bio").str("summary")) }.getOrNull()?.let { value = it } }
        val look = Look(
            i.name, poster, i.images.firstOrNull { it.coverType == "fanart" }?.let { arr.picture(i.images, "fanart", id, size = 720) } ?: poster, null, listOfNotNull(sentence(m.str("artistType")).ifEmpty { null }, sentence(i.status).ifEmpty { null }, count(albums.size, "album")) + x.score(null),
            i.genres.take(4).joinToString(" / ").ifEmpty { null }, bio, square = true, state = "${i.have} of ${i.total} tracks" + (if (i.size > 0) " · ${bytes(i.size)}" else "") to if (i.missing(Kind.MUSIC)) C.accent else C.success,
        ).let { if (LocalTv.current) it else it.copy(facts = listOf("${i.have} of ${i.total} tracks", bytes(i.size)).take(if (i.size > 0) 2 else 1), kind = i.genres.take(4).joinToString(" · ").ifEmpty { null }, heading = "About", stars = i.rating?.takeIf { r -> r > 0 }?.let { r -> "%.1f".format(r) },
            top = sentence(i.status).ifEmpty { null }?.let { w -> w to if (i.status == "ended") C.textMuted else C.success }) }
        fun albumMenu(a: J) {
            val on = a.yes("monitored"); val aid = a.int("id") ?: 0; val name = a.str("title") ?: ""
            sheets.menu(name, listOf(
                Act("Open", icon = Ion.discOutline) { nav.go(Screen.Album(id, aid)) },
                Act("Automatic search", "Lidarr picks the release", Ion.flashOutline) { app.act("Searching for “$name”") { arr.searchAlbums(listOf(aid)) } },
                Act("Interactive search", "Choose a release yourself", Ion.listOutline) { nav.go(Screen.Releases(Kind.MUSIC, "${i.name} · $name", mapOf("artistId" to id, "albumId" to aid))) },
                Act(if (on) "Stop monitoring" else "Monitor", icon = if (on) Ion.bookmark else Ion.bookmarkOutline) { d.change(if (on) "No longer monitored" else "Monitored") { arr.monitorAlbums(listOf(aid), !on) } },
            ))
        }
        val more = PageButton("More", Ion.ellipsisHorizontal) { sheets.menu(i.name, listOfNotNull(if (app.svc("lastfm") != null) Act("Open in Discover", "Top songs and similar artists", Ion.compassOutline, C.green) { nav.go(Screen.MusicArtist(i.name)) } else null, d.remove())) }
        val tv = LocalTv.current
        val albumsCard: @Composable () -> Unit = {
            if (albums.isNotEmpty()) CardBlock(CARD) {
                CardTitle("Albums", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp))
                albums.forEach { a ->
                    val st = a.at("statistics"); val on = a.yes("monitored"); val title = a.str("title") ?: ""
                    Box(Modifier.padding(horizontal = 16.dp)) { Hairline() }
                    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onLongClick = { albumMenu(a) }, onClick = { nav.go(Screen.Album(id, a.int("id") ?: 0)) }) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(C.surfaceAlt), contentAlignment = Alignment.Center) { cover(a).let { if (it != null) AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ion.musicalNotes, 18.dp, C.textMuted) } }
                            IconTap(if (on) Ion.bookmark else Ion.bookmarkOutline, if (on) "Stop monitoring $title" else "Monitor $title", C.lidarr) { d.change(if (on) "No longer monitored" else "Monitored") { arr.monitorAlbums(listOfNotNull(a.int("id")), !on) } }
                            Column(Modifier.weight(1f)) {
                                Text(title + (a.str("releaseDate")?.take(4)?.let { " ($it)" } ?: ""), color = C.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                st.long("sizeOnDisk")?.takeIf { it > 0 }?.let { Text(bytes(it), color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp) }
                            }
                            Text("${st.int("trackFileCount") ?: 0}/${st.int("trackCount") ?: 0}", color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            IconTap(Ion.ellipsisVertical, "Album menu", C.textSecondary) { albumMenu(a) }
                        }
                    }
                }
                Box(Modifier.height(6.dp))
            }
        }
        TitlePage(nav, look, if (tv) listOf(d.search(), d.monitored(), d.quality(), more) else listOf(d.monitored(), d.quality(), d.search(), more), if (poster != null) ({ nav.go(Screen.Gallery(i.name, pictures = listOf(poster))) }) else null, first = albumsCard.takeIf { !tv }) {
            if (tv) item("albums") { MediaRow("Albums", albums, { "${it.int("id")}" }) { _, a -> AlbumCard(a, cover(a), { albumMenu(a) }) { nav.go(Screen.Album(id, a.int("id") ?: 0)) } } }
            item("facts") { Facts(some("Type" to sentence(m.str("artistType")), "Status" to sentence(i.status).takeIf { tv }, "Added" to moment(i.added)?.day(), "Folder" to i.path), if (tv) emptyList() else i.genres) }
        }
    }
}

@Composable
private fun AlbumCard(a: J, cover: String?, onHold: () -> Unit, onClick: () -> Unit) {
    val st = a.at("statistics"); val have = st.int("trackFileCount") ?: 0; val all = st.int("trackCount") ?: 0
    Column(Modifier.width(140.dp)) {
        Focusable(Modifier.fillMaxWidth().aspectRatio(1f), memoryKey = "album-${a.int("id")}", onLongClick = onHold, onClick = onClick) {
            Box(Modifier.fillMaxSize().background(C.surfaceAlt)) {
                if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                MonitorMark(a.yes("monitored"), C.lidarr, Modifier.align(Alignment.TopStart).padding(7.dp))
                RoundMark(if (all > 0 && have >= all) Mark.Have else Mark.Waiting, Modifier.align(Alignment.TopEnd).padding(7.dp))
            }
        }
        Text(a.str("title") ?: "", color = C.text, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(listOfNotNull(a.str("releaseDate")?.take(4), "$have of $all").joinToString(" · "), color = C.textSecondary, fontSize = 13.sp, lineHeight = 16.sp)
    }
}

/** An album's tracks. */
@Composable
fun AlbumScreen(app: AppState, nav: Nav, artist: Int, id: Int) {
    val sheets = LocalSheets.current
    val setup by app.setup.collectAsState()
    val arr = remember(setup) { app.arr(Kind.MUSIC) }
    val l = rememberLoad("album", id) {
        if (arr == null) throw ApiError("Lidarr isn’t set up.")
        coroutineScope { val a = async { arr.album(id) }; val f = async { arr.trackFiles(id) }; Triple(a.await(), arr.tracks(id).sortedBy { it.int("absoluteTrackNumber") ?: 0 }, f.await().associateBy { it.int("id") }) }
    }
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptySet<Int>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf(-1) }
    fun done() { picking = false; picked = emptySet() }
    BackClearsSearch(query) { query = "" }
    androidx.activity.compose.BackHandler(picking || picked.isNotEmpty()) { done() }
    CompositionLocalProvider(LocalTint provides C.lidarr) { Page(l.value?.first?.at("artist").str("artistName") ?: "Album", { nav.back() }, trailing = { if (!LocalTv.current) IconTap(Ion.refresh, "Refresh", C.text) { l.again() } }) {
        Ready(l) { (a, whole, files) ->
            val name = a.str("title") ?: ""
            val tracks = whole.filter { query.isBlank() || it.str("title").orEmpty().contains(query.trim(), true) }
            fun file(t: J) = files[t.int("trackFileId")].takeIf { t.yes("hasFile") }
            fun delete(ids: List<Int>, what: String) {
                if (ids.isEmpty()) app.say("There are no files for $what.")
                else sheets.confirm("Delete ${count(ids.size, "file")}?", "The files for $what are deleted for good.", "Delete") { done(); app.act("Deleted ${count(ids.size, "file")}", { l.again() }) { arr!!.deleteFiles(ids) } }
            }
            Box(Modifier.fillMaxSize()) { Pull(l.data.busy, l.again) {
            val head: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            val cover = arr!!.picture(a.art(), "cover", id, "album")
                            Focusable(Modifier.size(104.dp), memoryKey = "cover", enabled = cover != null, onClick = { cover?.let { nav.go(Screen.Gallery(name, pictures = listOf(it))) } }) { Box(Modifier.fillMaxSize().background(C.surfaceAlt)) { if (cover != null) AsyncImage(cover, "Cover", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(name, color = C.text, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)
                                Text(listOfNotNull(a.str("releaseDate")?.take(4), count(whole.size, "track"), "${whole.count { it.yes("hasFile") }} downloaded", files.values.sumOf { it.long("size") ?: 0 }.takeIf { it > 0 }?.let { bytes(it) }).joinToString(" · "), color = C.textSecondary, fontSize = 13.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TileButton("Search", Ion.search) {
                                sheets.menu(name, listOf(
                                    Act("Automatic search", "Lidarr picks the release", Ion.flashOutline) { app.act("Searching for “$name”") { arr!!.searchAlbums(listOf(id)) } },
                                    Act("Interactive search", "Choose a release yourself", Ion.listOutline) { nav.go(Screen.Releases(Kind.MUSIC, name, mapOf("artistId" to artist, "albumId" to id))) },
                                ))
                            }
                            val on = a.yes("monitored")
                            TileButton(if (on) "Monitored" else "Monitor", if (on) Ion.bookmark else Ion.bookmarkOutline, if (on) C.lidarr else C.text) { app.act(if (on) "No longer monitored" else "Monitored", { l.again() }) { arr!!.monitorAlbums(listOf(id), !on) } }
                            if (LocalTv.current) TileButton("Select", Ion.checkbox, if (picking) C.lidarr else C.text) { if (picking) done() else picking = true }
                            // The remote gets here sooner than to a bar under a long list.
                            val some = LocalTv.current && picking && picked.isNotEmpty()
                            TileButton(if (some) "Delete ${count(picked.size, "track")}" else "Delete files", Ion.trashOutline, C.danger) { if (some) delete(whole.filter { it.int("id") in picked }.mapNotNull { file(it)?.int("id") }.distinct(), count(picked.size, "track")) else delete(whole.mapNotNull { file(it)?.int("id") }.distinct(), "“$name”") }
                        }
                    }
            }
            if (!LocalTv.current) {
                val every = tracks.mapNotNull { it.int("id") }.toSet()
                LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = LocalClearance.current + 90.dp)) {
                    item("head") { Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { head() } }
                    item("pick") { PickHead("Tracks", query, { query = it }, "Search tracks", every.isNotEmpty() && picked.containsAll(every)) { picked = if (picked.containsAll(every)) emptySet() else every } }
                    if (tracks.isEmpty()) item { Text(if (whole.isEmpty()) "No tracks listed." else "No track matches “${query.trim()}”.", color = C.textSecondary, modifier = Modifier.padding(24.dp)) }
                    items(tracks, key = { it.int("id") ?: 0 }) { t ->
                        val tid = t.int("id") ?: 0
                        val f = file(t)
                        val secs = (t.long("duration") ?: 0) / 1000
                        val on = tid in picked
                        val pick = { picked = if (on) picked - tid else picked + tid }
                        Hairline()
                        Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onLongClick = pick, onClick = { if (f != null) opened = if (opened == tid) -1 else tid else app.say("This track hasn’t been downloaded. Search looks for the whole album.") }) {
                            Row(Modifier.fillMaxWidth().background(if (on) C.lidarr.copy(alpha = 0.12f) else Color.Transparent).padding(start = 6.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                PickBox(on, t.str("title") ?: "", C.lidarr, pick)
                                Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                                    Text("${t.int("absoluteTrackNumber") ?: ""}. ${t.str("title") ?: ""}", color = C.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Row {
                                        Text(if (f != null) fileLine(f).ifEmpty { "Downloaded" } else "Missing", color = if (f != null) C.success else C.danger, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
                                        if (secs > 0) Text(" · %d:%02d".format(secs / 60, secs % 60), color = C.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                                    }
                                }
                            }
                        }
                        if (f != null && opened == tid) FileBox("${a.at("artist").str("artistName") ?: name} - ${t.int("absoluteTrackNumber") ?: ""}. ${t.str("title") ?: ""}", f, open = true) { delete(listOfNotNull(f.int("id")), "“${t.str("title")}”") }
                    }
                }
            } else RowGrid(min = 380.dp) {
                wide("head") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        head()
                        if (whole.size > 6) Field(query, { query = it }, Modifier.widthIn(max = 560.dp), "Search tracks", Ion.search, imeAction = androidx.compose.ui.text.input.ImeAction.Search, background = C.surface)
                    }
                }
                if (tracks.isEmpty()) empty(if (whole.isEmpty()) "No tracks listed." else "No track matches “${query.trim()}”.")
                items(tracks.size, key = { "t-${tracks[it].int("id")}" }) { n ->
                    val t = tracks[n]
                    val tid = t.int("id") ?: 0
                    val f = file(t)
                    val secs = (t.long("duration") ?: 0) / 1000
                    val on = tid in picked
                    fun toggle() { picking = true; picked = if (on) picked - tid else picked + tid }
                    RowCard("${t.int("absoluteTrackNumber") ?: n + 1}. ${t.str("title") ?: ""}", showPicture = false, memoryKey = "track-$tid", onLongClick = ::toggle, trailing = if (picking) ({ Icon(if (on) Ion.checkbox else Ion.squareOutline, 22.dp, if (on) C.lidarr else C.textSecondary, label = if (on) "Picked" else "Not picked") }) else null, lines = listOf(
                        listOfNotNull(if (secs > 0) "%d:%02d".format(secs / 60, secs % 60) else null, fileLine(f).ifEmpty { null }).joinToString(" · ") to C.textSecondary, (if (f != null) "Downloaded" else "Missing") to if (f != null) C.success else C.danger,
                    )) {
                        if (picking) toggle()
                        else if (f != null) sheets.file(t.str("title") ?: "", f) { delete(listOfNotNull(f.int("id")), "“${t.str("title")}”") }
                        else app.say("This track hasn’t been downloaded. Search looks for the whole album.")
                    }
                }
            } }
                if (picked.isNotEmpty() && !LocalTv.current) PickBar(picked.size, Modifier.align(Alignment.BottomCenter)) {
                    IconTap(Ion.trashOutline, "Delete the picked files", C.danger) { delete(whole.filter { it.int("id") in picked }.mapNotNull { file(it)?.int("id") }.distinct(), count(picked.size, "track")) }
                }
            }
        }
    } }
}
