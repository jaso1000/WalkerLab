package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Detail
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.contentRating
import kotlinx.coroutines.delay

/** What the hero shows: a title, and an extra line ("S2 E8 · 22m left"). */
data class HeroTarget(val type: String, val id: Int, val line: String? = null)

/** A title's own logo, or its name in words (`words`) when there is none or it won't load. */
@Composable
fun TitleLogo(path: String?, label: String, modifier: Modifier, alignment: Alignment = Alignment.BottomStart, words: @Composable () -> Unit) {
    var failed by remember(path) { mutableStateOf(false) }
    if (path == null || failed) words()
    else AsyncImage(Img.logo(path), label, modifier, contentScale = ContentScale.Fit, alignment = alignment, onError = { failed = true })
}

/** Pick the English (or textless) logo. */
fun Detail.logo(): String? = images?.logos?.let { l -> (l.firstOrNull { it.lang == "en" } ?: l.firstOrNull { it.lang == null })?.path }

/** Its picture for a wide card: the one with the title on it, else the plain backdrop. */
fun Detail.wide(): String? = images?.backdrops?.firstOrNull { it.lang == "en" }?.path ?: backdropPath

fun minutes(m: Int?): String? = m?.takeIf { it > 0 }?.let { if (it >= 60) "${it / 60}h ${it % 60}m" else "${it}m" }
fun seasonCount(n: Int?): String? = n?.takeIf { it > 0 }?.let { if (it == 1) "1 season" else "$it seasons" }

val HERO_HEIGHT = 194.dp

/** The whole picture at the top right of a TV page, fading into it. Home and title pages share it. */
@Composable
fun BoxWithConstraintsScope.HeroArt(path: String?) = AsyncImage(
    Img.backdrop(path), null,
    Modifier.align(Alignment.TopEnd).width(maxWidth * 0.68f).aspectRatio(16f / 9f).drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to C.background, 0.45f to Color.Transparent))
        drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to C.background))
    },
    contentScale = ContentScale.Crop,
)

/**
 * The big area at the top of TV pages: the focused title's logo and details, with its artwork behind
 * the page's top right. It waits a moment after focus moves (so fast scrolling doesn't fetch every
 * title) and keeps showing the last one meanwhile. Draw it first, with the page's rows over it.
 */
@Composable
fun Hero(app: AppState, target: HeroTarget?) {
    val region by app.region.collectAsState()
    var shown by remember { mutableStateOf<Pair<HeroTarget, Detail>?>(null) }
    LaunchedEffect(target) {
        val t = target ?: return@LaunchedEffect
        if (shown?.first?.let { it.type == t.type && it.id == t.id } != true) delay(250)
        shown = t to (runCatching { app.tmdb.detail(t.type, t.id) }.getOrNull() ?: return@LaunchedEffect)
    }
    val (t, d) = shown ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        HeroArt(d.backdropPath)
        Column(Modifier.width(maxWidth * 0.52f).height(HERO_HEIGHT).padding(start = SIDE_TV, bottom = 8.dp), Arrangement.spacedBy(5.dp, Alignment.Bottom)) {
            TitleLogo(d.logo(), d.label, Modifier.width(300.dp).height(80.dp)) {
                Text(d.label, color = C.text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            t.line?.let { Text(it, color = C.text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val facts = listOfNotNull(
                d.year,
                contentRating(d, region),
                d.voteAverage?.takeIf { it > 0 }?.let { "★ %.1f".format(it) },
                minutes(d.runtime) ?: seasonCount(d.numberOfSeasons),
                d.genres.take(2).joinToString(", ") { it.name }.ifEmpty { null },
            )
            Text(facts.joinToString("  ·  "), color = C.textSecondary, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) // long genres run on over the artwork
            d.overview?.takeIf { it.isNotBlank() }?.let { Text(it, color = C.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
    }
}
