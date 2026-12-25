@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.Music
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Img
import com.jaso1000.walkerlab.data.TmdbItem
import kotlinx.coroutines.delay

/** A microphone button using the device's own speech recognition. */
@Composable
fun VoiceButton(auto: Boolean = false, onText: (String) -> Unit) {
    val ctx = LocalContext.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onText)
    }
    val listen = {
        runCatching {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Search WalkerLab"))
        }.onFailure { Toast.makeText(ctx, "Voice search isn’t available on this device", Toast.LENGTH_SHORT).show() }
        Unit
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    if (auto) LaunchedEffect(Unit) { if (!asked) { asked = true; listen() } }
    Focusable(shape = RoundedCornerShape(10.dp), memoryKey = "mic", initial = auto, onClick = listen) {
        Box(Modifier.size(46.dp).background(C.surfaceAlt), contentAlignment = Alignment.Center) { Icon(Ion.mic, 20.dp, C.text, label = "Voice search") }
    }
}

private class Found(val query: String, val music: Boolean, val items: List<TmdbItem>, val artists: List<String>, val error: String?)
private fun kindYear(t: TmdbItem) = listOfNotNull(if (t.typeOr("movie") == "tv") "TV" else "Movie", t.date?.take(4)?.ifEmpty { null }).joinToString(" · ")

/** Movies and shows on TMDB, or artists on Last.fm. Searches a moment after typing stops. */
@Composable
fun SearchScreen(app: AppState, nav: Nav, s: Screen.Search) {
    val tv = LocalTv.current
    var q by rememberSaveable { mutableStateOf(s.query) }
    var music by rememberSaveable { mutableStateOf(s.music) }
    val field = remember { FocusRequester() }
    val memory = LocalFocusMemory.current
    val found = keep("found") { mutableStateOf<Found?>(null) }
    LaunchedEffect(Unit) { if (!s.voice && s.query.isEmpty() && !memory.restore) { delay(60); runCatching { field.requestFocus() } } }
    LaunchedEffect(Unit) { app.library.loadForDiscover() }
    val want = q.trim()
    LaunchedEffect(want, music) {
        if (want.isEmpty() || found.value?.let { it.query == want && it.music == music && it.error == null } == true) return@LaunchedEffect
        delay(350)
        found.value = try { if (music) Found(want, true, emptyList(), Music(app).search(want), null) else Found(want, false, app.tmdb.search(want).filter { it.posterPath != null }, emptyList(), null) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Found(want, music, emptyList(), emptyList(), e.message ?: "Search failed") }
    }
    Page("Search", { nav.back() }) {
        Row(Modifier.padding(horizontal = side(), vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Field(q, { q = it }, Modifier.weight(1f), if (music) "Search artists" else "Search movies & TV shows", Ion.search, imeAction = ImeAction.Search, focusRequester = field)
            VoiceButton(s.voice) { q = it }
        }
        if (app.svc("lastfm") != null) Tabs(listOf("0" to "Movies & TV", "1" to "Music"), if (music) "1" else "0", LocalTint.current) { music = it == "1" }
        val r = found.value?.takeIf { it.query == want && it.music == music }
        when {
            want.isEmpty() -> Unit
            r == null -> Loading()
            r.items.isEmpty() && r.artists.isEmpty() -> Text(r.error ?: "No results for “$want”.", color = C.textMuted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = side(), vertical = 16.dp))
            else -> BoxWithConstraints {
                val fit = gridFit(maxWidth, tv)
                val list = rememberLazyListState()
                CompositionLocalProvider(LocalBringIntoViewSpec provides if (tv) rememberSnap(16.dp) else LocalBringIntoViewSpec.current) { LazyColumn(Modifier.fadeEdges(list), list, contentPadding = PaddingValues(top = 10.dp, bottom = LocalClearance.current + 40.dp)) {
                    if (r.music) itemsIndexed(r.artists.chunked(fit.columns)) { _, line -> GridLine(line, fit) { a -> ArtistCard(app, nav, a, "found", fit.width) } }
                    else itemsIndexed(r.items.chunked(fit.columns)) { row, line ->
                        GridLine(line, fit) { t -> TitleCard(app, nav, t, t.typeOr("movie"), "found", kindYear(t), initial = s.query.isNotEmpty() && row == 0 && t === line.first(), width = fit.width) }
                    }
                } }
            }
        }
    }
}
