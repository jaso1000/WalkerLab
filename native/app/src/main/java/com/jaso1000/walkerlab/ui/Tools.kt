package com.jaso1000.walkerlab.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A toolbar button: squared-off tile, or just words when `plain`. */
@Composable
fun ToolButton(label: String, icon: String, on: Boolean, plain: Boolean = false, onClick: () -> Unit) {
    Focusable(shape = RoundedCornerShape(6.dp), zoom = 1.04f, memoryKey = "tool-$icon", onClick = onClick) {
        Row(Modifier.background(if (on) LocalTint.current else if (plain) Color.Transparent else C.surfaceAlt).padding(horizontal = 11.dp, vertical = 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(icon, 16.dp, if (on) onTint() else C.textSecondary)
            Text(label, color = if (on) onTint() else C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** One option in a filter sheet. */
@Composable
fun Choice(label: String, on: Boolean, close: Boolean = false, onClick: () -> Unit) {
    Focusable(shape = RoundedCornerShape(6.dp), zoom = 1.04f, onClick = onClick) {
        Row(Modifier.background(if (on) LocalTint.current else C.surfaceAlt).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Text(label, color = if (on) onTint() else C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (close) Icon(Ion.close, 13.dp, onTint())
        }
    }
}

@Composable
fun ChoiceGroup(label: String, content: @Composable FlowRowScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp)) {
        Text(label, color = C.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun SheetHead(title: String, canReset: Boolean, reset: String = "Reset", onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        if (canReset) Focusable(zoom = 1.04f, shape = RoundedCornerShape(6.dp), onClick = onReset) { Text(reset, color = LocalTint.current, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(6.dp)) }
    }
}

/** Back with something in the search box clears it, instead of leaving the page or the app. */
@Composable
fun BackClearsSearch(query: String, clear: () -> Unit) {
    val focus = LocalFocusManager.current
    val tv = LocalTv.current
    BackHandler(enabled = query.isNotEmpty()) { clear(); if (!tv) focus.clearFocus() }
}

val GENRE_ICONS = mapOf(
    "Action" to Ion.flash,
    "Adventure" to Ion.compass,
    "Animation" to Ion.colorPalette,
    "Comedy" to Ion.happy,
    "Crime" to Ion.fingerPrint,
    "Documentary" to Ion.earth,
    "Drama" to Ion.chatbubbles,
    "Family" to Ion.people,
    "Fantasy" to Ion.sparkles,
    "History" to Ion.hourglass,
    "Horror" to Ion.skull,
    "Kids" to Ion.balloon,
    "Music" to Ion.musicalNotes,
    "Mystery" to Ion.search,
    "Reality" to Ion.videocam,
    "Romance" to Ion.heart,
    "Sci-Fi" to Ion.planet,
    "Thriller" to Ion.eye,
    "War" to Ion.shield,
    "Western" to Ion.sunny,
)

/** Words on the page's own colour: dark on the bright ones, or they can't be read. */
@Composable
fun onTint(c: Color = LocalTint.current): Color = if (c.luminance() > 0.3f) C.background else Color.White
