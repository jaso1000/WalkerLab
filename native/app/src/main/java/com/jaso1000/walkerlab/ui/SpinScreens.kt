package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.poster
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.toBitmap
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

private fun titles(n: Int) = "$n title${if (n == 1) "" else "s"}"
private fun said(e: Exception, otherwise: String) = e.message ?: otherwise

/** Spin: the profile's saved wheels. Pick one to spin it; holding it (or its dots) edits or deletes it. */
@Composable
fun SpinScreen(app: AppState, nav: Nav) {
    val tv = LocalTv.current
    val sections by app.setup.collectAsState()
    val scope = rememberCoroutineScope()
    // What it showed last, until the latest arrives: a wheel may just have been made, changed or spun down.
    val seen = keep("wheels") { mutableStateOf<List<Wheel>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<Wheel?>(null) }
    var deleting by remember { mutableStateOf<Wheel?>(null) }
    suspend fun load() { try { seen.value = app.wheels.all(); error = null } catch (e: CancellationException) { throw e } catch (e: Exception) { error = said(e, "Couldn’t load your wheels") } }
    LaunchedEffect(Unit) { load() }
    Page(sections.name("spin"), null, Ion.shuffle, C.spin) {
        val wheels = seen.value
        if (wheels == null) { if (error != null) Problem(error!!) { scope.launch { load() } } else Loading(); return@Page }
        Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side(), end = side(), top = 10.dp, bottom = LocalClearance.current + if (tv) 24.dp else 90.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (error != null) item("error") { Text(error!!, color = C.danger, fontSize = 14.sp) }
            if (wheels.isEmpty()) item("empty") { Text("Can’t decide what to watch? Make a wheel from your library, or any titles you like, and let it pick.", color = C.textSecondary, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.widthIn(max = 560.dp).padding(vertical = 8.dp)) }
            itemsIndexed(wheels, key = { _, w -> w.id }) { i, w ->
                Focusable(Modifier.widthIn(max = 640.dp).fillMaxWidth(), shape = RoundedCornerShape(14.dp), zoom = 1.02f, memoryKey = "wheel-${w.id}", initial = i == 0, onLongClick = { menu = w }, onClick = { nav.go(Screen.Wheel(w.id)) }) { focused ->
                    Row(Modifier.fillMaxWidth().background(if (focused) C.surfaceAlt else C.surface).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(82.dp, 60.dp)) {
                            val posters = w.items.filter { it.posterUrl != null }.take(4)
                            posters.forEachIndexed { n, p -> AsyncImage(Img.any(p.posterUrl), null, Modifier.padding(start = 14.dp * n).size(40.dp, 60.dp).clip(RoundedCornerShape(6.dp)).background(C.surfaceAlt), contentScale = ContentScale.Crop) }
                            if (posters.isEmpty()) Box(Modifier.size(40.dp, 60.dp).clip(RoundedCornerShape(6.dp)).background(C.surfaceAlt), contentAlignment = Alignment.Center) { Icon(Ion.shuffle, 20.dp, C.textMuted) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(w.name, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(titles(w.items.size) + if (w.shared) " · Shared" else "", color = C.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (!tv) Focusable(shape = CircleShape, onClick = { menu = w }) { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(Ion.ellipsisVertical, 18.dp, C.textSecondary, label = "More for ${w.name}") } }
                    }
                }
            }
            if (tv) item("new") { ActionButton("New Wheel", Ion.add, primary = true, fill = C.spin, memoryKey = "new-wheel", initial = wheels.isEmpty()) { nav.go(Screen.WheelEdit()) } }
        }
        if (!tv) Focusable(Modifier.align(Alignment.BottomCenter).padding(bottom = LocalClearance.current + 14.dp), shape = CircleShape, onClick = { nav.go(Screen.WheelEdit()) }) {
            Row(Modifier.background(C.spin).padding(horizontal = 22.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Ion.add, 20.dp, onTint(C.spin)); Text("New Wheel", color = onTint(C.spin), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        }
    }
    menu?.let { w ->
        Menu(w.name, { menu = null }) {
            MenuItem("Edit", icon = Ion.pencil) { menu = null; nav.go(Screen.WheelEdit(w.id)) }
            MenuItem("Delete", icon = Ion.trashOutline, tint = C.danger, danger = true) { menu = null; deleting = w }
        }
    }
    deleting?.let { w ->
        Confirm("Delete this wheel?", "“${w.name}” will be gone for good.${if (w.shared) " It’s shared, so it goes for everyone." else ""}", "Delete", { deleting = null }) {
            scope.launch {
                val failed = try { app.wheels.delete(w.id); null } catch (e: CancellationException) { throw e } catch (e: Exception) { said(e, "Couldn’t delete the wheel") }
                load(); if (failed != null) error = failed
            }
        }
    }
}

/** What the page of one wheel remembers while a title from it is open. */
private class Spinning {
    var wheel by mutableStateOf<Wheel?>(null)
    /** Where the strip is, in posters: 0 is the first title under the pointer. */
    val at = Animatable(0f)
    var result by mutableStateOf<WheelItem?>(null)
    /** Landed on and taken off the saved wheel. They stay in the strip until this page is opened again. */
    val landed = mutableSetOf<String>()
}

private val EASE = mapOf(
    SpinEase.Out to Easing { t -> 1 - (1 - t) * (1 - t) * (1 - t) },
    SpinEase.InOut to Easing { t -> if (t < 0.5f) 4 * t * t * t else 1 - (2 - 2 * t).let { it * it * it } / 2 },
    SpinEase.InOutQuad to Easing { t -> if (t < 0.5f) 2 * t * t else 1 - (2 - 2 * t).let { it * it } / 2 },
)

/** The spin is the point of the page, so it still runs with the device's animations turned off. */
private object FullSpeed : MotionDurationScale { override val scaleFactor = 1f }

/** Memory all of a wheel's posters may take: a big wheel's are loaded smaller. */
private const val POSTER_BYTES = 48e6

/**
 * Spinning a wheel. The strip is drawn, not laid out, so hundreds of posters can fly past on a slow TV
 * box; how it moves is planSpin in data/Wheels.kt.
 */
@Composable
fun WheelScreen(app: AppState, nav: Nav, id: String) {
    val tv = LocalTv.current
    val s = keep("spin") { Spinning() }
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var spinning by remember { mutableStateOf(false) }
    var justLanded by remember { mutableStateOf(false) }
    suspend fun load() {
        try {
            val found = app.wheels.all().find { it.id == id }
            if (found?.items?.map { it.id } != s.wheel?.items?.map { it.id }) { s.landed.clear(); s.at.snapTo(0f); s.result = null }
            s.wheel = found; error = null; loaded = true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = said(e, "Couldn’t load this wheel") }
    }
    LaunchedEffect(Unit) { load() }
    val wheel = s.wheel
    val edit = { nav.go(Screen.WheelEdit(id)) }
    val back = { nav.back(); Unit }
    Page(wheel?.name ?: "Wheel", back, Ion.shuffle, C.spin, trailing = {
        if (!tv && wheel != null) Focusable(shape = CircleShape, onClick = edit) { Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(Ion.createOutline, 22.dp, C.text, label = "Edit wheel") } }
    }) {
        if (!loaded) { if (error != null) Problem(error!!) { scope.launch { load() } } else Loading(); return@Page }
        if (wheel == null) { Problem("This wheel isn’t here any more."); return@Page }
        if (wheel.items.isEmpty()) {
            Centered {
                Text("There’s nothing left on this wheel.", color = C.textSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
                ActionButton("Add titles", Ion.add, primary = true, fill = C.spin, initial = true, onClick = edit)
            }
            return@Page
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // As big as fits with the title and buttons below it (a cover screen, a phone on its side).
            val tile = minOf(260.dp, maxWidth * 0.62f, (maxHeight - LocalClearance.current - 160.dp) / 1.5f).coerceAtLeast(70.dp)
            val sharp = remember(wheel.items) { mutableStateMapOf<Int, ImageBitmap>() }
            val ctx = LocalContext.current
            val px = with(LocalDensity.current) { tile.roundToPx() }
            suspend fun poster(item: WheelItem, width: Int): ImageBitmap? {
                val url = Img.any(item.posterUrl) ?: return null
                val r = ImageRequest.Builder(ctx).data(url).size(width, width * 3 / 2).memoryCachePolicy(CachePolicy.READ_ONLY).build()
                return SingletonImageLoader.get(ctx).execute(r).image?.toBitmap()?.asImageBitmap()
            }
            fun spin() {
                if (spinning) return
                val left = wheel.items.indices.filter { wheel.items[it].id !in s.landed }
                if (left.isEmpty()) { error = "Every title on this wheel has come up. Add some more to keep spinning."; return }
                val n = wheel.items.size
                val target = left.random()
                spinning = true; s.result = null
                // Where it stops is worth a sharp picture, even on a big wheel.
                scope.launch { for (d in -2..2) Math.floorMod(target + d, n).let { i -> if (i !in sharp) poster(wheel.items[i], px)?.let { sharp[i] = it } } }
                scope.launch(FullSpeed) {
                    try {
                        // Carries on from the title it's resting on, back in the first lap.
                        s.at.snapTo(Math.floorMod(s.at.value.roundToInt(), n).toFloat())
                        planSpin(n, target).forEach { m -> s.at.animateTo(m.to.toFloat(), tween(m.ms, easing = EASE.getValue(m.ease))) }
                        justLanded = true; s.result = wheel.items[target]
                    } finally { spinning = false }
                    if (wheel.removeAfterSpin) {
                        s.landed += wheel.items[target].id
                        val gone = s.landed.toSet()
                        // Finished even if you go straight to the title.
                        withContext(NonCancellable) { try { app.wheels.remove(id, gone) } catch (e: Exception) { error = said(e, "Couldn’t take that off the wheel") } }
                    }
                }
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Strip(s, wheel.items, tile, sharp) { item, most -> poster(item, minOf(px, most)) }
                val open = remember { FocusRequester() }
                val result = s.result
                Text(result?.title ?: "", color = C.text, fontSize = if (tv) 24.sp else 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).heightIn(min = 28.dp))
                Row(Modifier.padding(top = 12.dp).focusGroup(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    if (result != null) {
                        ActionButton("Open", primary = true, fill = C.spin, focusRequester = open, memoryKey = "open") { openPicked(nav, result) }
                        // It just landed: the remote goes to it.
                        if (tv && justLanded) LaunchedEffect(result) { delay(60); runCatching { open.requestFocus() } }
                    }
                    ActionButton(if (spinning) "Spinning…" else if (result != null) "Spin again" else "Spin", Ion.shuffle, primary = result == null, fill = C.spin, memoryKey = "spin", initial = true) { spin() }
                    if (tv) ActionButton("Edit", Ion.createOutline, memoryKey = "edit", onClick = edit)
                }
                error?.let { Text(it, color = C.danger, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) }
            }
        }
    }
}

@Composable
private fun Strip(s: Spinning, items: List<WheelItem>, tile: Dp, sharp: Map<Int, ImageBitmap>, load: suspend (WheelItem, Int) -> ImageBitmap?) {
    val pictures = remember(items) { mutableStateMapOf<Int, ImageBitmap>() }
    LaunchedEffect(items) {
        val most = sqrt(POSTER_BYTES / (items.size * 4 * 1.5)).toInt().coerceAtLeast(100)
        val slots = Semaphore(8)
        items.forEachIndexed { i, item -> launch { slots.withPermit { load(item, most)?.let { pictures[i] = it } } } }
    }
    // The pointer flicks aside as each poster passes and springs back, so it slows down with the strip.
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        withContext(FullSpeed) {
            var first = true
            snapshotFlow { floor(s.at.value + 0.5f) }.collectLatest {
                if (first) { first = false; return@collectLatest }
                tilt.animateTo(26f, tween(45))
                tilt.animateTo(0f, spring(dampingRatio = 0.15f, stiffness = 300f))
            }
        }
    }
    val words = rememberTextMeasurer()
    Box(Modifier.fillMaxWidth().height(tile * 1.5f + 40.dp).clipToBounds()) {
        val path = remember { Path() }
        Spacer(
            Modifier.fillMaxWidth().height(tile * 1.5f).align(Alignment.BottomStart).drawBehind {
                val w = tile.toPx()
                val h = size.height
                val step = w + 20.dp.toPx()
                val at = s.at.value
                val half = size.width / 2 / step + 1
                for (i in floor(at - half).toInt()..floor(at + half).toInt() + 1) {
                    val x = size.width / 2 + (i - at) * step - w / 2
                    if (x > size.width || x + w < 0) continue
                    val n = Math.floorMod(i, items.size)
                    path.reset(); path.addRoundRect(RoundRect(Rect(Offset(x, 0f), Size(w, h)), CornerRadius(10.dp.toPx())))
                    val picture = sharp[n] ?: pictures[n]
                    if (picture == null) {
                        drawPath(path, C.surfaceAlt)
                        if (items[n].posterUrl == null) {
                            val t = words.measure(items[n].title, TextStyle(color = C.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), overflow = TextOverflow.Ellipsis, maxLines = 5, constraints = Constraints(maxWidth = (w * 0.86f).toInt()))
                            drawText(t, topLeft = Offset(x + (w - t.size.width) / 2, (h - t.size.height) / 2))
                        }
                    } else clipPath(path) { drawImage(picture, dstOffset = IntOffset(x.roundToInt(), 0), dstSize = IntSize(w.roundToInt() + 1, h.roundToInt())) }
                }
            },
        )
        Icon(Ion.caretDown, 30.dp, C.spin, Modifier.align(Alignment.TopCenter).padding(top = 2.dp).graphicsLayer { rotationZ = tilt.value; transformOrigin = TransformOrigin(0.5f, 0f) })
    }
}

private class Draft {
    var before by mutableStateOf<Wheel?>(null)
    var ready by mutableStateOf(false)
    var name by mutableStateOf("")
    var items by mutableStateOf(emptyList<WheelItem>())
    var remove by mutableStateOf(false)
    var shared by mutableStateOf(false)
    fun fill(w: Wheel) { before = w; name = w.name; items = w.items; remove = w.removeAfterSpin; shared = w.shared; ready = true }
    val changed get() = before.let { b -> if (b == null) items.isNotEmpty() else name != b.name || items != b.items || remove != b.removeAfterSpin || shared != b.shared }
}

private val KINDS = listOf("both" to "Movies & TV", "movie" to "Movies", "tv" to "TV Shows")

/** Making or changing a wheel: its name and options, then posters to pick on or off it. */
@Composable
fun WheelEditScreen(app: AppState, nav: Nav, id: String?) {
    val tv = LocalTv.current
    val d = keep("draft") { Draft().also { it.ready = id == null } }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    if (!d.ready) LaunchedEffect(Unit) {
        try { d.fill(app.wheels.all().find { it.id == id } ?: throw ApiError("This wheel isn’t here any more.")) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { error = said(e, "Couldn’t open the wheel") }
    }
    fun save() {
        if (d.items.isEmpty()) { error = "Pick some titles to put on the wheel first."; return }
        busy = true
        scope.launch {
            try {
                val name = d.name.trim().ifEmpty { "My wheel" }
                app.wheels.save((d.before ?: Wheel(newWheelId(), name)).copy(name = name, items = d.items, removeAfterSpin = d.remove, shared = d.shared && app.server.value != null))
                nav.back()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { error = said(e, "Couldn’t save the wheel") } finally { busy = false }
        }
    }
    fun leave() { if (d.ready && d.changed && !busy) leaving = true else nav.back() }
    BackHandler { leave() }

    var tab by keep("tab") { mutableStateOf(if (id == null) "list" else "wheel") }
    // What was on the wheel when its tab was opened: one taken off stays in view, to put back, until you leave the tab.
    var onWheel by remember(d.ready) { mutableStateOf(d.items) }
    var query by keep("query") { mutableStateOf("") }
    var kind by keep("kind") { mutableStateOf("both") }
    var found by keep("found") { mutableStateOf<Pair<String, List<WheelItem>>?>(null) }
    val q = query.trim()
    LaunchedEffect(tab, q) {
        if (tab != "all" || found?.first == q) return@LaunchedEffect
        if (q.isNotEmpty()) delay(350)
        val r = try { if (q.isEmpty()) app.tmdb.page("/trending/all/week").items else app.tmdb.search(q) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = said(e, "Search failed"); emptyList() }
        found = q to r.map { wheelItem(it) }
    }
    val library by app.library.items.collectAsState()
    LaunchedEffect(Unit) { app.library.loadForDiscover() }
    val sheets = LocalSheets.current
    var order by keep("order") { mutableStateOf(Order("title", true)) }
    var have by keep("have") { mutableStateOf(true) }
    val mine = remember(library, q, kind, order, have) {
        listOf(Kind.MOVIE, Kind.TV).filter { kind == "both" || it.tmdb == kind }.flatMap { k -> library[k].orEmpty().filter { !have || !it.missing(k) || (k == Kind.TV && it.have > 0) }.map { k to it } }
            .filter { it.second.title.contains(q, true) }.let { l ->
                // Movies and shows are numbered separately, so which is which is looked up by the thing itself.
                val which = java.util.IdentityHashMap<LibItem, Kind>().apply { l.forEach { put(it.second, it.first) } }
                sort(l.map { it.second }, order, emptyMap()).map { which.getValue(it) to it }
            }.map { (k, i) -> wheelItem(k.tmdb, i.id, i.title, i.images.poster()) }
    }
    val on = remember(d.items) { d.items.map { it.id }.toSet() }
    val shown = when (tab) { "wheel" -> onWheel; "list" -> mine; else -> found?.takeIf { it.first == q }?.second }

    Page(if (id == null) "New wheel" else "Edit wheel", ::leave, trailing = {
        if (!tv && d.ready) Focusable(shape = RoundedCornerShape(8.dp), enabled = !busy, onClick = ::save) { Text(if (busy) "Saving…" else "Save", color = C.spin, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) }
    }) {
        if (!d.ready) { if (error != null) Problem(error!!) else Loading(); return@Page }
        BoxWithConstraints {
            val fit = gridFit(maxWidth, tv)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = LocalClearance.current + 24.dp)) {
                item("options") {
                    Column(Modifier.padding(horizontal = side()), Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Field(d.name, { d.name = it.take(60) }, Modifier.weight(1f), "Name (My wheel)")
                            if (tv) ActionButton("Save", Ion.checkmark, primary = true, fill = C.spin, busy = busy, initial = true, memoryKey = "save", onClick = ::save)
                        }
                        error?.let { Text(it, color = C.danger, fontSize = 13.sp) }
                        CardBlock {
                            ListRow("Remove titles once picked", "So the same one doesn’t come up twice", toggle = d.remove, divider = false) { d.remove = !d.remove }
                            if (app.server.value != null) ListRow("Share with everyone", "Other profiles and people on this server can spin and change it", toggle = d.shared) { d.shared = !d.shared }
                        }
                    }
                }
                item("tabs") {
                    Column(Modifier.padding(top = 10.dp)) {
                        Tabs(listOf("wheel" to "On the wheel · ${d.items.size}", "list" to "Library", "all" to "All titles"), tab, C.spin) { if (it == "wheel") onWheel = d.items; tab = it }
                        if (tab != "wheel") Field(query, { query = it }, Modifier.padding(horizontal = side(), vertical = 6.dp), if (tab == "list") "Search your library" else "Search movies & TV shows", Ion.search)
                        if (tab == "list") {
                            val missing = mine.filter { it.id !in on }
                            FlowRow(Modifier.padding(horizontal = side(), vertical = 6.dp).focusRestorer().focusGroup(), Arrangement.spacedBy(if (tv) 10.dp else 16.dp), Arrangement.spacedBy(6.dp)) {
                                ToolButton(KINDS.first { it.first == kind }.second, Ion.swapVertical, false, plain = !tv) { kind = KINDS[(KINDS.indexOfFirst { it.first == kind } + 1) % KINDS.size].first }
                                ToolButton(orders(Kind.MOVIE).first { it.first == order.key }.second, if (order.up) Ion.arrowUp else Ion.arrowDown, false, plain = !tv) {
                                    sheets.menu("Sort by", orders(if (kind == "movie") Kind.MOVIE else Kind.TV).filter { it.first != "qualityProfile" }.map { (k, n) -> Act(n, if (k == order.key) "Choose again to turn around" else null, selected = k == order.key) { order = order.next(k) } })
                                }
                                ToolButton("Downloaded only", if (have) Ion.checkbox else Ion.squareOutline, false, plain = !tv) { have = !have }
                                if (missing.isNotEmpty()) ToolButton("Add all ${missing.size}", Ion.add, false, plain = !tv) { d.items = d.items + missing }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (shown == null) item("wait") { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.spin) } }
                else if (shown.isEmpty()) item("none") {
                    Text(when (tab) { "wheel" -> "Nothing on it yet. Pick titles from Library or All titles."; "list" -> if (library.isEmpty()) "Your library is empty. Look in All titles." else "Nothing here matches."; else -> "No results." }, color = C.textMuted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = side(), vertical = 8.dp))
                }
                else items(shown.chunked(fit.columns), key = { "$tab-${it.first().id}" }) { line ->
                    GridLine(line, fit) { x ->
                        key(x.id) { Pick(x, x.id in on, fit.width, { openPicked(nav, x) }) { d.items = if (x.id in on) d.items.filterNot { it.id == x.id } else d.items + x } }
                    }
                }
            }
        }
    }
    if (leaving) Menu("Save this wheel?", { leaving = false }) {
        if (d.items.isNotEmpty()) MenuItem("Save", icon = Ion.checkmark) { leaving = false; save() }
        MenuItem("Don’t save", icon = Ion.close) { leaving = false; nav.back() }
        if (tv) MenuItem("Keep editing", icon = Ion.pencil) { leaving = false }
    }
}

/** A poster that goes on or off the wheel. */
@Composable
private fun Pick(x: WheelItem, on: Boolean, width: Dp, onHold: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.width(width).wholeCard(onClick, onHold)) {
        Focusable(Modifier.fillMaxWidth().aspectRatio(2f / 3f).semantics { contentDescription = x.title; selected = on }, onLongClick = onHold, onClick = onClick) {
            Box(Modifier.fillMaxSize().background(C.surfaceAlt)) {
                if (x.posterUrl != null) AsyncImage(Img.any(x.posterUrl), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(x.title, color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(8.dp), maxLines = 4)
                if (on) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                    Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).clip(RoundedCornerShape(6.dp)).background(C.spin), contentAlignment = Alignment.Center) { Icon(Ion.checkmark, 18.dp, Color.White) }
                }
            }
        }
        Text(x.title, color = C.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}

private fun openPicked(nav: Nav, x: WheelItem) {
    if (x.tmdbId != null) nav.go(Screen.Title(x.mediaType, x.tmdbId))
    else if (x.libraryId != null) nav.go(Screen.Item(if (x.mediaType == "movie") Kind.MOVIE else Kind.TV, x.libraryId))
}
