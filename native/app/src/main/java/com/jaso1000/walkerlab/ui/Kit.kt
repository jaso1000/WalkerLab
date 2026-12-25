package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.sectionMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---- Menus and questions ----
class Act(val label: String, val detail: String? = null, val icon: String? = null, val tint: Color = C.textSecondary, val danger: Boolean = false, val selected: Boolean = false, val onClick: () -> Unit)

/** The menu or question that's open, whichever page asked for it. */
class Sheets {
    private var open by mutableStateOf<(@Composable (() -> Unit) -> Unit)?>(null)
    fun show(content: @Composable (close: () -> Unit) -> Unit) { open = content }
    fun menu(title: String?, choices: List<Act>, note: String? = null) = show { close ->
        Menu(title, close) {
            if (note != null) Text(note, color = C.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp))
            choices.forEach { c -> MenuItem(c.label, c.detail, c.selected, c.icon, if (c.danger) C.danger else c.tint, c.danger) { close(); c.onClick() } }
        }
    }
    fun confirm(title: String, message: String, action: String, onConfirm: () -> Unit) = show { close -> Confirm(title, message, action, close, onConfirm) }
    /** A question with more than one way to say yes. */
    fun ask(title: String, message: String, vararg choices: Act) = menu(title, choices.toList(), message)
    fun prompt(title: String, field: PromptField, action: String, onDone: (String) -> Unit) = show { close -> Prompt(title, listOf(field), action, close) { close(); onDone(it[0]) } }
    /** Words too long for their page. */
    fun read(title: String, text: String) = show { close ->
        Menu(title, close) { Focusable(zoom = 1f, onClick = close) { Text(text, color = C.text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(14.dp)) } }
    }
    @Composable
    fun Host() { open?.let { c -> key(c) { c { if (open === c) open = null } } } }
}
val LocalSheets = staticCompositionLocalOf { Sheets() }

/** "Added", "Search started", or what went wrong: at the bottom for a few seconds. */
@Composable
fun BoxScope.NoticeHost(app: AppState) {
    val n = app.notice.collectAsState().value ?: return
    LaunchedEffect(n) { delay(if (n.bad) 6000 else 2600); if (app.notice.value === n) app.notice.value = null }
    Row(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = if (LocalTv.current) 28.dp else 96.dp).widthIn(max = 520.dp)
            .clip(RoundedCornerShape(12.dp)).background(C.surfaceAlt).pointerInput(n) { detectTapGestures { app.notice.value = null } }.padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(if (n.bad) Ion.alertCircleOutline else Ion.checkmarkCircle, 20.dp, if (n.bad) C.danger else C.success)
        Text(n.text, color = C.text, fontSize = 14.sp, lineHeight = 19.sp)
    }
}

// ---- Loading ----
/** Something a page loads: what it last got stays up while it asks again. */
class Loaded<T : Any> {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    suspend fun load(get: suspend () -> T) {
        busy = true
        try { value = get(); error = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Couldn’t load this." }
        finally { busy = false }
    }
}

class Load<T : Any>(val data: Loaded<T>, val again: () -> Unit) { val value get() = data.value }

/** Loads when the page opens (and each time it's come back to), and every `every` seconds while it's on screen. */
@Composable
fun <T : Any> rememberLoad(name: String, vararg keys: Any?, every: Int? = null, get: suspend () -> T): Load<T> {
    val data = keep("load-$name-${keys.joinToString()}") { Loaded<T>() }
    val now by rememberUpdatedState(get)
    var n by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(data, n) {
        if (every == null) data.load { now() }
        else owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { data.load { now() }; delay(every * 1000L) } }
    }
    return remember(data) { Load(data) { n++ } }
}

/** Draws what a page loaded, a spinner before that, or what went wrong. */
@Composable
fun <T : Any> Ready(l: Load<T>, content: @Composable (T) -> Unit) {
    val v = l.value
    if (v != null) content(v) else if (l.data.error != null) Problem(l.data.error!!, l.again) else Loading()
}

/** Pull down to ask again, on phones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Pull(busy: Boolean, again: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    if (LocalTv.current) { Box(modifier.fillMaxSize(), content = content); return }
    // The refresh icon at the end of the tabs asks the page that's showing.
    val here = LocalAgain.current
    androidx.compose.runtime.SideEffect { here?.set(0, again) }
    // Only for a pull: pages that keep themselves up to date would flash it every few seconds.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    PullToRefreshBox(pulled && busy, { pulled = true; again() }, modifier.fillMaxSize(), content = content)
}

// ---- Pages ----
/** A section's page: its icon and name, and whatever goes on the right. */
@Composable
fun SectionPage(app: AppState, id: String, trailing: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val m = sectionMeta(id)
    Page(app.setup.collectAsState().value.name(id), null, m.icon, m.tint, trailing, content = content)
}

@Composable
fun RoundButton(icon: String, label: String, tint: Color = C.text, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Focusable(modifier, shape = androidx.compose.foundation.shape.CircleShape, memoryKey = "round-$label", onClick = onClick) { Box(Modifier.size(42.dp).background(C.surface), contentAlignment = Alignment.Center) { Icon(icon, 20.dp, tint, label = label) } }

/** A section with nothing behind it yet. */
@Composable
fun NotSetUp(nav: Nav, service: String, label: String) = Centered {
    Text("$label isn’t set up yet.", color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text("Add its address and API key and it shows up here.", color = C.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
    ActionButton("Set up $label", Ion.settingsOutline, primary = true, initial = true) { nav.go(Screen.Settings("service", service)) }
}

private val LocalAgain = staticCompositionLocalOf<Array<(() -> Unit)?>?> { null }

/** Tabs that swipe on a phone, with `aside` and a refresh icon at their end. On TV only the one you're on is there. */
@Composable
fun ColumnScope.TabPages(tabs: List<String>, tint: Color, name: String = "tab", onTab: (Int) -> Unit = {}, under: @Composable (Int) -> Unit = {}, refresh: Boolean = true, aside: (@Composable (Int) -> Unit)? = null, page: @Composable (Int) -> Unit) {
    val at = keep(name) { mutableIntStateOf(0) }
    if (LocalTv.current) {
        Tabs(tabs.mapIndexed { i, t -> "$i" to t }, "${at.intValue}", tint) { at.intValue = it.toInt(); onTab(at.intValue) }
        under(at.intValue)
        Box(Modifier.weight(1f).fillMaxWidth()) { key(at.intValue) { page(at.intValue) } }
        return
    }
    val pager = rememberPagerState(at.intValue.coerceAtMost(tabs.lastIndex)) { tabs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (at.intValue != it) { at.intValue = it; onTab(it) } } }
    val agains = remember { tabs.map { arrayOfNulls<() -> Unit>(1) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Tabs(tabs.mapIndexed { i, t -> "$i" to t }, "${pager.targetPage}", tint) { scope.launch { pager.animateScrollToPage(it.toInt()) } } }
        aside?.invoke(pager.targetPage)
        if (refresh) IconTap(Ion.refresh, "Refresh", tint) { agains[pager.targetPage][0]?.invoke() }
    }
    under(pager.targetPage)
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { it }) { i -> androidx.compose.runtime.CompositionLocalProvider(LocalAgain provides agains[i]) { page(i) } }
}

/** A list of rows: one column on a phone, more where there's room. */
@Composable
fun RowGrid(state: LazyGridState = rememberLazyGridState(), modifier: Modifier = Modifier, min: Dp = 340.dp, end: Dp = 0.dp, content: LazyGridScope.() -> Unit) {
    val tv = LocalTv.current
    LazyVerticalGrid(
        GridCells.Adaptive(min), modifier.fillMaxSize().fadeEdges(state).then(if (tv) Modifier.focusRestorer().focusGroup() else Modifier), state,
        contentPadding = PaddingValues(start = side(), end = side() + end, top = 8.dp, bottom = LocalClearance.current + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 14.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(if (tv) 12.dp else 10.dp), content = content,
    )
}
fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { content() }
fun LazyGridScope.empty(text: String) = wide("empty") { Text(text, color = C.textSecondary, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(48.dp)) }

/** Small coloured words saying how something stands. No box around them. */
@Composable
fun Status(text: String, color: Color) = Text(text, color = color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)

/** A card in a list: a picture, a name, and lines under it. */
@Composable
fun RowCard(
    title: String, picture: String? = null, lines: List<Pair<String, Color>> = emptyList(), square: Boolean = false, memoryKey: String? = null, initial: Boolean = false,
    progress: Float? = null, tint: Color = LocalTint.current, onLongClick: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null, showPicture: Boolean = true,
    /** After `lines`: how it stands, then more lines under that. Phones also have a score, words in the corner and what the bar says. */
    badge: Say? = null, under: List<Pair<String, Color>> = emptyList(), stars: Double? = null, corner: Pair<String, Color>? = null, barWords: String? = null, onClick: () -> Unit,
) {
    if (!LocalTv.current) {
        @Composable fun words(all: List<Pair<String, Color>>) = all.filter { it.first.isNotBlank() }.forEach { (t, c) -> Text(t, color = c, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (c == C.textSecondary || c == C.textMuted || c == C.danger || t.startsWith("•")) FontWeight.Normal else FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        Focusable(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), zoom = 1f, onLongClick = onLongClick, onClick = onClick) {
            Row(Modifier.fillMaxWidth().background(C.surface).padding(start = if (showPicture) 10.dp else 12.dp, end = if (trailing != null) 2.dp else 12.dp, top = if (showPicture) 10.dp else 12.dp, bottom = if (showPicture) 10.dp else 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (showPicture) Box(Modifier.width(60.dp).height(if (square) 60.dp else 90.dp).clip(RoundedCornerShape(8.dp)).background(C.surfaceAlt)) {
                    if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, color = C.text, fontSize = if (showPicture) 15.sp else 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        corner?.let { Text(it.first, color = it.second, fontSize = 12.sp, lineHeight = 20.sp, maxLines = 1) }
                    }
                    if (progress != null && barWords == null) ThinBar(progress, tint, Modifier.padding(vertical = 2.dp))
                    words(lines)
                    badge?.let { BadgeLine(it) }
                    words(under)
                    stars?.takeIf { it > 0 }?.let { Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ion.star, 12.dp, tint); Text("%.1f".format(it), color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp) } }
                    if (progress != null && barWords != null) { ThinBar(progress, tint, Modifier.padding(top = 2.dp)); words(listOf(barWords to C.textSecondary)) }
                }
                trailing?.invoke(this)
            }
        }
        return
    }
    @Suppress("NAME_SHADOWING")
    val lines = lines + listOfNotNull(badge?.let { listOf(it.text, it.beside, it.also?.first ?: "").filter { w -> w.isNotBlank() }.joinToString(" · ") to it.color }) + under
    Focusable(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), zoom = 1.02f, memoryKey = memoryKey, initial = initial, onLongClick = onLongClick, onClick = onClick) {
        Column(Modifier.fillMaxWidth().background(C.surface)) {
            Row(Modifier.fillMaxWidth().padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (showPicture) Box(Modifier.width(if (square) 56.dp else 54.dp).height(if (square) 56.dp else 81.dp).clip(RoundedCornerShape(8.dp)).background(C.surfaceAlt)) {
                    if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(title, color = C.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    lines.filter { it.first.isNotBlank() }.forEach { (t, c) -> Text(t, color = c, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (c == C.textSecondary) FontWeight.Medium else FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                trailing?.invoke(this)
            }
            if (progress != null) ProgressLine(progress, color = tint)
        }
    }
}

/** The alphabet down the right of a long list: slide along it, or tap a letter. */
@Composable
fun LetterStrip(letters: Set<Char>, tint: Color, modifier: Modifier = Modifier, onLetter: (Char) -> Unit) {
    val feel = LocalHapticFeedback.current
    var at by remember { mutableStateOf<Char?>(null) }
    fun pick(y: Float, h: Int) {
        val i = (y / h * LETTERS.size).toInt().coerceIn(0, LETTERS.lastIndex)
        // The nearest one there is something under.
        val l = LETTERS.withIndex().filter { it.value in letters }.minByOrNull { kotlin.math.abs(it.index - i) }?.value ?: return
        if (l != at) { at = l; feel.performHapticFeedback(HapticFeedbackType.TextHandleMove); onLetter(l) }
    }
    Column(
        modifier.width(26.dp).fillMaxHeight()
            .pointerInput(letters) { detectVerticalDragGestures({ pick(it.y, size.height) }, { at = null }, { at = null }) { c, _ -> c.consume(); pick(c.position.y, size.height) } }
            .pointerInput(letters) { detectTapGestures { pick(it.y, size.height); at = null } },
    ) {
        LETTERS.forEach { l -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("$l", color = if (l !in letters) C.textMuted.copy(alpha = 0.4f) else if (l == at) tint else C.textSecondary, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold) } }
    }
}

/** A name and its value, in a card of them. */
@Composable
fun FactRow(label: String, value: String, divider: Boolean = true, color: Color = C.text) {
    if (divider) Hairline()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
        Text(label, color = C.textSecondary, fontSize = if (LocalTv.current) 14.sp else 13.sp)
        Text(value, color = color, fontSize = if (LocalTv.current) 14.sp else 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** One of a page's main buttons on a phone: an icon over its name, all the same size in one row. */
@Composable
fun RowScope.TileButton(label: String, icon: String, tint: Color = C.text, busy: Boolean = false, onClick: () -> Unit) {
    Focusable(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), zoom = 1.03f, enabled = !busy, memoryKey = "tile-$label", onClick = onClick) {
        Column(Modifier.fillMaxWidth().background(C.surface).padding(horizontal = 4.dp, vertical = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Icon(icon, 20.dp, tint)
            Text(label, color = C.text, fontSize = if (LocalTv.current) 12.sp else 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A choice of a few: "Sort: Title". Opens a menu. */
@Composable
fun PickButton(label: String, icon: String? = null, tint: Color = LocalTint.current, onClick: () -> Unit) =
    if (!LocalTv.current) Focusable(shape = RoundedCornerShape(10.dp), onClick = onClick) {
        Row(Modifier.background(C.surface).padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(label, color = C.text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (icon != null) Icon(icon, 15.dp, tint)
        }
    } else
    Focusable(shape = RoundedCornerShape(8.dp), zoom = 1.04f, memoryKey = "pick-$icon", onClick = onClick) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, 16.dp, tint)
            Text(label, color = C.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
