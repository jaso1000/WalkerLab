@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.Standing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/**
 * The card a screen last had focus on, kept while you visit another page so the remote comes back to
 * it. Each back-stack entry has its own (see Root).
 */
class FocusMemory(key: String? = null) {
    var key by mutableStateOf(key)
    /** The cards on screen by their memoryKey, so a page can put focus on one itself. */
    val cards = HashMap<String, FocusRequester>()
    /** True until focus has been put back once after returning to the screen. */
    var restore = key != null
    /** Set once anything here has had focus, so a first card scrolling back into view doesn't grab it. */
    var settled = false
}
val LocalFocusMemory = compositionLocalOf { FocusMemory() }

@Composable
fun rememberFocusMemory(): FocusMemory {
    val saved = rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { FocusMemory(saved.value) }
    DisposableEffect(Unit) { onDispose { saved.value = memory.key } }
    return memory
}

/**
 * The one focusable/clickable surface everything is built on: works with a remote (white outline and
 * a slight zoom, OK = click, hold OK = long press) and with touch. `memoryKey` lets a screen put
 * focus back here when you return to it; `initial` asks for focus when the screen first opens.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Focusable(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    zoom: Float = 1.06f,
    focusRequester: FocusRequester? = null,
    memoryKey: String? = null,
    initial: Boolean = false,
    enabled: Boolean = true,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val tv = LocalTv.current
    var focused by remember { mutableStateOf(false) }
    val s = animateFloatAsState(if (focused && tv) zoom else 1f, label = "zoom")
    val memory = LocalFocusMemory.current
    val presses = remember { MutableInteractionSource() }
    val own = remember { FocusRequester() }
    val requester = focusRequester ?: own
    if (tv && memoryKey != null) DisposableEffect(memoryKey, requester) {
        memory.cards[memoryKey] = requester
        onDispose { if (memory.cards[memoryKey] === requester) memory.cards.remove(memoryKey) }
    }
    if (tv) LaunchedEffect(Unit) {
        val back = memory.restore && memoryKey != null && memory.key == memoryKey
        if (back || (initial && !memory.restore && !memory.settled)) {
            // The node may need a frame or two to be placed.
            repeat(6) {
                if (runCatching { requester.requestFocus() }.getOrDefault(false)) { memory.restore = false; memory.settled = true; return@LaunchedEffect }
                delay(30)
            }
        }
    }
    Box(
        modifier
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    memory.settled = true
                    if (memoryKey != null) memory.key = memoryKey
                    onFocus()
                }
            }
            // The part that takes focus stays its real size and only what's drawn inside it grows. Lists scroll
            // to fit whatever has focus, so growing that too made them jump on every press.
            .combinedClickable(presses, null, enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .graphicsLayer { scaleX = s.value; scaleY = s.value }
            .clip(shape)
            .indication(presses, LocalIndication.current)
            .then(if (focused && tv) Modifier.border(FOCUS_LINE, Color.White, shape) else Modifier),
        contentAlignment = Alignment.TopStart,
    ) { content(focused && tv) }
}

/** A row's title, with "See all" on phones when there's more (TV ends the row with a See all tile). */
@Composable
fun RowTitle(text: String, count: Int? = null, seeAll: String? = null, onSeeAll: (() -> Unit)? = null) {
    val tv = LocalTv.current
    val line: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = side(), vertical = 4.dp).padding(bottom = if (tv) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = C.text, fontSize = if (tv) 20.sp else 18.sp, fontWeight = if (tv) FontWeight.Bold else FontWeight.ExtraBold)
            if (count != null) Text("$count", color = C.textMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
            Spacer(Modifier.weight(1f))
            if (onSeeAll != null && !tv) {
                Text(seeAll ?: "See All", color = LocalTint.current, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Icon(Ion.chevronForward, 14.dp, LocalTint.current)
            }
        }
    }
    if (onSeeAll != null && !tv) Focusable(zoom = 1f, onClick = onSeeAll) { line() } else line()
}

/**
 * A titled horizontal row. Lazy, so only the cards on screen exist. On TV it remembers which card you
 * were on, so moving down and up again doesn't lose your place.
 */
@Composable
fun <T : Any> MediaRow(
    title: String?,
    items: List<T>,
    key: (T) -> String,
    count: Int? = null,
    seeAll: String? = null,
    onSeeAll: (() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    end: (@Composable () -> Unit)? = null,
    card: @Composable (Int, T) -> Unit,
) {
    if (items.isEmpty() && end == null) return
    val tv = LocalTv.current
    // A new first card (the next episode, say) shows at once, instead of slipping in off to the left.
    val first = items.firstOrNull()?.let(key)
    val shown = remember { arrayOf(first) }
    if (shown[0] != first) {
        shown[0] = first
        if (state.firstVisibleItemIndex == 0) state.requestScrollToItem(0)
    }
    Column(Modifier.padding(bottom = if (LocalShortNames.current) 6.dp else if (tv) 12.dp else 16.dp)) {
        if (title != null) RowTitle(title, count, seeAll, onSeeAll)
        // A card with a longer name coming along mustn't push the rows below down, or let them back up.
        var tallest by remember { mutableIntStateOf(0) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides if (tv) rememberSnap(SIDE_TV) else LocalBringIntoViewSpec.current) { LazyRow(
            Modifier.focusRestorer().focusGroup().then(if (tv) Modifier.onSizeChanged { if (it.height > tallest) tallest = it.height }.heightIn(min = with(LocalDensity.current) { tallest.toDp() }) else Modifier),
            state = state,
            contentPadding = PaddingValues(horizontal = side(), vertical = if (tv) 8.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (tv) 18.dp else 12.dp),
        ) {
            itemsIndexed(items, key = { _, it -> key(it) }) { i, it -> card(i, it) }
            if (end != null) item(key = "end") { end() }
            else if (tv && onSeeAll != null) item(key = "end") { SeeAllTile("see-all-$title", onSeeAll) }
        } }
    }
}

/** How thick the white outline is around whatever the remote is on. */
val FOCUS_LINE = 2.dp

fun posterWidth(tv: Boolean): Dp = if (tv) 116.dp else 110.dp

@Composable
fun SeeAllTile(memoryKey: String, onClick: () -> Unit) {
    val w = posterWidth(LocalTv.current)
    Focusable(Modifier.width(w).aspectRatio(2f / 3f), memoryKey = memoryKey, onClick = onClick) {
        Column(Modifier.fillMaxSize().background(C.green.copy(alpha = 0.15f)), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(Ion.chevronForwardCircleOutline, 40.dp, C.green)
            Text("See all", color = C.green, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The colour of a page's own links and highlights: its section's. */
val LocalTint = staticCompositionLocalOf { C.brand }

/** One line under each poster: TV's Home, where the top of the page spells out the highlighted one. */
val LocalShortNames = staticCompositionLocalOf { false }

/** TV: a list fades out at an edge it carries on past, instead of slicing through whatever is there. */
@Composable
fun Modifier.fadeEdges(state: ScrollableState, top: Boolean = true): Modifier {
    if (!LocalTv.current) return this
    return drawWithContent {
        drawContent()
        val h = 28.dp.toPx()
        if (state.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, C.background), size.height - h, size.height), Offset(0f, size.height - h), Size(size.width, h))
        if (top && state.canScrollBackward) drawRect(Brush.verticalGradient(listOf(C.background, Color.Transparent), 0f, h / 2), size = Size(size.width, h / 2))
    }
}

/** The round mark in a poster's corner: how it stands in the library, or that it's picked. */
enum class Mark(val icon: String, val color: Color) {
    Have(Ion.checkmark, C.success), Waiting(Ion.time, C.accent), Streaming(Ion.cloud, C.info), Deleted(Ion.trash, C.danger), Picked(Ion.checkmark, C.brand)
}
fun Standing?.mark(): Mark? = when (this) { Standing.Have -> Mark.Have; Standing.Waiting -> Mark.Waiting; Standing.Streaming -> Mark.Streaming; Standing.Deleted -> Mark.Deleted; null -> null }

/** Phones: a card's title works like its picture. (On TV only the picture takes focus.) */
@Composable
fun Modifier.wholeCard(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier {
    if (LocalTv.current) return this
    val tap by rememberUpdatedState(onClick)
    val hold by rememberUpdatedState(onLongClick)
    return pointerInput(Unit) { detectTapGestures(onLongPress = { hold?.invoke() }) { tap() } }
}

@Composable
fun PosterCard(
    title: String,
    poster: String?,
    subtitle: String? = null,
    rating: Double? = null,
    progress: Float? = null,
    /** Dimmed with a big tick. */
    done: Boolean = false,
    mark: Mark? = null,
    note: String? = null,
    /** A number in the corner. */
    left: Int? = null,
    width: Dp = posterWidth(LocalTv.current),
    memoryKey: String? = null,
    initial: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val tv = LocalTv.current
    val short = LocalShortNames.current
    Column(Modifier.width(width).wholeCard(onClick, onLongClick)) {
        Focusable(Modifier.fillMaxWidth().aspectRatio(2f / 3f), focusRequester = focusRequester, memoryKey = memoryKey, initial = initial, onFocus = onFocus, onLongClick = onLongClick, onClick = onClick) { focused ->
            Box(Modifier.fillMaxSize().background(C.surfaceAlt)) {
                if (poster != null) AsyncImage(poster, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(title, color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(8.dp), maxLines = 4)
                if (done && !tv) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(C.success), contentAlignment = Alignment.Center) { Icon(Ion.checkmark, 26.dp, C.background) }
                } else (if (done) Mark.Have else mark)?.let { RoundMark(it, Modifier.align(Alignment.TopEnd).padding(7.dp)) }
                if (left != null && left > 0 && !done) Text(
                    "$left", color = Color.White, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(bottomStart = 8.dp)).background(C.background.copy(alpha = 0.82f)).widthIn(min = 26.dp).padding(horizontal = 7.dp, vertical = 4.dp),
                )
                if (progress != null && progress > 0f && !done) CardProgress(progress, focused)
            }
        }
        Text(title, color = C.text, fontSize = if (tv) 14.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (tv) 8.dp else 6.dp), lineHeight = if (tv) 17.sp else 18.sp)
        if (subtitle != null) Text(subtitle, color = if (tv) C.textSecondary else C.textMuted, fontSize = if (tv) 13.sp else 11.sp, lineHeight = if (tv) 16.sp else TextUnit.Unspecified, maxLines = if (tv && !short) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (tv) 0.dp else 2.dp))
        else if (rating != null && rating > 0) Row(Modifier.padding(top = if (tv) 0.dp else 2.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            Icon(Ion.star, 11.dp, C.green)
            Text("%.1f".format(rating), color = C.textSecondary, fontSize = if (tv) 13.sp else 11.sp, lineHeight = if (tv) 16.sp else TextUnit.Unspecified)
        }
        if (note != null) Text(note, color = C.brand, fontSize = if (tv) 12.sp else 11.sp, lineHeight = if (tv) 15.sp else TextUnit.Unspecified, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (tv) 0.dp else 1.dp))
    }
}

@Composable
fun RoundMark(m: Mark, modifier: Modifier = Modifier) {
    Box(modifier.size(24.dp).clip(CircleShape).background(m.color), contentAlignment = Alignment.Center) { Icon(m.icon, 14.dp, C.background) }
}

@Composable
fun ProgressLine(value: Float, modifier: Modifier = Modifier, color: Color = C.brand) {
    Box(modifier.fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.55f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0.03f, 1f)).background(color))
    }
}

/** How far through, along the bottom of a card. On the highlighted one (TV) it moves in, clear of the white outline. */
@Composable
fun BoxScope.CardProgress(value: Float, focused: Boolean) =
    ProgressLine(value, Modifier.align(Alignment.BottomStart).then(if (focused) Modifier.padding(horizontal = 9.dp, vertical = 9.dp).clip(CircleShape) else Modifier))

/** A streaming service, studio or (with `icon`) genre. Studio logos are often black ink, so they're recoloured white to show on the dark tile. */
@Composable
fun LogoTile(name: String, image: String?, studio: Boolean, memoryKey: String? = null, icon: String? = null, onClick: () -> Unit) {
    val tv = LocalTv.current
    val size = if (tv) 112.dp else 92.dp
    Column(Modifier.width(size).wholeCard(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Focusable(Modifier.size(size), shape = RoundedCornerShape(if (tv) 18.dp else 16.dp), memoryKey = memoryKey, onClick = onClick) {
            Box(Modifier.fillMaxSize().background(C.surfaceAlt).padding(if (tv) 16.dp else 12.dp), contentAlignment = Alignment.Center) {
                if (image != null) AsyncImage(image, name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, colorFilter = if (studio) androidx.compose.ui.graphics.ColorFilter.tint(C.text) else null)
                else if (icon != null) Icon(icon, if (tv) 46.dp else 38.dp, LocalTint.current, label = name)
                else Icon(Ion.businessOutline, 32.dp, C.textMuted)
            }
        }
        Text(name, color = C.text, fontSize = if (tv) 13.sp else 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp, modifier = Modifier.padding(top = if (tv) 8.dp else 6.dp))
    }
}

/** An action button: icon and label on a tile, filled with the brand colour when it's the main one. */
@Composable
fun ActionButton(
    label: String,
    icon: String? = null,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    /** What the main one is filled with. */
    fill: Color = LocalTint.current,
    iconTint: Color? = null,
    danger: Boolean = false,
    busy: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    memoryKey: String? = null,
    initial: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val tv = LocalTv.current
    val fg = if (danger) C.danger else if (primary) onTint(fill) else Color.White
    Focusable(modifier, focusRequester = focusRequester, memoryKey = memoryKey, initial = initial, zoom = 1.05f, shape = RoundedCornerShape(if (primary && !tv) 12.dp else 10.dp), onLongClick = onLongClick, enabled = enabled && !busy, onClick = onClick) {
        Row(
            Modifier.then(if (modifier !== Modifier) Modifier.fillMaxWidth() else Modifier).background(if (primary) fill.copy(alpha = if (enabled) 1f else 0.4f) else if (tv) C.surfaceAlt else C.surface)
                .padding(horizontal = 14.dp, vertical = if (tv) 8.dp else if (primary) 14.dp else 11.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(if (tv) 16.dp else 18.dp), color = fg, strokeWidth = 2.dp)
            else if (icon != null) Icon(icon, if (tv) 16.dp else if (primary) 20.dp else 18.dp, iconTint ?: if (primary || danger) fg else if (tv) LocalTint.current else fg)
            Text(label, color = fg, fontSize = if (tv) 14.sp else if (primary) 16.sp else 13.sp, fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A text field. With a remote it only opens the keyboard on OK, and Up/Down always leave it - a plain
 * text field would trap the D-pad.
 */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    icon: String? = null,
    label: String? = null,
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    background: Color = C.surfaceAlt,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onSubmit: () -> Unit = {},
) {
    val tv = LocalTv.current
    val focusManager = LocalFocusManager.current
    val ime = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        if (label != null) Text(label, color = C.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
        val shape = RoundedCornerShape(10.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(background).border(if (tv) FOCUS_LINE else 1.dp, if (focused) if (tv) Color.White else C.brand else Color.Transparent, shape).padding(horizontal = 14.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, 18.dp, C.textSecondary)
            Box(Modifier.weight(1f).heightIn(min = 46.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = C.textMuted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value, onChange,
                    Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { e ->
                            if (!tv || e.type != KeyEventType.KeyDown) false
                            else when (e.key) {
                                Key.DirectionDown -> { focusManager.moveFocus(FocusDirection.Down); true }
                                Key.DirectionUp -> { focusManager.moveFocus(FocusDirection.Up); true }
                                Key.DirectionCenter -> { ime?.show(); true }
                                else -> false
                            }
                        },
                    textStyle = TextStyle(color = C.text, fontSize = 16.sp),
                    singleLine = true,
                    cursorBrush = SolidColor(C.brand),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard, imeAction = imeAction, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onAny = { ime?.hide(); onSubmit(); if (imeAction == ImeAction.Next) focusManager.moveFocus(FocusDirection.Down) }),
                )
            }
            if (value.isNotEmpty() && !secret && !tv) Focusable(zoom = 1f, shape = CircleShape, onClick = { onChange("") }) { Icon(Ion.closeCircle, 18.dp, C.textMuted, label = "Clear") }
        }
    }
}

/** A settings-style card: a rounded block of rows with hairlines between them. */
@Composable
fun CardBlock(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface), content = content)
}

@Composable
fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.border))

/** One line in a list: optional icon, label, detail under it, and a value or switch on the right. */
@Composable
fun ListRow(
    label: String,
    detail: String? = null,
    value: String? = null,
    icon: String? = null,
    tint: Color = C.textSecondary,
    labelColor: Color = C.text,
    chevron: Boolean = false,
    selected: Boolean = false,
    toggle: Boolean? = null,
    divider: Boolean = true,
    memoryKey: String? = "row-$label",
    initial: Boolean = false,
    onClick: () -> Unit,
) {
    val tv = LocalTv.current
    if (divider) Hairline()
    Focusable(Modifier.fillMaxWidth(), zoom = 1f, shape = RoundedCornerShape(if (tv) 12.dp else 0.dp), memoryKey = memoryKey, initial = initial, onClick = onClick) { focused ->
        Row(Modifier.fillMaxWidth().background(if (focused) C.surfaceAlt else Color.Transparent).padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (icon != null) Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(icon, 18.dp, tint) }
            Column(Modifier.weight(1f)) {
                Text(label, color = if (selected) C.brand else labelColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (detail != null) Text(detail, color = C.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
            if (value != null) Text(value, color = C.textSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            if (selected) Icon(Ion.checkmark, 18.dp, C.brand)
            if (toggle != null) Switch(
                toggle, null, Modifier.height(24.dp).graphicsLayer { scaleX = 0.85f; scaleY = 0.85f },
                colors = SwitchDefaults.colors(checkedThumbColor = C.brand, checkedTrackColor = C.brand.copy(alpha = 0.33f), uncheckedThumbColor = C.textMuted, uncheckedTrackColor = C.surfaceAlt, uncheckedBorderColor = Color.Transparent, checkedBorderColor = Color.Transparent),
            )
            if (chevron) Icon(Ion.chevronForward, 16.dp, C.textSecondary)
        }
    }
}

/** Section tabs: plain words with a line under the one you're on. */
@Composable
fun Tabs(tabs: List<Pair<String, String>>, active: String, tint: Color = C.brand, onPick: (String) -> Unit) {
    val tv = LocalTv.current
    val memory = LocalFocusMemory.current
    val chosen = remember { FocusRequester() }
    // A page with nothing on it to go to: the remote starts on its tabs instead of staying in the side bar.
    if (tv) LaunchedEffect(Unit) { delay(1500); if (!memory.settled && !memory.restore) runCatching { chosen.requestFocus() } }
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    // Phones: the one you're on is never left off the edge.
    if (!tv) LaunchedEffect(active) { tabs.indexOfFirst { it.first == active }.takeIf { it >= 0 }?.let { row.animateScrollToItem((it - 1).coerceAtLeast(0)) } }
    LazyRow(Modifier.focusRestorer(chosen).focusGroup(), row, contentPadding = PaddingValues(horizontal = side() - 6.dp, vertical = if (tv) 8.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(if (tv) 10.dp else 2.dp)) {
        itemsIndexed(tabs, key = { _, t -> t.first }) { _, (id, label) ->
            val on = id == active
            Focusable(shape = RoundedCornerShape(8.dp), zoom = 1.04f, focusRequester = if (on) chosen else null, memoryKey = "tab-$id", onClick = { onPick(id) }) {
                Column(Modifier.width(IntrinsicSize.Max).padding(horizontal = if (tv) 10.dp else 8.dp, vertical = 7.dp)) {
                    Text(label, color = if (on) C.text else C.textSecondary, fontSize = if (tv) 15.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (on) tint else Color.Transparent))
                }
            }
        }
    }
}

/** A page with a back arrow and title (phones) or just the title (TV: Back is on the remote). */
@Composable
fun Page(title: String, onBack: (() -> Unit)?, icon: String? = null, tint: Color = C.text, trailing: @Composable RowScope.() -> Unit = {}, middle: Boolean = onBack != null && icon == null, close: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val tv = LocalTv.current
    Column(Modifier.fillMaxSize().background(C.background).statusBarsPadding()) {
        if (!tv && middle && !close) Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp)) {
            Text(title, color = C.text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(horizontal = 52.dp))
            Focusable(Modifier.align(Alignment.CenterStart), shape = CircleShape, onClick = { onBack?.invoke() }) { Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(Ion.arrowBack, 24.dp, C.text, label = "Back") } }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = trailing)
        } else Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (tv) SIDE_TV else if (onBack != null) 6.dp else 16.dp, end = if (tv) 130.dp else 10.dp, top = if (tv) 14.dp else 0.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (onBack != null && !tv) Focusable(shape = CircleShape, onClick = onBack) { Box(if (close) Modifier.padding(4.dp).size(38.dp).background(C.surface, CircleShape) else Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(if (close) Ion.close else Ion.arrowBack, if (close) 20.dp else 24.dp, C.text, label = if (close) "Close" else "Back") } }
            if (icon != null) Icon(icon, 20.dp, tint)
            Text(title, color = C.text, fontSize = if (tv) 24.sp else 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            trailing()
        }
        content()
    }
}

@Composable
fun GroupLabel(text: String) = if (!LocalTv.current) SmallHead(text, Modifier.padding(top = 8.dp)) else Text(text, color = C.brand, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.padding(top = 8.dp))

@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally, content)
}

@Composable
fun Loading() = Centered { CircularProgressIndicator(color = C.brand) }

/** Something went wrong, with a way to try again. */
@Composable
fun Problem(message: String, retry: (() -> Unit)? = null) = Centered {
    Text(message, color = C.textSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
    if (retry != null) ActionButton("Try again", Ion.refresh, initial = true, onClick = retry)
}
