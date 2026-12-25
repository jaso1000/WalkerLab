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

// ---- Containers ----
private fun J.called() = strs("Names").firstOrNull()?.removePrefix("/") ?: ""
private fun J.stack() = at("Labels").str("com.docker.compose.project") ?: at("Labels").str("com.docker.stack.namespace")
/** "healthy", "running", "exited": Docker only says how healthy one is in its words for people. */
private fun J.how(): String { val s = str("Status").orEmpty(); return if ("(unhealthy)" in s) "unhealthy" else if ("(healthy)" in s) "healthy" else if ("health: starting" in s) "starting" else str("State") ?: "" }
private fun tone(how: String) = when (how) { "running", "healthy" -> C.success; "paused", "restarting", "starting", "created" -> C.accent; "unhealthy", "dead", "exited" -> C.danger; else -> C.textMuted }

/** What can be done to a container the way it is now. */
private fun acts(app: AppState, sheets: Sheets, d: Docker, c: J, again: () -> Unit): List<Act> {
    val id = c.str("Id") ?: ""; val name = c.called(); val st = c.str("State")
    fun run(what: String, done: String) = app.act(done, { again() }) { d.run(id, what) }
    val up = st == "running" || st == "paused"
    return listOfNotNull(
        if (!up) Act("Start", icon = Ion.play, tint = C.success) { run("start", "Started $name") } else null,
        if (st == "paused") Act("Resume", icon = Ion.play, tint = C.success) { run("unpause", "Resumed $name") } else null,
        if (up) Act("Restart", icon = Ion.refresh) { run("restart", "Restarted $name") } else null,
        if (up) Act("Stop", icon = Ion.stop) { run("stop", "Stopped $name") } else null,
        if (st == "running") Act("Pause", icon = Ion.pause) { run("pause", "Paused $name") } else null,
        Act("Recreate", "Makes it again with the same settings", Ion.reload) {
            fun go(pull: Boolean) { app.say(if (pull) "Pulling the image, then recreating $name…" else "Recreating $name…"); app.act("Recreated $name", { again() }) { d.recreate(id, pull) } }
            sheets.ask("Recreate “$name”?", "It stops, is made again with the same settings, and starts. If that fails, the one you have now comes back.", Act("Recreate", icon = Ion.reload) { go(false) }, Act("Recreate with the latest image", "Pulls a new image first", Ion.downloadOutline) { go(true) })
        },
        if (up) Act("Kill", "Stops it at once, without letting it finish", Ion.flashOutline, danger = true) { sheets.confirm("Kill “$name”?", "It’s stopped at once and may lose what it was doing.", "Kill") { run("kill", "Killed $name") } } else null,
        Act("Remove", icon = Ion.trashOutline, danger = true) { sheets.confirm("Remove “$name”?", "The container is removed for good. Its image and volumes stay.", "Remove") { app.act("Removed $name", { again() }) { d.remove(id) } } },
    )
}

@Composable
private fun docker(app: AppState): Docker? { val setup by app.setup.collectAsState(); return remember(setup) { app.svc("portainer")?.let { Docker(it) } } }

@Composable
fun ContainersScreen(app: AppState, nav: Nav) {
    val d = docker(app)
    if (d == null) { SectionPage(app, "containers") { NotSetUp(nav, "portainer", "Portainer") }; return }
    val sheets = LocalSheets.current
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("Name") }
    BackClearsSearch(query) { query = "" }
    val l = rememberLoad("containers", every = 10) { d.containers() }
    SectionPage(app, "containers") {
        val tv = LocalTv.current
        val order: @Composable () -> Unit = { PickButton(sort, if (tv) Ion.swapVertical else Ion.arrowUp, C.portainer) { sheets.menu("Sort by", listOf("Name", "State", "Newest").map { s -> Act(s, selected = s == sort) { sort = s } }) } }
        Row(Modifier.padding(horizontal = side(), vertical = if (tv) 0.dp else 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Field(query, { query = it }, if (!tv) Modifier.weight(1f) else Modifier.weight(1f, fill = false).widthIn(max = 420.dp), "Search containers", Ion.search, imeAction = ImeAction.Search, background = C.surface)
            if (tv) order()
        }
        TabPages(listOf("Containers", "Stacks"), C.portainer, aside = { tab -> if (tab == 0) l.value?.let { all -> Aside(count(all.size, "container"), "${all.count { it.str("State") == "running" }} running", C.portainer) } }, under = { tab -> if (!tv && tab == 0) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { order() } }) { tab ->
            if (tab == 0) Ready(l) { all ->
                val shown = remember(all, query, sort) { all.filter { it.called().contains(query.trim(), true) }.let { x -> when (sort) { "State" -> x.sortedWith(compareBy({ it.str("State") }, { it.called().lowercase() })); "Newest" -> x.sortedByDescending { it.long("Created") }; else -> x.sortedBy { it.called().lowercase() } } } }
                Pull(l.data.busy, l.again) { RowGrid {
                    if (tv) wide("sum") { Text("${count(all.size, "container")} · ${all.count { it.str("State") == "running" }} running", color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    if (shown.isEmpty()) empty("No containers found.")
                    items(shown, key = { it.str("Id") ?: "" }) { c ->
                        RowCard(c.called(), showPicture = false, memoryKey = "c-${c.str("Id")}", initial = c === shown.first(), badge = Say(sentence(c.how()), tone(c.how()), if (tv) "" else c.stack() ?: ""), under = listOf(listOfNotNull(if (tv) c.stack() else null, c.str("Status")).joinToString(" · ") to C.textSecondary), onLongClick = { sheets.menu(c.called(), acts(app, sheets, d, c, l.again)) },
                            trailing = { if (!LocalTv.current) RoundButton(Ion.ellipsisVertical, "${c.called()} actions", C.textSecondary) { sheets.menu(c.called(), acts(app, sheets, d, c, l.again)) } }) { nav.go(Screen.Container(c.str("Id") ?: "")) }
                    }
                } }
            } else {
                val s = rememberLoad("stacks") { d.stacks() }
                Ready(s) { all -> Pull(s.data.busy, s.again) { RowGrid {
                    val shown = all.filter { it.str("Name").orEmpty().contains(query.trim(), true) }.sortedBy { it.str("Name")?.lowercase() }
                    if (shown.isEmpty()) empty("No stacks found.")
                    items(shown, key = { it.int("Id") ?: 0 }) { x ->
                        val n = l.value.orEmpty().filter { it.stack().equals(x.str("Name"), true) }
                        val on = x.int("Status") != 2
                        RowCard(x.str("Name") ?: "", showPicture = false, memoryKey = "s-${x.int("Id")}", initial = x === shown.first(), badge = Say(if (on) "Running" else "Stopped", if (on) C.success else C.textMuted), under = listOf("${if (x.int("Type") == 1) "Swarm" else "Compose"} · ${count(n.size, "container")}" to C.textSecondary)) { nav.go(Screen.Stack(x.int("Id") ?: 0)) }
                    }
                } } }
            }
        }
    }
}

/** A page of cards down the middle, for settings and details. */
@Composable
fun CardsPage(title: String, nav: Nav, content: @Composable ColumnScope.() -> Unit) = Page(title, { nav.back() }) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 8.dp).padding(bottom = LocalClearance.current + 16.dp).widthIn(max = 760.dp), Arrangement.spacedBy(12.dp), content = content)
}

@Composable
fun ContainerScreen(app: AppState, nav: Nav, id: String) {
    val d = docker(app)
    val sheets = LocalSheets.current
    val ctx = LocalContext.current
    val l = rememberLoad("container", id, every = 10) { (d ?: throw ApiError("Portainer isn’t set up.")).containers().find { it.str("Id") == id } ?: throw ApiError("This container is gone. Recreating one gives it a new number.") }
    if (l.value == null) { Page("Container", { nav.back() }) { Ready(l) {} }; return }
    val c = l.value!!
    if (!LocalTv.current) { PhoneContainer(app, nav, d!!, c) { l.again() }; return }
    CompositionLocalProvider(LocalTint provides C.portainer) {
        CardsPage(c.called(), nav) {
            GroupLabel("ACTIONS")
            CardBlock { acts(app, sheets, d!!, c) { l.again() }.forEachIndexed { i, a -> ListRow(a.label, a.detail, icon = a.icon, tint = if (a.danger) C.danger else if (a.tint == C.textSecondary) C.portainer else a.tint, labelColor = if (a.danger) C.danger else C.text, divider = i > 0, initial = i == 0, onClick = a.onClick) } }
            GroupLabel("DETAILS")
            val ports = c.list("Ports").filter { it.int("PublicPort") != null }.distinctBy { it.int("PublicPort") }
            val rc = c.at("Portainer").at("ResourceControl")
            CardBlock {
                listOfNotNull(
                    "State" to sentence(c.how()), "Status" to (c.str("Status") ?: ""), c.stack()?.let { "Stack" to it }, "Image" to (c.str("Image") ?: ""), c.long("Created")?.let { "Created" to java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).day() },
                    (c.at("NetworkSettings").at("Networks") as? J)?.values?.firstNotNullOfOrNull { it.str("IPAddress")?.ifEmpty { null } }?.let { "IP address" to it },
                    "Who can see it" to when { rc == null -> "No one set"; rc.yes("Public") -> "Everyone"; rc.yes("AdministratorsOnly") -> "Administrators"; else -> "Some people" },
                ).forEachIndexed { i, (a, b) -> FactRow(a, b, i > 0) }
            }
            if (!LocalTv.current) {
                fun open(u: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }.onFailure { app.say("There’s no app to open that with.", true) } }
                if (ports.isNotEmpty()) {
                    GroupLabel("OPEN")
                    val host = app.setup.value.configs["portainer"]?.baseUrl?.let { android.net.Uri.parse(it).host }
                    CardBlock { ports.forEachIndexed { i, p -> ListRow("Port ${p.int("PublicPort")}", "Port ${p.int("PrivatePort")} inside the container", icon = Ion.openOutline, tint = C.portainer, divider = i > 0) { open("http://$host:${p.int("PublicPort")}") } } }
                }
                ActionButton("Open in Portainer", Ion.openOutline) { app.act { open(d!!.page(id)) } }
            }
        }
    }
}

/** The same on a phone, laid out like the web: what can be done as small buttons, then everything about it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PhoneContainer(app: AppState, nav: Nav, d: Docker, c: J, again: () -> Unit) {
    val sheets = LocalSheets.current
    val ctx = LocalContext.current
    fun open(u: String) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }.onFailure { app.say("There’s no app to open that with.", true) } }
    val host = app.setup.value.configs["portainer"]?.baseUrl?.let { android.net.Uri.parse(it).host }
    CompositionLocalProvider(LocalTint provides C.portainer) {
        CardsPage(c.called(), nav) {
            CardBlock { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                SmallHead("ACTIONS")
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    acts(app, sheets, d, c, again).forEach { a -> Focusable(shape = RoundedCornerShape(8.dp), onClick = a.onClick) { Text(a.label, color = if (a.danger) C.danger else C.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(if (a.danger) C.danger.copy(alpha = 0.15f) else C.surfaceAlt).padding(horizontal = 14.dp, vertical = 9.dp)) } }
                }
            } }
            CardBlock { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
                SmallHead("CONTAINER STATUS", Modifier.padding(bottom = 10.dp))
                val rc = c.at("Portainer").at("ResourceControl")
                @Composable fun fact(name: String, value: @Composable () -> Unit) { Hairline(); Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(3.dp)) { Text(name, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp); value() } }
                listOfNotNull(
                    "Status" to sentence(c.how()), "Uptime" to (c.str("Status") ?: ""), c.stack()?.let { "Stack" to it }, "Image" to (c.str("Image") ?: ""), c.long("Created")?.let { "Created" to java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneId.systemDefault()).day() },
                    (c.at("NetworkSettings").at("Networks") as? J)?.values?.firstNotNullOfOrNull { it.str("IPAddress")?.ifEmpty { null } }?.let { "IP Address" to it },
                    "Ownership" to when { rc == null -> "Unassigned"; rc.yes("Public") -> "Everyone"; rc.yes("AdministratorsOnly") -> "Administrators"; else -> "Some people" },
                ).forEach { (a, b) -> fact(a) { Text(b, color = C.text, fontSize = 14.sp, lineHeight = 19.sp) } }
                val ports = c.list("Ports").filter { it.int("PublicPort") != null }.distinctBy { it.int("PublicPort") }
                if (ports.isNotEmpty()) fact("Published Ports") {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) { ports.forEach { p -> Focusable(zoom = 1f, onClick = { open("http://$host:${p.int("PublicPort")}") }) { Text("${p.int("PublicPort")}:${p.int("PrivatePort")}", color = C.portainer, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp)) } } }
                }
            } }
            Focusable(Modifier.align(Alignment.CenterHorizontally), onClick = { app.act { open(d.page(c.str("Id") ?: "")) } }) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Text("Open in Portainer", color = C.portainer, fontSize = 13.sp, fontWeight = FontWeight.Bold); Icon(Ion.openOutline, 14.dp, C.portainer) }
            }
        }
    }
}

@Composable
fun StackScreen(app: AppState, nav: Nav, id: Int) {
    val d = docker(app)
    val sheets = LocalSheets.current
    val l = rememberLoad("stack", id) {
        val k = d ?: throw ApiError("Portainer isn’t set up.")
        coroutineScope { val c = async { k.containers() }; val s = k.stacks().find { it.int("Id") == id } ?: throw ApiError("This stack is gone."); s to c.await().filter { it.stack().equals(s.str("Name"), true) }.sortedBy { it.called() } }
    }
    if (l.value == null) { Page("Stack", { nav.back() }) { Ready(l) {} }; return }
    val (s, inside) = l.value!!
    val on = s.int("Status") != 2; val name = s.str("Name") ?: ""
    var busy by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalTint provides C.portainer) {
        CardsPage(name, nav) {
            fun go() { busy = true; app.act(if (on) "Stopped $name" else "Started $name", { l.again() }) { try { d!!.runStack(id, !on, s.int("EndpointId") ?: d.env()) } finally { busy = false } } }
            val press = { if (on) sheets.confirm("Stop “$name”?", "Every container in it stops.", "Stop") { go() } else go() }
            if (!LocalTv.current) {
                CardBlock { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    SmallHead("STACK")
                    listOf("Type" to if (s.int("Type") == 1) "Swarm" else "Compose", "Status" to if (on) "Running" else "Stopped").forEach { (a, b) -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(a, color = C.textSecondary, fontSize = 13.sp); Text(b, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold) } }
                    val color = if (on) C.danger else C.success
                    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(10.dp), enabled = !busy, onClick = press) { Box(Modifier.fillMaxWidth().background(color.copy(alpha = 0.22f)).padding(vertical = 12.dp), contentAlignment = Alignment.Center) { Text(if (busy) "Working…" else if (on) "Stop Stack" else "Start Stack", color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold) } }
                } }
                CardBlock { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
                    SmallHead("CONTAINERS (${inside.size})", Modifier.padding(bottom = 6.dp))
                    if (inside.isEmpty()) Text("There are no containers for this stack.", color = C.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp))
                    inside.forEachIndexed { i, c ->
                        if (i > 0) Hairline()
                        Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onClick = { nav.go(Screen.Container(c.str("Id") ?: "")) }) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Text(c.called(), color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text(sentence(c.how()), color = tone(c.how()), fontSize = 13.sp); Icon(Ion.chevronForward, 15.dp, C.textSecondary) }
                        }
                    }
                } }
                return@CardsPage
            }
            CardBlock { FactRow("Type", if (s.int("Type") == 1) "Swarm" else "Compose", false); FactRow("Status", if (on) "Running" else "Stopped", color = if (on) C.success else C.textMuted) }
            ActionButton(if (on) "Stop stack" else "Start stack", if (on) Ion.stop else Ion.play, primary = !on, danger = on, busy = busy, initial = true, onClick = press)
            GroupLabel("CONTAINERS (${inside.size})")
            if (inside.isEmpty()) Text("There are no containers for this stack.", color = C.textSecondary, fontSize = 14.sp)
            else CardBlock { inside.forEachIndexed { i, c -> ListRow(c.called(), c.str("Status"), icon = Ion.cubeOutline, tint = tone(c.how()), chevron = true, divider = i > 0) { nav.go(Screen.Container(c.str("Id") ?: "")) } } }
        }
    }
}

// ---- Usenet streaming ----
private val HEALTH = mapOf("healthy" to ("Healthy" to C.success), "unchecked" to ("Not checked yet" to C.textMuted), "degraded" to ("Degraded" to C.accent), "suspect" to ("Suspect" to C.accent), "repairing" to ("Being repaired" to C.info), "hidden" to ("Hidden" to C.textMuted), "action_needed" to ("Needs you" to C.danger), "ignored" to ("Ignored" to C.textMuted))
private val PROVIDER = mapOf("connected" to ("Connected" to C.success), "waiting" to ("Waiting" to C.accent), "paused" to ("Paused" to C.textMuted), "failing" to ("Failing" to C.danger), "login_rejected" to ("Login rejected" to C.danger))
/** A file's name without the dots and the ending. */
private fun named(path: String?) = path.orEmpty().split('/', '\\').lastOrNull { it.isNotBlank() }.orEmpty().replace(Regex("\\.[A-Za-z0-9]{2,4}$"), "").replace(Regex("[._]+"), " ").trim()
/** InfiniDysk counts bytes; speeds are told in bits. */
private fun pace(bytesPerSecond: Long?) = bitrate((bytesPerSecond ?: 0) * 8 / 1000)
private fun since(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).ago() } ?: ""

@Composable
fun InfiniDyskScreen(app: AppState, nav: Nav) {
    val setup by app.setup.collectAsState()
    val svc = remember(setup) { app.svc("infinidysk") }
    if (svc == null) { SectionPage(app, "infinidysk") { NotSetUp(nav, "infinidysk", "InfiniDysk") }; return }
    val i = remember(svc) { Infini(svc) }
    val tint = serviceMeta("infinidysk").tint
    SectionPage(app, "infinidysk") {
        TabPages(listOf(if (LocalTv.current) "Live" else "Now", "Recent", "Health", "Server"), tint) { tab ->
            when (tab) {
                0 -> {
                    val l = rememberLoad("live", every = 2) { i.ask("live") }
                    Ready(l) { v ->
                        val reads = v.list("reads"); val pr = v.list("providers")
                        RowGrid {
                            wide("sum") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf("Streaming now" to "${reads.size}", "From Usenet" to pace(v.long("fetch_bps")), "Connections" to "${pr.sumOf { it.int("live") ?: 0 }}/${pr.sumOf { it.int("max_connections") ?: 0 }}").forEach { (a, b) -> Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(C.surface).padding(12.dp)) { Text(b, color = if (LocalTv.current) C.text else tint, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1); Text(a, color = C.textSecondary, fontSize = if (LocalTv.current) 12.sp else 11.sp, maxLines = 1) } } } }
                            if (reads.isEmpty()) empty("Nothing is streaming right now.")
                            items(reads, key = { "${it.long("id")}" }) { r ->
                                val size = r.dbl("size") ?: 0.0
                                RowCard(named(r.str("path")), showPicture = false, memoryKey = "read-${r.long("id")}", initial = r === reads.first(), tint = tint, progress = if (size > 0) ((r.dbl("position") ?: 0.0) / size).toFloat() else 0f, badge = Say(pace(r.long("bps")), if (LocalTv.current) tint else C.info), under = listOf(listOfNotNull("${bytes(r.long("position"))} of ${bytes(r.long("size"))}", r.int("stalls")?.takeIf { it > 0 }?.let { count(it, "stutter") }, r.int("seeks")?.takeIf { it > 0 }?.let { count(it, "skip") }).joinToString(" · ") to C.textSecondary)) {}
                            }
                            items(v.list("imports"), key = { "import-${it.str("id")}" }) { m -> RowCard("Adding a new release", showPicture = false, tint = tint, progress = (m.dbl("percent") ?: 0.0).toFloat() / 100, lines = listOf(sentence(m.str("step")) to C.textSecondary)) {} }
                        }
                    }
                }
                1 -> {
                    val l = rememberLoad("recent") { coroutineScope { val q = async { i.ask("queue").objects() }; val o = i.ask("overview", "window" to "24h"); q.await() to o.list("reads").sortedByDescending { it.long("opened_at") } } }
                    Ready(l) { (q, reads) -> Pull(l.data.busy, l.again) { RowGrid {
                        if (q.isNotEmpty()) wide("waiting") { GroupLabel("WAITING TO BE ADDED") }
                        items(q, key = { "q-${it.str("id")}" }) { j -> RowCard(j.str("name") ?: "", showPicture = false, lines = listOf("${sentence(j.str("status"))} · ${bytes(j.long("total_bytes"))}" to C.textSecondary, (j.str("last_error") ?: "") to C.danger)) {} }
                        wide("played") { GroupLabel("PLAYED IN THE LAST 24 HOURS") }
                        if (reads.isEmpty()) empty("Nothing streamed in the last 24 hours.")
                        itemsIndexed(reads) { _, r -> RowCard(named(r.str("path")), showPicture = false, lines = listOf(listOfNotNull(since(r.long("opened_at")), "${bytes(r.long("served"))} of ${bytes(r.long("size"))}", r.int("stalls")?.takeIf { it > 0 }?.let { count(it, "stutter") }, r.dbl("first_byte_ms")?.let { "started in %.1fs".format(it / 1000) }).joinToString(" · ") to C.textSecondary)) {} }
                    } } }
                }
                2 -> {
                    val l = rememberLoad("health") { coroutineScope { val h = async { i.ask("health/summary").objects() }; val a = i.ask("health/action-needed", "limit" to 50); h.await() to a } }
                    Ready(l) { (h, a) -> Pull(l.data.busy, l.again) { RowGrid {
                        wide("sum") { CardBlock(Modifier.widthIn(max = 760.dp)) { FactRow("Streamed files", "${h.sumOf { it.int("files") ?: 0 }}", false); h.filter { (it.int("files") ?: 0) > 0 }.forEach { x -> val (n, c) = HEALTH[x.str("state")] ?: (sentence(x.str("state")) to C.textMuted); FactRow(n, "${x.int("files")}", color = c) } } }
                        wide("note") { Text("InfiniDysk checks streamed files in the background and replaces any that turn out broken.", color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp) }
                        val files = a.list("files")
                        wide("needs") { GroupLabel("NEEDS YOU" + if (files.isEmpty()) "" else " (${a.int("total")})") }
                        if (files.isEmpty()) empty("Nothing needs your attention.")
                        items(files, key = { it.str("item_id") ?: "" }) { f -> RowCard(named(f.str("name") ?: f.str("path")), showPicture = false, lines = listOf((f.str("reason") ?: "") to C.danger, "${bytes(f.long("size_bytes"))} · added ${since(f.long("added"))}" to C.textSecondary)) {} }
                    } } }
                }
                else -> {
                    val l = rememberLoad("server") { coroutineScope { val s = async { i.ask("status") }; val p = async { i.ask("providers/status").objects() }; val o = async { i.ask("overview", "window" to "24h") }; val v = i.ask("live"); listOf(s.await(), o.await(), v) to p.await() } }
                    Ready(l) { (x, states) ->
                        val (s, o, v) = x
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 10.dp).padding(bottom = LocalClearance.current).widthIn(max = 760.dp), Arrangement.spacedBy(12.dp)) {
                            val cache = s.at("disk_cache")
                            // Each card takes focus so a remote can scroll past it.
                            @Composable fun card(title: String, rows: List<Pair<String, String>>) { GroupLabel(title); Focusable(zoom = 1f, shape = RoundedCornerShape(14.dp), memoryKey = title, onClick = {}) { CardBlock { rows.forEachIndexed { n, (a, b) -> FactRow(a, b, n > 0) } } } }
                            card("INFINIDYSK", listOfNotNull(
                                "Version" to (s.str("version") ?: ""), "Started" to since(s.long("started_ms")), "Stream folder" to if (s.at("mount").yes("mounted")) "Mounted" else "Not mounted" + (s.at("mount").str("reason")?.let { ": $it" } ?: ""),
                                "Disk cache" to if (cache == null) "Off" else "${bytes(cache.long("used_bytes"))} of ${bytes(cache.long("limit_bytes"))}", s.at("update").str("version")?.let { "Update available" to it },
                            ))
                            s.str("backup_warning")?.let { Text(it, color = C.danger, fontSize = 13.sp) }
                            GroupLabel("USENET PROVIDERS")
                            CardBlock { v.list("providers").forEachIndexed { n, p ->
                                val q = states.find { it.str("id") == p.str("key") }
                                val (w, c) = PROVIDER[q.str("state") ?: "connected"] ?: (sentence(q.str("state")) to C.textMuted)
                                ListRow(p.str("name") ?: "", listOfNotNull("${p.int("live")} of ${p.int("max_connections")} connections", pace(p.long("bps")), q.str("error")).joinToString(" · "), value = w, icon = Ion.serverOutline, tint = c, divider = n > 0) {}
                            } }
                            fun totals(t: kotlinx.serialization.json.JsonElement?) = listOf(
                                "Streamed to players" to bytes(t.long("served")), "Fetched from Usenet" to bytes(t.long("fetched")), "Plays" to "${t.int("reads") ?: 0}", "Stutters" to (t.int("stalls")?.takeIf { it > 0 }?.let { "$it (%.1fs)".format((t.dbl("stall_ms") ?: 0.0) / 1000) } ?: "None"),
                                "Usual start time" to (t.dbl("first_byte_ms_avg")?.takeIf { it > 0 }?.let { "%.1fs".format(it / 1000) } ?: "–"), "Fastest" to (t.long("peak_fetch_bps")?.takeIf { it > 0 }?.let { pace(it) } ?: "–"), "Added" to "${t.int("imports") ?: 0}" + (t.int("import_failures")?.takeIf { it > 0 }?.let { " ($it failed)" } ?: ""),
                            )
                            card("LAST 24 HOURS", totals(o.at("totals")))
                            card("ALL TIME", totals(o.at("lifetime")))
                        }
                    }
                }
            }
        }
    }
}
