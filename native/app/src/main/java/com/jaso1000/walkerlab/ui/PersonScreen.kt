@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.launch

private val KNOWN = listOf("rating" to "Best rated", "popular" to "Most popular", "newest" to "Newest first", "oldest" to "Oldest first", "title" to "A to Z")
private fun arranged(l: List<PersonCredit>, media: String, order: String): List<PersonCredit> {
    val some = l.filter { media == "all" || it.mediaType == media }
    fun out(c: PersonCredit) = (c.releaseDate ?: c.firstAirDate).orEmpty()
    return when (order) {
        "popular" -> some.sortedByDescending { it.popularity ?: 0.0 }
        "newest" -> some.sortedByDescending { out(it) }
        "oldest" -> some.sortedBy { out(it).ifEmpty { "9999" } }
        "title" -> some.sortedBy { sortTitle(it.title ?: it.name ?: "") }
        else -> some
    }
}

@Composable
fun PersonScreen(app: AppState, nav: Nav, id: Int) {
    val tv = LocalTv.current
    var person by keep("person") { mutableStateOf<Person?>(null) }
    var films by keep("films") { mutableStateOf<List<PersonCredit>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var media by rememberSaveable { mutableStateOf("all") }
    var order by rememberSaveable { mutableStateOf("rating") }
    val sheets = LocalSheets.current
    var wholeBio by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        if (person != null && films != null) return@LaunchedEffect
        error = null
        try { person = app.tmdb.person(id); films = app.tmdb.filmography(id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Couldn’t load this person" }
    }
    LaunchedEffect(Unit) { app.library.loadForDiscover() }
    // TV: the name goes beside the photo, so the first row fits on the screen with its captions.
    val frame: @Composable (@Composable () -> Unit) -> Unit = { body -> if (tv) Box(Modifier.fillMaxSize().background(C.background)) { body() } else Page(person?.name ?: "", { nav.back() }, trailing = { person?.let { p -> IconTap(Ion.optionsOutline, "Filters", C.text) { nav.go(Screen.Category("popular", "movie", p.name, Filters(actors = listOf(Named(id, p.name))))) } } }) { body() } }
    frame {
        val p = person
        if (p == null) { if (error != null) Problem(error!!) { attempt++ } else Loading(); return@frame }
        val l = remember(films, media, order) { films?.let { arranged(it, media, order) } }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = gridFit(maxWidth, tv)
            val list = rememberLazyListState()
            CompositionLocalProvider(LocalBringIntoViewSpec provides if (tv) rememberPageSnap(list, 16.dp) else LocalBringIntoViewSpec.current) { LazyColumn(Modifier.fillMaxSize().fadeEdges(list), list, contentPadding = PaddingValues(top = if (tv) 28.dp else 8.dp, bottom = LocalClearance.current + 30.dp)) {
                item(key = "about") { Column {
                    if (!tv) Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 14.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Focusable(Modifier.size(96.dp), shape = CircleShape, enabled = p.profilePath != null, onClick = { nav.go(Screen.Gallery(p.name, "person", id)) }) {
                            Box(Modifier.fillMaxSize().background(C.surfaceAlt), contentAlignment = Alignment.Center) { if (p.profilePath != null) AsyncImage(Img.poster(p.profilePath), p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Ion.personOutline, 38.dp, C.textMuted) }
                        }
                        Text(p.name, color = C.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                        p.department?.let { Text(it, color = C.green, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp)) }
                        p.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                            Focusable(zoom = 1f, shape = RoundedCornerShape(8.dp), onClick = { wholeBio = !wholeBio }) {
                                Text(bio, color = C.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = if (wholeBio) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                            }
                        }
                    }
                    else Row(Modifier.padding(horizontal = side()).padding(bottom = 8.dp), Arrangement.spacedBy(22.dp)) {
                        Focusable(Modifier.width(120.dp).aspectRatio(2f / 3f), memoryKey = "photo", initial = true, enabled = p.profilePath != null, onClick = { nav.go(Screen.Gallery(p.name, "person", id)) }) {
                            AsyncImage(Img.poster(p.profilePath), p.name, Modifier.fillMaxSize().background(C.surfaceAlt), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                            Text(p.name, color = C.text, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            p.department?.let { Text(it, color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                            val bio = p.biography?.takeIf { it.isNotBlank() }
                            if (bio != null) Focusable(zoom = 1f, shape = RoundedCornerShape(8.dp), memoryKey = "bio", onClick = { wholeBio = !wholeBio }) {
                                Text(bio, color = C.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, maxLines = if (wholeBio) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(3.dp))
                            }
                        }
                    }
                } }
                if (l == null) item(key = "wait") { Box(Modifier.fillMaxWidth().height(120.dp)) { Loading() } }
                else {
                    item(key = "known") {
                        Column(Modifier.padding(bottom = 8.dp)) {
                            if (tv) RowTitle("Known for", l.size) else RowTitle("Filmography")
                            Row(Modifier.padding(horizontal = side()), Arrangement.spacedBy(8.dp)) {
                                val next = mapOf("all" to "movie", "movie" to "tv", "tv" to "all")
                                ToolButton(mapOf("all" to "Movies & TV", "movie" to "Movies", "tv" to "TV Shows")[media]!!, if (media == "tv") Ion.tvOutline else Ion.filmOutline, media != "all") { media = next[media]!! }
                                if (tv) ToolButton("Filters", Ion.optionsOutline, false) { nav.go(Screen.Category("popular", "movie", p.name, Filters(actors = listOf(Named(id, p.name))))) }
                                ToolButton(KNOWN.first { it.first == order }.second, Ion.swapVertical, false, plain = true) { sheets.menu("Sort by", KNOWN.map { (k, n) -> Act(n, selected = k == order) { order = k } }) }
                            }
                        }
                    }
                    itemsIndexed(l.chunked(fit.columns), key = { i, _ -> i }) { _, line ->
                        GridLine(line, fit) { c ->
                            val t = TmdbItem(c.id, c.title, c.name, c.mediaType, c.posterPath, voteAverage = c.voteAverage)
                            TitleCard(app, nav, t, c.mediaType, "person", listOfNotNull(c.job ?: c.character?.ifEmpty { null }, (c.releaseDate ?: c.firstAirDate)?.take(4)?.ifEmpty { null }).joinToString(" · ").ifEmpty { null }, width = fit.width)
                        }
                    }
                }
            } }
        }
    }
}

/** Every poster (or photo) of a title or person: swipe, or Left/Right on the remote. */
@Composable
fun GalleryScreen(app: AppState, nav: Nav, s: Screen.Gallery) {
    val tv = LocalTv.current
    var images by keep("images") { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) { if (images == null) images = s.pictures.ifEmpty { runCatching { app.tmdb.posters(s.type, s.id) }.getOrDefault(emptyList()) } }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    BackHandler { nav.back() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val l = images
        if (l == null) Loading()
        else if (l.isEmpty()) Problem(if (s.type == "person") "No photos available." else "No posters available.")
        else {
            val pager = rememberPagerState { l.size }
            val thumbs = rememberLazyListState()
            LaunchedEffect(pager.currentPage) { thumbs.animateScrollToItem((pager.currentPage - 2).coerceAtLeast(0)) }
            if (tv) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Column(
                Modifier.fillMaxSize().systemBarsPadding().focusRequester(focus)
                    .onKeyEvent { e ->
                        val by = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
                        if (e.type == KeyEventType.KeyDown) scope.launch { pager.animateScrollToPage((pager.currentPage + by).coerceIn(0, l.lastIndex)) }
                        true
                    }.focusable(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${pager.currentPage + 1} / ${l.size}", color = C.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { i -> AsyncImage(Img.posterLarge(l[i]), "${s.title} ${i + 1}", Modifier.fillMaxSize().padding(horizontal = 12.dp), contentScale = ContentScale.Fit) }
                LazyRow(state = thumbs, contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(l) { i, path ->
                        AsyncImage(
                            Img.face(path), null, contentScale = ContentScale.Crop, alpha = if (i == pager.currentPage) 1f else 0.45f,
                            modifier = Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(5.dp)).background(C.surfaceAlt)
                                .then(if (tv) Modifier else Modifier.clickable { scope.launch { pager.scrollToPage(i) } }),
                        )
                    }
                }
            }
        }
        if (!tv) Focusable(Modifier.statusBarsPadding().padding(10.dp), shape = CircleShape, onClick = { nav.back() }) { Box(Modifier.size(40.dp).background(C.surface.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) { Icon(Ion.close, 22.dp, C.text, label = "Close") } }
    }
}
