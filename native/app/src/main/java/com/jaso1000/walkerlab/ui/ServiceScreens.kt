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

// ---- Usenet downloads ----
@Composable
fun DownloadsScreen(app: AppState, nav: Nav, service: String) {
    val m = serviceMeta(service)
    val setup by app.setup.collectAsState()
    val svc = remember(setup) { app.svc(service) }
    if (svc == null) { SectionPage(app, m.section!!) { NotSetUp(nav, service, m.label) }; return }
    val dl = remember(svc) { Downloads(svc) }
    val sheets = LocalSheets.current
    val tint = m.tint
    val q = rememberLoad("queue-$service", every = 3) { dl.queue() }
    val tv = LocalTv.current
    fun all(v: DownloadQueue) = app.act(if (v.paused) "Downloads resumed" else "Downloads paused", { q.again() }) { dl.pauseAll(!v.paused) }
    SectionPage(app, m.section!!, {
        if (tv) q.value?.let { v -> RoundButton(if (v.paused) Ion.play else Ion.pause, if (v.paused) "Resume all" else "Pause all", tint) { all(v) } }
    }) {
        TabPages(listOf("Queue", "History"), tint, aside = { q.value?.let { v -> Aside(if (v.paused) "Paused" else v.speed, listOfNotNull(v.left.ifBlank { null }, v.remaining.ifBlank { null }?.let { "$it left" }).takeIf { v.jobs.isNotEmpty() }?.joinToString(" · "), tint) } }) { tab ->
            if (tab == 0) Ready(q) { v ->
                Pull(q.data.busy, q.again) {
                    RowGrid {
                        if (tv) wide("sum") {
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                Text(if (v.paused) "Paused" else v.speed, color = if (v.paused) C.accent else C.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                if (v.jobs.isNotEmpty()) Text(listOf(v.remaining.ifBlank { null }?.let { "$it left" }, v.left.ifBlank { null }).filterNotNull().joinToString(" · "), color = C.textSecondary, fontSize = 14.sp)
                            }
                        }
                        if (v.jobs.isEmpty()) empty("Nothing is downloading.")
                        items(v.jobs, key = { it.id }) { j ->
                            fun menu() = sheets.menu(j.name, listOfNotNull(
                                    Act(if (j.paused) "Resume" else "Pause", icon = if (j.paused) Ion.play else Ion.pause) { app.act(null, { q.again() }) { dl.pause(j, !j.paused) } },
                                    if (j.index > 0) Act("Move to the top", icon = Ion.arrowUp) { app.act(null, { q.again() }) { dl.move(j, -j.index) } } else null,
                                    if (j.index > 0) Act("Move up", icon = Ion.arrowUp) { app.act(null, { q.again() }) { dl.move(j, -1) } } else null,
                                    if (j.index < v.jobs.size - 1) Act("Move down", icon = Ion.arrowDown) { app.act(null, { q.again() }) { dl.move(j, 1) } } else null,
                                    Act("Delete", "What’s been downloaded so far goes too", Ion.trashOutline, danger = true) { sheets.confirm("Delete this download?", j.name, "Delete") { app.act("Deleted", { q.again() }) { dl.remove(j) } } },
                                ))
                            RowCard(j.name, showPicture = false, memoryKey = "job-${j.id}", initial = j === v.jobs.first(), progress = j.percent, tint = if (j.paused) C.textMuted else tint, lines = listOf(
                                listOfNotNull(j.status, "${(j.percent * 100).toInt()}%", j.left.takeIf { it.isNotBlank() && !j.paused && it != "0:00:00" }).joinToString(" · ") to if (!tv) C.textSecondary else if (j.paused) C.textMuted else tint, "${j.remaining} left of ${j.size}" to C.textSecondary,
                            ), trailing = if (tv) null else ({
                                Column {
                                    listOf(Triple(Ion.chevronUp, -1, j.index > 0), Triple(Ion.chevronDown, 1, j.index < v.jobs.size - 1)).forEach { (icon, by, can) ->
                                        Focusable(shape = RoundedCornerShape(8.dp), enabled = can, onClick = { app.act(null, { q.again() }) { dl.move(j, by) } }) { Box(Modifier.size(34.dp, 30.dp), contentAlignment = Alignment.Center) { Icon(icon, 18.dp, if (can) C.text else C.textMuted.copy(alpha = 0.4f), label = if (by < 0) "Move up" else "Move down") } }
                                    }
                                }
                                IconTap(Ion.ellipsisVertical, "Download menu", C.textSecondary) { menu() }
                            })) { menu() }
                        }
                    }
                    if (!tv) Focusable(Modifier.align(Alignment.BottomCenter).padding(bottom = LocalClearance.current + 14.dp), shape = CircleShape, onClick = { all(v) }) { Box(Modifier.size(58.dp).background(tint), contentAlignment = Alignment.Center) { Icon(if (v.paused) Ion.play else Ion.pause, 26.dp, onTint(tint), label = if (v.paused) "Resume all" else "Pause all") } }
                }
            } else {
                val h = rememberLoad("history-$service") { dl.history() }
                Ready(h) { all ->
                    Pull(h.data.busy, h.again) {
                        RowGrid {
                            if (all.isEmpty()) empty("Nothing has finished yet.")
                            itemsIndexed(all, key = { n, d -> "$n-${d.id}" }) { n, d ->
                                RowCard(d.name, showPicture = false, memoryKey = "done-${d.id}", initial = n == 0, badge = Say(sentence(d.status), if (d.failed) C.danger else if (d.status == "Completed") C.success else tint, d.size), under = listOf(d.problem to C.danger)) {
                                    sheets.read(d.name, listOf(d.status, d.size, d.problem, d.folder).filter { it.isNotBlank() }.joinToString("\n\n"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Torrents ----
@Composable
fun TorrentsScreen(app: AppState, nav: Nav, service: String) {
    val m = serviceMeta(service)
    val setup by app.setup.collectAsState()
    val svc = remember(setup) { app.svc(service) }
    if (svc == null) { SectionPage(app, m.section!!) { NotSetUp(nav, service, m.label) }; return }
    val tr = remember(svc) { Torrents(svc) }
    val sheets = LocalSheets.current
    val tint = m.tint
    val q = rememberLoad("torrents-$service", every = 3) { tr.all() }
    val tv = LocalTv.current
    SectionPage(app, m.section!!, {
        q.value?.takeIf { it.isNotEmpty() }?.let { v ->
            val idle = v.all { it.paused }
            RoundButton(if (idle) Ion.play else Ion.pause, if (idle) "Resume all" else "Pause all", tint) { app.act(if (idle) "Torrents resumed" else "Torrents paused", { q.again() }) { tr.pause(v.map { it.id }, !idle) } }
        }
    }) {
        TabPages(TORRENT_TABS, tint, aside = { q.value?.let { v -> Aside(count(v.size, "torrent"), "↓ ${speed(v.sumOf { it.down })} · ↑ ${speed(v.sumOf { it.up })}", tint) } }, under = {
            if (tv) q.value?.let { v -> Text("↓ ${speed(v.sumOf { it.down })}   ↑ ${speed(v.sumOf { it.up })}", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = side(), vertical = 6.dp)) }
        }) { tab ->
            Ready(q) { v ->
                val shown = v.onTab(tab)
                Pull(q.data.busy, q.again) {
                    RowGrid {
                        if (shown.isEmpty()) empty(if (tab == 0) "There are no torrents." else "Nothing here.")
                        items(shown, key = { it.id }) { t ->
                            val color = if (t.bad) C.danger else if (t.paused) C.textMuted else if (t.done >= 1f) C.success else tint
                            fun gone(files: Boolean) = app.act("Removed", { q.again() }) { tr.remove(listOf(t.id), files) }
                            fun menu() = sheets.menu(t.name, listOf(
                                    Act(if (t.paused) "Resume" else "Pause", icon = if (t.paused) Ion.play else Ion.pause) { app.act(null, { q.again() }) { tr.pause(listOf(t.id), !t.paused) } },
                                    Act("Remove", "Keeps the files", Ion.closeCircle) { gone(false) },
                                    Act("Remove and delete files", icon = Ion.trashOutline, danger = true) { sheets.confirm("Delete its files too?", "“${t.name}” and everything it downloaded are deleted for good.", "Delete") { gone(true) } },
                                ))
                            RowCard(t.name, showPicture = false, memoryKey = "torrent-${t.id}", initial = t === shown.first(), progress = t.done, tint = if (tv) color else tint,
                                trailing = if (tv) null else ({ IconTap(Ion.ellipsisVertical, "Torrent menu", C.textSecondary) { menu() } }),
                                badge = if (tv) null else Say(t.state, if (t.bad) C.danger else if (t.paused) C.textMuted else if (t.done >= 1f) C.success else C.info, "${(t.done * 100).toInt()}% · ${bytes(t.size)}"),
                                under = if (tv) emptyList() else listOf(listOfNotNull("↓ ${speed(t.down)}", "↑ ${speed(t.up)}", "%.2f ratio".format(t.ratio), t.eta?.takeIf { t.done < 1f }?.let { "${lasting(it)} left" }).joinToString(" · ") to C.textSecondary),
                                lines = if (!tv) emptyList() else listOf(
                                listOfNotNull(t.state, if (t.done < 1f) "${(t.done * 100).toInt()}%" else null, t.eta?.takeIf { t.done < 1f }?.let { lasting(it) }).joinToString(" · ") to color,
                                listOfNotNull(bytes(t.size), if (t.down > 0) "↓ ${speed(t.down)}" else null, if (t.up > 0) "↑ ${speed(t.up)}" else null, "ratio %.2f".format(t.ratio)).joinToString(" · ") to C.textSecondary,
                            )) { menu() }
                        }
                    }
                }
            }
        }
    }
}

// ---- Requests ----
private val ASKED = listOf("pending" to "Pending", "all" to "All", "approved" to "Approved", "processing" to "Processing", "available" to "Available", "failed" to "Failed")
private fun asked(r: J): Pair<String, Color> = when {
    r.int("status") == 3 -> "Declined" to C.danger
    r.int("status") == 1 -> "Waiting for an answer" to C.info
    else -> when (r.at("media").int("status")) { 5 -> "Available" to C.success; 4 -> "Partly available" to C.success; 3 -> "Processing" to C.accent; else -> "Approved" to C.accent }
}

@Composable
fun RequestsScreen(app: AppState, nav: Nav) {
    val setup by app.setup.collectAsState()
    val svc = remember(setup) { app.svc("overseerr") }
    val m = serviceMeta("overseerr")
    if (svc == null) { SectionPage(app, "requests") { NotSetUp(nav, "overseerr", m.label) }; return }
    val rq = remember(svc) { Requests(svc) }
    val sheets = LocalSheets.current
    // A request only carries numbers; what they're called is asked for once each.
    val titles = keep("titles") { androidx.compose.runtime.snapshots.SnapshotStateMap<String, Pair<String, String?>>() }
    SectionPage(app, "requests") {
        TabPages(ASKED.map { it.second }, m.tint) { tab ->
            val filter = ASKED[tab].first
            var more by keep("more-$filter") { mutableStateOf(emptyList<J>()) }
            var end by keep("end-$filter") { mutableStateOf(false) }
            val l = rememberLoad("requests", filter) { rq.list(filter).list("results").also { more = emptyList(); end = it.size < 25 } }
            Ready(l) { first ->
                val all = (first + more).distinctBy { it.int("id") }
                Pull(l.data.busy, l.again) {
                    RowGrid {
                        if (all.isEmpty()) empty(if (tab == 0) "No requests are waiting." else "No requests here.")
                        itemsIndexed(all, key = { _, r -> "${r.int("id")}" }) { n, r ->
                            val type = r.str("type") ?: "movie"; val id = r.at("media").int("tmdbId") ?: 0; val key = "$type:$id"
                            LaunchedEffect(key) { if (key !in titles) runCatching { rq.title(type, id) }.onSuccess { t -> titles[key] = (t.str("title") ?: t.str("name") ?: "") to t.str("posterPath") } }
                            if (n == all.lastIndex && !end) LaunchedEffect(n) { runCatching { rq.list(filter, all.size).list("results") }.onSuccess { more = more + it; end = it.size < 25 }.onFailure { end = true } }
                            val name = titles[key]?.first ?: if (type == "movie") "Movie" else "TV show"
                            val st = asked(r)
                            val rid = r.int("id") ?: 0
                            fun answer(yes: Boolean) = app.act(if (yes) "Approved" else "Declined", { l.again() }) { rq.answer(rid, yes) }
                            fun menu() = sheets.menu(name, listOfNotNull(
                                    if (r.int("status") == 1) Act("Approve", icon = Ion.checkmarkCircle, tint = C.success) { answer(true) } else null,
                                    if (r.int("status") == 1) Act("Decline", icon = Ion.closeCircle, danger = true) { answer(false) } else null,
                                    if (app.tmdb.ready) Act("Open in Discover", icon = Ion.compassOutline, tint = C.green) { nav.go(Screen.Title(type, id)) } else null,
                                    Act("Delete request", icon = Ion.trashOutline, danger = true) { sheets.confirm("Delete this request?", "The request for “$name” goes. Anything already downloaded stays.", "Delete") { app.act("Deleted", { l.again() }) { rq.delete(rid) } } },
                                ))
                            RowCard(name, Img.poster(titles[key]?.second), badge = Say(st.first, st.second), trailing = if (LocalTv.current) null else ({ IconTap(Ion.ellipsisVertical, "Request menu", C.textSecondary) { menu() } }), under = listOf(listOfNotNull(r.at("requestedBy").str("displayName"), moment(r.str("createdAt"))?.ago()).joinToString(" · ") to C.textSecondary), memoryKey = "ask-${r.int("id")}", initial = n == 0) { menu() }
                        }
                    }
                }
            }
        }
    }
}

// ---- Plex statistics ----
@Composable
fun StatsScreen(app: AppState, nav: Nav) {
    val setup by app.setup.collectAsState()
    val svc = remember(setup) { app.svc("tautulli") }
    if (svc == null) { SectionPage(app, "stats") { NotSetUp(nav, "tautulli", "Tautulli") }; return }
    val st = remember(svc) { Stats(svc) }
    SectionPage(app, "stats") {
        TabPages(listOf("Activity", "Users", "History", "Stats", "Graphs"), C.tautulli) { tab ->
            when (tab) {
                0 -> Playing(st)
                1 -> {
                    val l = rememberLoad("users") { st.users() }
                    Ready(l) { all -> Pull(l.data.busy, l.again) { RowGrid {
                        if (all.isEmpty()) empty("No one yet.")
                        itemsIndexed(all, key = { _, u -> "${u.int("user_id")}" }) { n, u ->
                            RowCard(u.str("friendly_name") ?: "", st.picture(u.str("user_thumb"), width = 120, height = 120), listOf("${count(u.int("plays") ?: 0, "play")} · ${lasting(u.long("duration") ?: 0)}" to C.textSecondary), square = true, memoryKey = "user-$n", initial = n == 0, trailing = { Icon(Ion.chevronForward, 18.dp, C.textSecondary) }) { nav.go(Screen.Viewer(u.int("user_id") ?: 0, u.str("friendly_name") ?: "")) }
                        }
                    } } }
                }
                2 -> Watched(st, null)
                3 -> Tops(st)
                else -> Graphs(st)
            }
        }
    }
}

private fun res(s: String?) = s?.takeIf { it.isNotBlank() }?.let { if (it.all(Char::isDigit)) "${it}p" else it.uppercase() }

@Composable
private fun Playing(st: Stats) {
    val l = rememberLoad("activity", every = 3) { st.activity() }
    Ready(l) { a ->
        val all = a.list("sessions")
        Pull(l.data.busy, l.again) { RowGrid {
            if (all.isEmpty()) empty("Nothing is playing right now.")
            else a.long("total_bandwidth")?.takeIf { it > 0 }?.let { b -> wide("sum") { Text("${count(all.size, "stream")} · ${bitrate(b)}", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) } }
            itemsIndexed(all, key = { n, s -> s.str("session_key") ?: "$n" }) { n, s ->
                val changing = listOf("transcode_decision", "video_decision", "audio_decision").any { s.str(it) == "transcode" }
                val from = listOfNotNull(res(s.str("video_resolution")), s.str("video_codec")?.uppercase(), listOfNotNull(s.str("audio_codec")?.uppercase(), s.str("audio_channels")?.takeIf { it.isNotBlank() }?.let { "${it}ch" }).joinToString(" ").ifEmpty { null }).joinToString(" ")
                val to = listOfNotNull(res(s.str("stream_video_resolution")), s.str("stream_video_codec")?.uppercase(), s.str("stream_audio_codec")?.uppercase()).joinToString(" ")
                val state = sentence(s.str("state"))
                val part = (s.dbl("progress_percent") ?: 0.0).toFloat() / 100
                val how = if (changing && to.isNotBlank() && to != from) "$from → $to" else from
                if (!LocalTv.current) RowCard(
                    s.str("full_title") ?: "", st.picture(s.str("thumb"), s.str("rating_key"), 200, 300), badge = Say(if (changing) "Transcode" else "Direct play", if (changing) C.accent else C.success, icon = (if (s.str("state") == "paused") Ion.pause else Ion.play) to C.tautulli),
                    under = listOf(how to C.textSecondary, listOfNotNull(s.str("friendly_name"), s.str("player") ?: s.str("product")).joinToString(" · ") to C.textSecondary), progress = part, barWords = "${(part * 100).toInt()}%", tint = C.tautulli,
                ) {} else RowCard(s.str("full_title") ?: "", st.picture(s.str("thumb"), s.str("rating_key"), 200, 300), listOf(
                    listOfNotNull(s.str("friendly_name"), s.str("player") ?: s.str("product")).joinToString(" · ") to C.text,
                    "$state · ${if (changing) "Converting" else "Playing as it is"}" to if (changing) C.accent else C.success, (if (changing && to.isNotBlank() && to != from) "$from → $to" else from) to C.textSecondary,
                ), memoryKey = "playing-$n", initial = n == 0, progress = (s.dbl("progress_percent") ?: 0.0).toFloat() / 100, tint = C.tautulli) {}
            }
        } }
    }
}

@Composable
private fun Watched(st: Stats, user: Int?) {
    var more by keep("more") { mutableStateOf(emptyList<J>()) }
    var end by keep("end") { mutableStateOf(false) }
    val l = rememberLoad("watched", user) { st.history(0, user).also { more = emptyList(); end = it.size < 25 } }
    Ready(l) { first ->
        val all = first + more
        Pull(l.data.busy, l.again) { RowGrid {
            if (all.isEmpty()) empty("Nothing watched yet.")
            itemsIndexed(all, key = { n, h -> "$n-${h.str("row_id") ?: h.str("id")}" }) { n, h ->
                if (n == all.lastIndex && !end) LaunchedEffect(n) { runCatching { st.history(all.size, user) }.onSuccess { more = more + it; end = it.size < 25 }.onFailure { end = true } }
                val at = h.long("date")?.let { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()) }
                val seen = h.int("percent_complete")
                if (!LocalTv.current) RowCard(h.str("full_title") ?: "", st.picture(h.str("thumb"), h.str("rating_key"), 200, 300), listOf(
                    listOfNotNull(h.str("friendly_name").takeIf { user == null }, h.str("player") ?: h.str("platform")).joinToString(" · ") to C.textSecondary,
                    listOfNotNull(at?.let { "${it.day()}, ${it.time()}" }, (h.long("play_duration") ?: h.long("duration"))?.takeIf { it > 0 }?.let { lasting(it) }).joinToString(" · ") to C.textSecondary,
                ), progress = seen?.let { it / 100f }, barWords = "${seen ?: 0}% watched", tint = C.tautulli) {} else RowCard(h.str("full_title") ?: "", st.picture(h.str("thumb"), h.str("rating_key"), 200, 300), listOf(
                    listOfNotNull(h.str("friendly_name").takeIf { user == null }, h.str("player") ?: h.str("platform")).joinToString(" · ") to C.text, listOfNotNull(at?.ago(), (h.long("play_duration") ?: h.long("duration"))?.takeIf { it > 0 }?.let { lasting(it) }, h.int("percent_complete")?.let { "$it% watched" }).joinToString(" · ") to C.textSecondary,
                ), memoryKey = "watched-$n", initial = n == 0) {}
            }
        } }
    }
}

private val TOPS = listOf("popular_tv" to "Most Popular Shows", "top_tv" to "Most Watched Shows", "popular_movies" to "Most Popular Movies", "top_movies" to "Most Watched Movies", "popular_music" to "Most Popular Artists", "top_music" to "Most Played Artists", "top_users" to "Most Active Users", "top_platforms" to "Most Active Platforms", "top_libraries" to "Most Active Libraries", "most_concurrent" to "Most Streams at Once")

@Composable
private fun Tops(st: Stats) {
    val l = rememberLoad("tops") { st.top(30) }
    Ready(l) { groups ->
        Pull(l.data.busy, l.again) { RowGrid {
            wide("when") { Text("The last 30 days", color = C.textSecondary, fontSize = 14.sp) }
            val shown = TOPS.mapNotNull { (id, name) -> groups.find { it.str("stat_id") == id }?.list("rows")?.takeIf { it.isNotEmpty() }?.let { Triple(id, name, it) } }
            if (shown.isEmpty()) empty("Nothing to count yet.")
            items(shown, key = { it.first }) { (id, name, rows) ->
                Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(14.dp), memoryKey = id, onClick = {}) {
                    Column(Modifier.fillMaxWidth().background(C.surface).padding(14.dp), Arrangement.spacedBy(10.dp)) {
                        Text(name, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        rows.take(5).forEachIndexed { i, r ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${i + 1}", color = C.tautulli, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(16.dp))
                                val who = id == "top_users"
                                if (id != "top_platforms" && id != "top_libraries" && id != "most_concurrent") Box(Modifier.width(34.dp).height(if (who) 34.dp else 50.dp).clip(if (who) CircleShape else RoundedCornerShape(6.dp)).background(C.surfaceAlt)) { st.picture(if (who) r.str("user_thumb") else r.str("grandparent_thumb")?.ifEmpty { null } ?: r.str("thumb"), r.str("rating_key"), 100, 150)?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                                Text((if (who) r.str("friendly_name") else r.str("title")?.ifEmpty { null } ?: r.str("platform") ?: r.str("section_name")) ?: "", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(if (id == "most_concurrent") "${r.int("total_plays") ?: r.int("count") ?: 0}" else if (id.startsWith("popular")) count(r.int("users_watched") ?: 0, "viewer") else count(r.int("total_plays") ?: 0, "play"), color = C.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        } }
    }
}

@Composable
private fun Graphs(st: Stats) {
    val l = rememberLoad("graphs") { coroutineScope { listOf("get_plays_by_date" to 30, "get_plays_by_dayofweek" to 30, "get_plays_per_month" to 12).map { (c, n) -> async { runCatching { st.plays(c, n) }.getOrNull() } }.map { it.await() } } }
    Ready(l) { g ->
        Pull(l.data.busy, l.again) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 10.dp).padding(bottom = LocalClearance.current), Arrangement.spacedBy(14.dp)) {
                listOf("Plays a day, last 30 days", "Plays by day of the week", "Plays a month").forEachIndexed { i, name -> Bars(name, g[i], i == 0) }
            }
        }
    }
}

/** Bars side by side, each in as many parts as there are kinds of thing played. */
@Composable
private fun Bars(title: String, data: Pair<List<String>, List<Pair<String, List<Int>>>>?, days: Boolean) {
    val kinds = data?.second.orEmpty().filter { s -> s.second.any { it > 0 } }
    val colors = mapOf("TV" to C.sonarr, "Movies" to C.accent, "Music" to C.lidarr)
    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(14.dp), memoryKey = title, onClick = {}) {
        Column(Modifier.fillMaxWidth().background(C.surface).padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Text(title, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            if (kinds.isEmpty()) { Text("Nothing to count yet.", color = C.textSecondary, fontSize = 14.sp); return@Column }
            val names = data!!.first
            val top = names.indices.maxOf { i -> kinds.sumOf { it.second.getOrElse(i) { 0 } } }.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(156.dp), Arrangement.spacedBy(if (names.size > 14) 2.dp else 8.dp), Alignment.Bottom) {
                names.forEachIndexed { i, n ->
                    val sum = kinds.sumOf { it.second.getOrElse(i) { 0 } }
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Bottom, Alignment.CenterHorizontally) {
                        if (names.size <= 14 && sum > 0) Text("$sum", color = C.textSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                        Column(Modifier.fillMaxWidth().height(104.dp * sum / top).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))) {
                            kinds.forEach { (k, v) -> v.getOrElse(i) { 0 }.takeIf { it > 0 }?.let { Box(Modifier.fillMaxWidth().weight(it.toFloat()).background(colors[k] ?: C.tautulli)) } }
                        }
                        if (names.size <= 14) Text(n.take(3), color = C.textSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (days && names.size > 1) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf(names.first(), names.last()).forEach { n -> Text(moment(n)?.day() ?: n, color = C.textSecondary, fontSize = 11.sp) } }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { kinds.forEach { (k, v) -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(CircleShape).background(colors[k] ?: C.tautulli)); Text("$k ${v.sum()}", color = C.textSecondary, fontSize = 12.sp) } } }
        }
    }
}

/** One person's history. */
@Composable
fun ViewerScreen(app: AppState, nav: Nav, id: Int, name: String) {
    val svc = app.svc("tautulli")
    Page(name, { nav.back() }) { if (svc == null) NotSetUp(nav, "tautulli", "Tautulli") else CompositionLocalProvider(LocalTint provides C.tautulli) { Watched(remember(svc) { Stats(svc) }, id) } }
}

/** What a phone's tabs have beside them: how fast it's going, or how many there are. */
@Composable
fun Aside(big: String, small: String?, tint: Color) = Column(Modifier.padding(start = 6.dp), horizontalAlignment = Alignment.End) {
    Text(big, color = tint, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    if (!small.isNullOrBlank()) Text(small, color = C.textSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
}
