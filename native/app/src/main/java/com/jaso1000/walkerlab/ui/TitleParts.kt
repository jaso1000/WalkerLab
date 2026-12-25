@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.CinemaNotice
import com.jaso1000.walkerlab.data.Img

/** What the top of a title's page shows, whether it came from TMDB or the library. */
data class Look(
    val title: String, val poster: String?, val backdrop: String?, val logo: String? = null, val facts: List<String> = emptyList(), val kind: String? = null,
    val overview: String? = null, val notice: CinemaNotice? = null, val square: Boolean = false,
    /** Said under the facts in its own colour: "Streaming", "Deleted before". */
    val state: Pair<String, Color>? = null,
    /** Phones: a badge over the title, one beside the facts, and a line in its own colour under them. */
    val top: Pair<String, Color>? = null, val badge: Pair<String, Color>? = null, val note: Pair<String, Color>? = null, val stars: String? = null, val heading: String = "Overview",
)

class PageButton(val label: String, val icon: String, val primary: Boolean = false, val tint: Color? = null, val busy: Boolean = false, val onClick: () -> Unit)

/**
 * A title's page. TV: the whole backdrop at the top right with the title, facts and one row of buttons
 * beside it, then `first` on the same screenful (a show's seasons and episodes). Phones: the backdrop
 * across the top, the poster beside the title, and the buttons in one row of tiles.
 */
@Composable
fun TitlePage(nav: Nav, look: Look, buttons: List<PageButton>, onPoster: (() -> Unit)? = null, tight: Boolean = false, first: (@Composable () -> Unit)? = null, body: LazyListScope.() -> Unit) {
    if (LocalTv.current) TvTitle(look, buttons, tight, first, body) else PhoneTitle(nav, look, buttons, onPoster, first, body)
}

@Composable
private fun TvTitle(look: Look, buttons: List<PageButton>, tight: Boolean, first: (@Composable () -> Unit)?, body: LazyListScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(C.background)) {
        HeroArt(look.backdrop)
        val list = rememberLazyListState()
        val memory = LocalFocusMemory.current
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPageSnap(list, 56.dp)) {
            LazyColumn(Modifier.fillMaxSize().fadeEdges(list, top = false), list, contentPadding = PaddingValues(bottom = 28.dp)) {
                item("top") {
                    Column(if (tight) Modifier.noSliver() else Modifier) {
                        Column(Modifier.padding(start = SIDE_TV, end = SIDE_TV, top = if (tight) 24.dp else 44.dp, bottom = if (tight) 4.dp else 14.dp)) {
                            val narrow = Modifier.widthIn(max = 500.dp) // all but the facts, which stay on one line
                            TitleLogo(look.logo, look.title, Modifier.width(300.dp).height(if (tight) 72.dp else 90.dp)) {
                                Text(look.title, color = C.text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = narrow)
                            }
                            Text(look.facts.joinToString("  ·  "), color = C.text, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
                            Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(10.dp)) {
                                look.state?.let { Text(it.first, color = it.second, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold) }
                                look.kind?.let { Text(it, color = C.textSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = narrow) }
                            }
                            look.overview?.takeIf { it.isNotBlank() }?.let { Story(look.title, it, (if (tight) 3 else 4) - (if (look.notice != null) 1 else 0), if (tight) 13.sp else 14.sp, if (tight) 18.sp else 19.sp, Modifier.padding(top = 3.dp)) }
                            look.notice?.let { CinemaCard(it, Modifier.padding(top = if (tight) 8.dp else 14.dp)) }
                            // Moved out by the room the first one's outline takes.
                            Row(Modifier.padding(top = if (tight) 10.dp else 16.dp).offset(x = (-4).dp).horizontalScroll(rememberScrollState()).padding(4.dp).focusRestorer().focusGroup(), Arrangement.spacedBy(10.dp)) {
                                buttons.forEachIndexed { i, b -> ActionButton(b.label, b.icon, b.primary, iconTint = b.tint, busy = b.busy, memoryKey = "button-$i", initial = i == 0 && memory.key == null, onClick = b.onClick) }
                            }
                        }
                        first?.invoke()
                    }
                }
                body()
            }
        }
    }
}

/** A top part that all but fills the screen fills it, so no slice of the next row shows. */
@Composable
private fun Modifier.noSliver(): Modifier {
    val screen = LocalConfiguration.current.screenHeightDp
    return layout { m, c ->
        val p = m.measure(c)
        val all = screen.dp.roundToPx()
        layout(p.width, if (p.height in all - 36.dp.roundToPx()..all) all else p.height) { p.place(0, 0) }
    }
}

/** What it's about. When it's cut short, the rest opens (TV: in the middle of the screen; phones: in place). */
@Composable
fun Story(title: String, story: String, lines: Int, size: TextUnit = 14.sp, line: TextUnit = 20.sp, modifier: Modifier = Modifier, heading: String = "Overview") {
    val tv = LocalTv.current
    val sheets = LocalSheets.current
    var cut by remember(story) { mutableStateOf(false) }
    var whole by remember(story) { mutableStateOf(false) }
    if (!tv) {
        CardBlock(modifier) {
            Focusable(Modifier.fillMaxWidth(), zoom = 1f, enabled = cut || whole, onClick = { whole = !whole }) {
                Column(Modifier.padding(16.dp)) {
                    CardTitle(heading, Modifier.padding(bottom = 8.dp))
                    Text(story, color = C.textSecondary, fontSize = size, lineHeight = line, maxLines = if (whole) Int.MAX_VALUE else lines, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) cut = it.hasVisualOverflow })
                    if (cut || whole) Text(if (whole) "Show less" else "Read more", color = LocalTint.current, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        return
    }
    // Moved out by the room its outline takes, so the words line up with everything else.
    Focusable(modifier.offset(x = (-7).dp).widthIn(max = 514.dp), shape = RoundedCornerShape(8.dp), zoom = 1f, memoryKey = "story", enabled = cut, onClick = { sheets.read(title, story) }) { focused ->
        Text(story, color = if (focused) C.text else C.textSecondary, fontSize = size, lineHeight = line, maxLines = lines, overflow = TextOverflow.Ellipsis, onTextLayout = { cut = it.hasVisualOverflow }, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
    }
}

/** Only in theaters, or not out yet. */
@Composable
fun CinemaCard(n: CinemaNotice, modifier: Modifier = Modifier) {
    val tv = LocalTv.current
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(C.accent.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(if (n.title == "Not out yet") Ion.calendarOutline else Ion.filmOutline, 22.dp, C.accent)
        val title = @Composable { Text(n.title, color = C.accent, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold) }
        val detail = @Composable { Text(n.detail, color = C.text, fontSize = 13.sp, lineHeight = 18.sp) }
        if (tv) { title(); detail() } else Column { title(); detail() }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PhoneTitle(nav: Nav, look: Look, buttons: List<PageButton>, onPoster: (() -> Unit)?, first: (@Composable () -> Unit)?, body: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize().background(C.background)) {
        val tall = if (maxWidth > 560.dp) 340.dp else 260.dp
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = LocalClearance.current + 24.dp)) {
            item("top") {
                Box(Modifier.fillMaxWidth()) {
                    AsyncImage(
                        Img.backdrop(look.backdrop ?: look.poster), null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                        modifier = Modifier.matchParentSize().drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.45f to C.background.copy(alpha = 0.45f), 1f to C.background)) },
                    )
                    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = tall).padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
                        Focusable(Modifier.width(90.dp).aspectRatio(if (look.square) 1f else 2f / 3f), shape = RoundedCornerShape(10.dp), enabled = onPoster != null, onClick = { onPoster?.invoke() }) {
                            Box(Modifier.fillMaxSize().background(C.surfaceAlt)) { if (look.poster != null) AsyncImage(Img.poster(look.poster), look.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                            look.top?.let { Badge(it.first, it.second) }
                            Text(look.title, color = C.text, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            if (look.facts.isNotEmpty() || look.badge != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                                if (look.facts.isNotEmpty()) Text(look.facts.joinToString(" · "), color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                                look.badge?.let { Badge(it.first, it.second) }
                            }
                            look.note?.let { Text(it.first, color = it.second, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            look.kind?.let { Text(it, color = C.textSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            look.stars?.let { Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ion.star, 13.dp, LocalTint.current); Text(it, color = C.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold) } }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 7.dp), Arrangement.spacedBy(12.dp)) {
                    look.notice?.let { CinemaCard(it, Modifier.fillMaxWidth()) }
                    buttons.filter { it.primary }.forEach { b -> ActionButton(b.label, null, primary = true, modifier = Modifier.fillMaxWidth(), fill = b.tint ?: LocalTint.current, busy = b.busy, onClick = b.onClick) }
                    val rest = buttons.filter { !it.primary }
                    if (rest.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { rest.forEach { b -> TileButton(b.label, b.icon, b.tint ?: C.text, b.busy, b.onClick) } }
                }
            }
            if (first != null) item("first") { first() }
            look.overview?.takeIf { it.isNotBlank() }?.let { item("overview") { Story(look.title, it, 14, modifier = CARD, heading = look.heading) } }
            body()
        }
        Focusable(Modifier.statusBarsPadding().padding(12.dp), shape = CircleShape, onClick = { nav.back() }) { Box(Modifier.size(40.dp).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(Ion.arrowBack, 22.dp, C.text, label = "Back") } }
    }
}

/** What a box on a title's page is about, at the top inside it. */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) = Text(text, color = C.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, modifier = modifier)

/** Names and values about a title. Takes focus on TV so the remote can scroll down to it. */
@Composable
fun Facts(all: List<Pair<String, String>>, words: List<String> = emptyList(), title: String = "Details", tap: Map<String, () -> Unit> = emptyMap(), movie: Boolean = false, more: (@Composable () -> Unit)? = null) {
    if (all.isEmpty() && words.isEmpty()) return
    if (!LocalTv.current) {
        if (all.isNotEmpty()) DetailsCard(title, all, movie, tap, more)
        TagBox(words)
        return
    }
    Focusable(Modifier.fillMaxWidth().padding(horizontal = SIDE_TV, vertical = 6.dp), zoom = 1f, shape = RoundedCornerShape(14.dp), memoryKey = "facts-$title", onClick = {}) {
        Column(Modifier.fillMaxWidth().background(C.surface).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Text(title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(34.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                all.forEach { (k, v) -> Column { Text(k, color = C.textSecondary, fontSize = 12.sp); Text(v, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } }
            }
            if (words.isNotEmpty()) Text(words.joinToString(", "), color = C.textMuted, fontSize = 13.sp, lineHeight = 19.sp)
        }
    }
}
