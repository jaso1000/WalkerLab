package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer

private val ACCENTS = Regex("\\p{Mn}+")
private val ARTICLE = Regex("^(the|a|an)\\s+")

/** What a title is sorted by: no leading "The", and é counts as e. */
fun sortTitle(t: String) = Normalizer.normalize(t.trim(), Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().replace(ARTICLE, "")

/** The letter a title is filed under; # for numbers and symbols. */
fun titleLetter(t: String): Char = sortTitle(t).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

val LETTERS = listOf('#') + ('A'..'Z')
private const val COLUMNS = 7
private val GAP = 18.dp
private val START = 28.dp
private val STRIP = 56.dp

class WallItem(val id: String, val title: String, val poster: String?, val line: String? = null, val mark: Mark? = null, val sort: String = title, val onHold: (() -> Unit)? = null, val onOpen: () -> Unit)

/**
 * TV Shows, Movies and Music on TV: just a wall of posters, with the alphabet down the right. Moving along the letters scrolls the wall; OK or Left steps onto the first title there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterWall(
    items: List<WallItem>, alphabetical: Boolean, order: Any, initial: Boolean = true, empty: @Composable () -> Unit,
) {
    val list = rememberLazyListState()
    // Another sort or filter starts from the top.
    val shown = remember { arrayOf(order) }
    if (shown[0] != order) { shown[0] = order; list.requestScrollToItem(0) }
    val scope = rememberCoroutineScope()
    val letters = remember(items, alphabetical) { if (alphabetical) items.map { titleLetter(it.sort) } else emptyList() }
    val starts = remember(letters) { letters.withIndex().groupBy({ it.value }, { it.index }).mapValues { it.value.first() } }
    var at by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<Pair<Int, FocusRequester>?>(null) }
    val moving = remember { arrayOfNulls<Job>(1) }
    fun jump(letter: Char, step: Boolean) {
        val i = starts[letter] ?: return
        moving[0]?.cancel()
        moving[0] = scope.launch {
            list.scrollToItem(i / COLUMNS)
            if (!step) return@launch
            val to = FocusRequester()
            target = i to to
            // The card needs a moment to be there.
            repeat(12) { delay(25); if (runCatching { to.requestFocus() }.getOrDefault(false)) return@launch }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (items.isEmpty()) { empty(); return@Column }
        Row(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val fit = GridFit(COLUMNS, (maxWidth - START - 8.dp - GAP * (COLUMNS - 1)) / COLUMNS, GAP)
                CompositionLocalProvider(LocalBringIntoViewSpec provides rememberSnap(12.dp)) {
                    LazyColumn(Modifier.fillMaxSize().fadeEdges(list).focusRestorer().focusGroup(), list, contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp)) {
                        itemsIndexed(items.chunked(COLUMNS), key = { i, _ -> i }) { row, line ->
                            Row(Modifier.padding(start = START, bottom = 12.dp), Arrangement.spacedBy(GAP)) {
                                line.forEachIndexed { n, x ->
                                    val i = row * COLUMNS + n
                                    key(x.id) {
                                        PosterCard(
                                            x.title, x.poster, x.line, mark = x.mark, width = fit.width, memoryKey = "wall-${x.id}",
                                            focusRequester = target?.takeIf { it.first == i }?.second, initial = initial && i == 0,
                                            onFocus = { at = i }, onLongClick = x.onHold,
                                        ) { x.onOpen() }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Kept as an empty margin in other orders, so the posters don't change size.
            if (letters.isEmpty()) Spacer(Modifier.width(STRIP))
            else {
                val here = letters.getOrNull(at) ?: letters.first()
                val current = remember { FocusRequester() }
                Column(
                    Modifier.width(STRIP).fillMaxHeight().padding(start = 10.dp, end = 18.dp, top = 8.dp, bottom = 16.dp)
                        .focusProperties { onEnter = { current.requestFocus() } }.focusGroup(),
                ) {
                    LETTERS.forEach { l ->
                        val has = l in starts
                        Focusable(
                            Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e -> (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft).also { if (it) jump(l, true) } },
                            shape = RoundedCornerShape(4.dp), zoom = 1.15f, focusRequester = if (l == here) current else null, enabled = has,
                            onFocus = { at = starts[l] ?: at; jump(l, false) }, onClick = { jump(l, true) },
                        ) { focused ->
                            Box(Modifier.fillMaxSize().background(if (focused || l == here) LocalTint.current.copy(alpha = if (focused) 1f else 0.35f) else Color.Transparent), contentAlignment = Alignment.Center) {
                                Text("$l", color = if (!has) C.textMuted.copy(alpha = 0.4f) else if (focused || l == here) Color.White else C.textSecondary, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
