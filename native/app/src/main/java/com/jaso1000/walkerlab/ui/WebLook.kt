package com.jaso1000.walkerlab.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Detail
import com.jaso1000.walkerlab.data.Filters
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.J
import com.jaso1000.walkerlab.data.Named
import com.jaso1000.walkerlab.data.at
import com.jaso1000.walkerlab.data.bytes
import com.jaso1000.walkerlab.data.day
import com.jaso1000.walkerlab.data.int
import com.jaso1000.walkerlab.data.long
import com.jaso1000.walkerlab.data.moment
import com.jaso1000.walkerlab.data.str

// The pieces the phone app shares with the web one, drawn the way the web draws them.

/** How something stands, on a small tinted tag. */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, color = if (color == C.textMuted) C.textSecondary else color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = modifier.clip(RoundedCornerShape(6.dp)).background(if (color == C.textMuted || color == C.textSecondary) C.surfaceAlt else color.copy(alpha = if (color == C.info) 0.18f else 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp),
)

/** A badge, what's said beside it, and sometimes a second badge or an icon before it. On a TV it's one line of words. */
class Say(val text: String, val color: Color, val beside: String = "", val also: Pair<String, Color>? = null, val icon: Pair<String, Color>? = null, val besideColor: Color = C.textSecondary)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BadgeLine(s: Say, modifier: Modifier = Modifier) = FlowRow(modifier, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
    s.icon?.let { Icon(it.first, 14.dp, it.second) }
    Badge(s.text, s.color)
    if (s.beside.isNotBlank()) Text(s.beside, color = s.besideColor, fontSize = 12.sp, lineHeight = 16.sp)
    s.also?.let { Badge(it.first, it.second) }
}

/** The thin line inside a card. */
@Composable
fun ThinBar(value: Float, color: Color, modifier: Modifier = Modifier, height: Int = 4) = Box(modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(C.surfaceAlt)) {
    if (value > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.01f, 1f)).clip(CircleShape).background(color))
}

/** The small headings inside and above cards: "DISK SPACE". */
@Composable
fun SmallHead(text: String, modifier: Modifier = Modifier) = Text(text, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = modifier)

/** The square button beside a library's search. */
@Composable
fun PlusSquare(label: String, tint: Color, onClick: () -> Unit) = Focusable(shape = RoundedCornerShape(10.dp), onClick = onClick) { Box(Modifier.size(48.dp).background(tint), contentAlignment = Alignment.Center) { Icon(Ion.add, 26.dp, onTint(tint), label = label) } }

/** A row of a menu-like card: icon, words, and a chevron. */
@Composable
fun ColumnScope.MenuRow(label: String, icon: String, tint: Color, first: Boolean = false, onClick: () -> Unit) {
    if (!first) Hairline()
    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(icon, 19.dp, tint)
            Text(label, color = C.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(Ion.chevronForward, 16.dp, C.textSecondary)
        }
    }
}

/** Numbers side by side with lines between them. */
@Composable
fun NumberCard(all: List<Pair<String, String>>) = Row(Modifier.fillMaxWidth().border(1.dp, C.border, RoundedCornerShape(14.dp)).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    all.forEachIndexed { i, (n, v) ->
        if (i > 0) Box(Modifier.size(1.dp, 34.dp).background(C.border))
        Column(Modifier.weight(1f).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(v, color = C.text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(n, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
        }
    }
}

// ---- A title's page ----
val CARD = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)

/** An icon, a name and its value, with a line above. */
@Composable
fun IconFact(label: String, value: String, tint: Color, icon: String = FACT_ICONS[label] ?: Ion.informationCircleOutline, onClick: (() -> Unit)? = null) {
    Hairline()
    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), enabled = onClick != null, onClick = { onClick?.invoke() }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, 16.dp, tint)
            Text(label, color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 10.dp, end = 16.dp))
            Text(value, color = C.text, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            if (onClick != null) Icon(Ion.pencil, 14.dp, tint, Modifier.padding(start = 6.dp), label = "Change")
        }
    }
}
private val FACT_ICONS = mapOf(
    "Studio" to Ion.businessOutline, "Language" to Ion.globeOutline, "Country" to Ion.flagOutline, "Added" to Ion.calendarOutline, "Min. Availability" to Ion.alertCircleOutline, "Storage" to Ion.cloudOutline, "Folder" to Ion.folderOutline,
    "Network" to Ion.tvOutline, "First aired" to Ion.calendarOutline, "Last aired" to Ion.calendarOutline, "Airs" to Ion.timeOutline, "Type" to Ion.pricetagOutline, "Seasons" to Ion.albumsOutline, "Subtitles" to Ion.documentTextOutline, "Release group" to Ion.pricetagOutline,
)
private val DATES = listOf(Triple("In Theaters", "Theaters", Ion.filmOutline), Triple("Digital", "Digital", Ion.cloudOutline), Triple("Disc", "Physical", Ion.discOutline))

/** Everything known about a title: a movie's three dates side by side, then a row for each of the rest. */
@Composable
fun DetailsCard(title: String, all: List<Pair<String, String>>, movie: Boolean, tap: Map<String, () -> Unit>, more: (@Composable () -> Unit)?) {
    val tint = LocalTint.current
    val dated = DATES.map { it.first }
    CardBlock(CARD) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)) {
            CardTitle(title, Modifier.padding(bottom = 12.dp))
            if (movie) Row(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                DATES.forEach { (key, name, icon) ->
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Icon(icon, 18.dp, tint)
                        Text(name, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                        Text(all.find { it.first == key }?.second ?: "Unknown", color = C.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            all.filter { it.first !in dated }.forEach { (k, v) -> IconFact(k, v, tint, onClick = tap[k]) }
            more?.invoke()
        }
    }
}

/** Where a title streams, as a row of the details. */
@Composable
fun ProviderRow(nav: Nav, d: Detail?, type: String, region: String) {
    val on = d.streamsOn(region)
    if (on.isEmpty()) return
    Hairline()
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Ion.playCircleOutline, 16.dp, LocalTint.current)
        Text("Streaming on", color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f).padding(start = 2.dp))
        on.take(5).forEach { p ->
            Focusable(shape = RoundedCornerShape(9.dp), onClick = { nav.go(Screen.Category("streaming", type, p.name, Filters(providers = listOf(Named(p.id, p.name, image = p.logoPath))))) }) { AsyncImage(Img.badge(p.logoPath), p.name, Modifier.size(34.dp).background(C.surfaceAlt), contentScale = ContentScale.Crop) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagBox(words: List<String>) {
    if (words.isEmpty()) return
    CardBlock(CARD) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            CardTitle("Tags")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEach { w ->
                    Row(Modifier.border(1.dp, C.border, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 5.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        Icon(Ion.pricetagOutline, 12.dp, LocalTint.current)
                        Text(w, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private val WRITING = setOf("Writer", "Screenplay", "Story", "Teleplay", "Creator")
@Composable
fun CastBox(nav: Nav, d: Detail?) {
    val crew = (d?.credits?.crew.orEmpty() + d?.aggregateCredits?.crew.orEmpty()).distinctBy { it.id }
    val cast = (d?.aggregateCredits ?: d?.credits)?.cast.orEmpty().distinctBy { it.id }
    val directors = crew.filter { "Director" in it.allJobs }.take(4)
    val writers = crew.filter { p -> p.allJobs.any { it in WRITING } }.take(6)
    if (cast.isEmpty() && directors.isEmpty() && writers.isEmpty()) return
    var whole by rememberSaveable { mutableStateOf(false) }
    CardBlock(CARD) {
        BoxWithConstraints {
            val across = if (maxWidth > 560.dp) 4 else 2
            Column(Modifier.padding(16.dp)) {
                CardTitle("Cast & Crew", Modifier.padding(bottom = 2.dp))
                @Composable fun group(name: String, all: List<Triple<Int, String, Pair<String?, String?>>>) {
                    if (all.isEmpty()) return
                    Text(name, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    all.chunked(across).forEach { line ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                            line.forEach { (id, who, more) ->
                                Focusable(Modifier.weight(1f), zoom = 1f, shape = RoundedCornerShape(10.dp), onClick = { nav.go(Screen.Person(id)) }) {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                                        Box(Modifier.size(40.dp).clip(CircleShape).background(C.surfaceAlt), contentAlignment = Alignment.Center) {
                                            if (more.first != null) AsyncImage(Img.face(more.first), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ion.personOutline, 18.dp, C.textMuted)
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(who, color = C.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            more.second?.takeIf { it.isNotBlank() }?.let { Text(it, color = C.textSecondary, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        }
                                    }
                                }
                            }
                            repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                group("Director", directors.map { Triple(it.id, it.name, it.profilePath to null) })
                group(if (writers.all { p -> "Creator" in p.allJobs }) "Creators" else "Writers", writers.map { Triple(it.id, it.name, it.profilePath to null) })
                val few = across * 3
                group("Cast", (if (whole) cast else cast.take(few)).map { Triple(it.id, it.name, it.profilePath to it.part) })
                if (cast.size > few) Focusable(Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp), onClick = { whole = !whole }) { Text(if (whole) "Show Less" else "Show All (${cast.size})", color = LocalTint.current, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            }
        }
    }
}

// ---- A file ----
/** A file: its name, size and quality; tapped, everything known about it and a way to delete it. */
@Composable
fun FileBox(name: String, f: J, streamed: Boolean = false, open: Boolean = false, modifier: Modifier = CARD, onDelete: () -> Unit) {
    var opened by rememberSaveable(f.int("id")) { mutableStateOf(open) }
    val tint = LocalTint.current
    CardBlock(modifier) {
        Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(0.dp), onClick = { opened = !opened }) {
            Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
                Text(name, color = C.text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                        f.long("size")?.takeIf { it > 0 }?.let { Badge(bytes(it), if (streamed) C.info else C.success) }
                        f.at("quality").at("quality").str("name")?.let { Badge(it, tint, Modifier.weight(1f, fill = false)) }
                        moment(f.str("dateAdded"))?.let { Text(it.day(), color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1) }
                    }
                    Icon(if (opened) Ion.chevronUp else Ion.chevronDown, 18.dp, tint, label = if (opened) "Hide file details" else "Show file details")
                }
            }
        }
        if (opened) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            val (video, sound, rest) = fileParts(f)
            if (video.isNotEmpty() || sound.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                Part("VIDEO", video, Ion.filmOutline, tint); Part("AUDIO", sound, Ion.volumeMediumOutline, tint)
            }
            if (rest.isNotEmpty()) Column(Modifier.padding(top = 8.dp)) { rest.forEach { (a, b) -> IconFact(a, b, tint) } }
            Focusable(Modifier.fillMaxWidth().padding(top = 12.dp), zoom = 1f, shape = RoundedCornerShape(10.dp), onClick = onDelete) {
                Row(Modifier.fillMaxWidth().background(C.danger).padding(vertical = 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Ion.trash, 16.dp, Color.White); Text("Delete File", color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
@Composable
private fun RowScope.Part(name: String, all: List<Pair<String, String>>, icon: String, tint: Color) = Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
    SmallHead(name)
    all.forEach { (a, b) ->
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, 11.dp, tint)
            Text(a, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
            Text(b, color = C.text, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

// ---- What the critics say ----
class Review(val from: String, val score: String, val color: Color, val url: String?, val icon: String? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewCard(app: AppState, all: List<Review>) {
    val ctx = LocalContext.current
    CardBlock(CARD) {
        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(18.dp)) {
            all.forEach { r ->
                Focusable(zoom = 1f, shape = RoundedCornerShape(8.dp), enabled = r.url != null, onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url))) }.onFailure { app.say("There’s no browser to open this in.", true) } }) {
                    Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        if (r.icon != null) Icon(r.icon, 16.dp, r.color) else if (r.from == "Rotten Tomatoes") Text("🍅", fontSize = 15.sp, lineHeight = 19.sp)
                        Text(r.score, color = r.color, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text(r.from, color = C.textSecondary, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
                        if (r.url != null) Icon(Ion.openOutline, 12.dp, C.textMuted)
                    }
                }
            }
        }
    }
}
