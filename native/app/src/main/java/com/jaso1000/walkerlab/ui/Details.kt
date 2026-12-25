package com.jaso1000.walkerlab.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Detail
import com.jaso1000.walkerlab.data.Filters
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.J
import com.jaso1000.walkerlab.data.Named
import com.jaso1000.walkerlab.data.Scores
import com.jaso1000.walkerlab.data.at
import com.jaso1000.walkerlab.data.bytes
import com.jaso1000.walkerlab.data.count
import com.jaso1000.walkerlab.data.day
import com.jaso1000.walkerlab.data.dbl
import com.jaso1000.walkerlab.data.int
import com.jaso1000.walkerlab.data.list
import com.jaso1000.walkerlab.data.moment
import com.jaso1000.walkerlab.data.long
import com.jaso1000.walkerlab.data.str
import java.util.Locale

// What a title's page says about it, on Discover and in the library alike.

/** What TMDB knows about a title of the library, once it has answered. */
@Composable
fun aboutTitle(app: AppState, type: String, id: Int): Detail? = produceState(if (id > 0) app.tmdb.peek(type, id) else null, id) {
    if (id > 0 && app.tmdb.ready) runCatching { app.tmdb.detail(type, id, full = true) }.onSuccess { value = it }
}.value

private val CREW = setOf("Director", "Writer", "Screenplay", "Story", "Teleplay", "Creator", "Executive Producer")

fun LazyListScope.castAndCrew(nav: Nav, d: Detail?) {
    val people = ((d?.aggregateCredits ?: d?.credits)?.cast.orEmpty().take(40).map { it to it.part } +
        (d?.credits?.crew.orEmpty() + d?.aggregateCredits?.crew.orEmpty()).mapNotNull { c -> c.allJobs.firstOrNull { it in CREW }?.let { c to it } }).distinctBy { it.first.id }
    if (people.isNotEmpty()) item("people") {
        Box(Modifier.padding(top = 10.dp)) { MediaRow("Cast & Crew", people, { "${it.first.id}" }) { _, (p, part) -> PosterCard(p.name, Img.poster(p.profilePath), part, memoryKey = "person-${p.id}") { nav.go(Screen.Person(p.id)) } } }
    }
}

fun Detail?.streamsOn(region: String) = this?.watchProviders?.results?.get(region)?.let { it.flatrate + it.free + it.ads }?.distinctBy { it.id }.orEmpty()

fun LazyListScope.whereToStream(nav: Nav, d: Detail?, type: String, region: String) {
    val on = d.streamsOn(region)
    if (on.isNotEmpty()) item("providers") {
        MediaRow("Where to stream it", on, { "${it.id}" }) { _, p -> LogoTile(p.name, Img.badge(p.logoPath), false, "provider-${p.id}") { nav.go(Screen.Category("streaming", type, p.name, Filters(providers = listOf(Named(p.id, p.name, image = p.logoPath))))) } }
    }
}

val Detail?.tags get() = this?.keywords?.let { it.keywords + it.results }.orEmpty().take(24).map { it.name }

/** Which language a code stands for, in words. */
fun language(code: String?) = code?.takeIf { it.isNotBlank() }?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH) }

// ---- What the critics say ----
/** Every score there is, each opening its own page. Phones only: a TV has no browser to open one in, and says them at the top. */
fun LazyListScope.reviews(app: AppState, title: String, type: String, tmdb: Int, imdb: String?, s: Scores?, onImdb: Double?, onTmdb: Double?) {
    if (com.jaso1000.walkerlab.BuildConfig.TV) return
    val q = Uri.encode(title)
    val all = listOfNotNull(
        s?.tomatoes?.let { Review("Rotten Tomatoes", it, if ((it.removeSuffix("%").toIntOrNull() ?: 0) >= 60) Color(0xFFFA320A) else C.textSecondary, "https://www.rottentomatoes.com/search?search=$q") },
        (s?.imdb?.toDoubleOrNull() ?: onImdb)?.takeIf { it > 0 }?.let { Review("IMDb", "%.1f".format(it), Color(0xFFF5C518), imdb?.let { i -> "https://www.imdb.com/title/$i/" }, Ion.star) },
        s?.metacritic?.let { Review("Metacritic", it, (it.toIntOrNull() ?: 0).let { n -> if (n >= 61) C.success else if (n >= 40) C.accent else C.danger }, "https://www.metacritic.com/search/$q/") },
        onTmdb?.takeIf { it > 0 }?.let { Review("TMDB", "${Math.round(it * 10)}%", Color(0xFF01B4E4), if (tmdb > 0) "https://www.themoviedb.org/$type/$tmdb" else null, Ion.film) },
    )
    if (all.isNotEmpty()) item("reviews") { ReviewCard(app, all) }
}

// ---- A file ----
// The services give these in bits a second; some older ones in thousands.
private fun videoRate(v: Long?) = v?.takeIf { it > 0 }?.let { "%.1f Mbps".format(Locale.ENGLISH, if (it > 200_000) it / 1e6 else it / 1e3) }
private fun audioRate(v: Long?) = v?.takeIf { it > 0 }?.let { "${Math.round(if (it > 16_000) it / 1e3 else it.toDouble())} Kbps" }

/** Everything known about a file: `short` for a list of them, where the name and size are said already. */
fun fileFacts(f: J, streamed: Boolean = false): List<Pair<String, String>> {
    val m = f.at("mediaInfo")
    fun some(s: String?) = s?.takeIf { it.isNotBlank() && it != "0" }
    return listOf(
        "Quality" to f.at("quality").at("quality").str("name"),
        "Size" to f.long("size")?.let { bytes(it) }?.let { if (streamed) "$it, streamed" else it },
        "Video" to listOfNotNull(some(m.str("resolution")), some(m.str("videoCodec")), some(m.str("videoDynamicRangeType")), m.int("videoBitDepth")?.takeIf { it > 0 }?.let { "$it-bit" }).joinToString(" · "),
        "Video rate" to listOfNotNull(videoRate(m.long("videoBitrate")), m.dbl("videoFps")?.takeIf { it > 0 }?.let { "${"%.3f".format(Locale.ENGLISH, it).trimEnd('0').trimEnd('.')} fps" }).joinToString(" · "),
        "Audio" to listOfNotNull(some(m.str("audioCodec")), some(m.str("audioChannels"))?.let { "$it channels" }, some(m.str("audioBitRate")) ?: audioRate(m.long("audioBitrate")), m.int("audioStreamCount")?.takeIf { it > 1 }?.let { count(it, "track") }).joinToString(" · "),
        "Languages" to (some(m.str("audioLanguages"))?.replace("/", ", ") ?: f.list("languages").mapNotNull { it.str("name") }.joinToString(", ")),
        "Subtitles" to some(m.str("subtitles"))?.replace("/", ", "),
        "Added" to moment(f.str("dateAdded"))?.day(), "Release group" to f.str("releaseGroup"),
        "File" to (f.str("relativePath") ?: f.str("path"))?.substringAfterLast('/')?.substringAfterLast('\\'),
    ).mapNotNull { (a, b) -> b?.takeIf { it.isNotBlank() }?.let { a to it } }
}

/** The same for a phone's file card: the picture, the sound, and the rest. */
fun fileParts(f: J): Triple<List<Pair<String, String>>, List<Pair<String, String>>, List<Pair<String, String>>> {
    val m = f.at("mediaInfo")
    fun some(s: String?) = s?.takeIf { it.isNotBlank() && it != "0" }
    fun of(vararg all: Pair<String, String?>) = all.mapNotNull { (a, b) -> b?.let { a to it } }
    return Triple(
        of("Resolution" to some(m.str("resolution")), "Codec" to some(m.str("videoCodec")), "HDR Type" to some(m.str("videoDynamicRangeType")), "Bit Depth" to m.int("videoBitDepth")?.takeIf { it > 0 }?.toString(), "Bit Rate" to videoRate(m.long("videoBitrate")), "FPS" to m.dbl("videoFps")?.takeIf { it > 0 }?.let { "%.3f".format(Locale.ENGLISH, it).trimEnd('0').trimEnd('.') }),
        of("Channels" to some(m.str("audioChannels")), "Codec" to some(m.str("audioCodec")), "Languages" to (some(m.str("audioLanguages")) ?: some(f.list("languages").mapNotNull { it.str("name") }.joinToString("/"))), "Bit Rate" to (some(m.str("audioBitRate")) ?: audioRate(m.long("audioBitrate"))), "Streams" to m.int("audioStreamCount")?.takeIf { it > 0 }?.toString()),
        of("Subtitles" to some(m.str("subtitles"))?.replace("/", ", "), "Release group" to some(f.str("releaseGroup"))),
    )
}
/** A file's own name, without its folder. */
fun fileName(f: J) = (f.str("relativePath") ?: f.str("path")).orEmpty().substringAfterLast('/').substringAfterLast('\\')

/** "WEBDL-1080p · 2.1 GB". */
fun fileLine(f: J?): String = listOfNotNull(f.at("quality").at("quality").str("name"), f.long("size")?.takeIf { it > 0 }?.let { bytes(it) }).joinToString(" · ")

/** A file's facts in a sheet, with a way to delete it. */
fun Sheets.file(title: String, f: J, onDelete: () -> Unit) = show { close ->
    Menu(title, close) {
        Focusable(zoom = 1f, onClick = close) { Column { fileFacts(f).forEachIndexed { i, (a, b) -> FactRow(a, b, i > 0) } } }
        MenuItem("Delete file", icon = Ion.trashOutline, tint = C.danger, danger = true) { close(); onDelete() }
    }
}

// ---- Looked out for or not ----
/** A small bookmark on a card: filled when it's monitored. */
@Composable
fun MonitorMark(on: Boolean, tint: Color, modifier: Modifier = Modifier) = Box(modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
    Icon(if (on) Ion.bookmark else Ion.bookmarkOutline, 13.dp, if (on) tint else Color.White, label = if (on) "Monitored" else "Not monitored")
}

@Composable
fun IconTap(icon: String, label: String, tint: Color, onClick: () -> Unit) = Focusable(shape = CircleShape, onClick = onClick) { Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(icon, 19.dp, tint, label = label) } }

/** What can be done with several picked at once, along the bottom of the page. */
@Composable
fun PickBar(many: Int, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit) = Row(
    modifier.padding(start = 16.dp, end = 16.dp, bottom = LocalClearance.current + 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surfaceAlt).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text("$many selected", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
    actions()
}
