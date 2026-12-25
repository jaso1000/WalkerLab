package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.PRIMARY
import com.jaso1000.walkerlab.data.Setup
import com.jaso1000.walkerlab.data.sectionMeta
import android.os.Build
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.R
import com.jaso1000.walkerlab.data.AppState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Room a page leaves at its bottom so its last row clears the floating bar. */
val LocalClearance = staticCompositionLocalOf { 0.dp }

/** Phone widths get the floating bar; from here up, a sidebar . */
private val SIDEBAR_FROM = 640.dp
private val SIDEBAR_OPEN_FROM = 1024.dp

/**
 * The navigation around every page, on TV a slim rail that opens over
 * the page; on phones a floating bar; on tablets, unfolded phones and wide windows a sidebar. Measured
 * from the window itself, so folding, rotating or resizing switches between them live.
 */
@Composable
fun Chrome(app: AppState, nav: Nav, screen: Screen, content: @Composable () -> Unit) {
    val tv = LocalTv.current
    val bare = screen is Screen.Gallery
    val sections by app.setup.collectAsState()
    if (tv) {
        if (screen is Screen.Section) TvShell(app, nav, sections, content) else Box(Modifier.fillMaxSize().background(C.background)) { content() }
        return
    }
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val sidebar = width >= SIDEBAR_FROM
    val barBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
    val clearance = if (bare) 0.dp else if (sidebar) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp else barBottom + 64.dp + 24.dp
    val layer = rememberGraphicsLayer()
    val blur = !bare && !sidebar && Build.VERSION.SDK_INT >= 31
    var more by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize().background(C.background)) {
        if (sidebar && !bare) {
            var open by remember(width >= SIDEBAR_OPEN_FROM) { mutableStateOf(width >= SIDEBAR_OPEN_FROM) }
            Sidebar(app, nav, sections, open) { open = !open }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            // The page is drawn through a layer only while the bar needs something to blur.
            Box(Modifier.fillMaxSize().then(if (blur) Modifier.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) } else Modifier)) {
                CompositionLocalProvider(LocalClearance provides clearance) { content() }
            }
            if (!sidebar && !bare) FloatingBar(app, nav, sections, if (blur) layer else null, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = barBottom)) { more = true }
        }
    }
    if (more) MoreMenu(app, nav, sections) { more = false }
}

@Composable
private fun FloatingBar(app: AppState, nav: Nav, sections: Setup, behind: GraphicsLayer?, modifier: Modifier, onMore: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    val blurred = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val radius = with(LocalDensity.current) { 18.dp.toPx() }
    Row(
        modifier.widthIn(max = 560.dp).fillMaxWidth().height(64.dp).shadow(8.dp, shape).clip(shape)
            .onGloballyPositioned { at = it.positionInRoot() }
            .drawBehind {
                if (behind == null) drawRect(C.surface.copy(alpha = 0.96f))
                else {
                    drawRect(C.background)
                    blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    blurred.record { translate(-at.x, -at.y) { drawLayer(behind) } }
                    drawLayer(blurred)
                    drawRect(C.surface.copy(alpha = 0.7f))
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sections.visible.take(PRIMARY).forEach { id ->
            val look = sectionMeta(id)
            BarItem(look.icon, if (nav.section == id) look.tint else C.textSecondary, sections.name(id)) { nav.section(id) }
        }
        BarItem(Ion.ellipsisHorizontal, C.textSecondary, "More", onMore)
    }
}

@Composable
private fun RowScope.BarItem(icon: String, tint: Color, label: String, onClick: () -> Unit) {
    Focusable(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(32.dp), zoom = 1f, onClick = onClick) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, 24.dp, tint, label = label) }
    }
}

@Composable
private fun MoreMenu(app: AppState, nav: Nav, sections: Setup, onDismiss: () -> Unit) {
    val sheets = LocalSheets.current
    Menu("More", onDismiss) {
        sections.visible.drop(PRIMARY).forEach { id -> sectionMeta(id).let { MenuItem(sections.name(id), icon = it.icon, tint = it.tint) { onDismiss(); nav.section(id) } } }
        MenuItem("Settings", icon = Ion.settingsOutline) { onDismiss(); nav.section("settings") }
        MenuItem("Switch profile", sections.profile.name, icon = Ion.peopleOutline) { onDismiss(); profileMenu(app, nav, sheets) }
    }
}

/** Tablets and unfolded phones: icons, or icons with names. */
@Composable
private fun Sidebar(app: AppState, nav: Nav, sections: Setup, open: Boolean, onToggle: () -> Unit) {
    val sheets = LocalSheets.current
    val width by animateDpAsState(if (open) 280.dp else 72.dp, label = "sidebar")
    // A phone on its side is too short for the logo and a fixed bottom group: everything goes in one short list.
    val short = LocalConfiguration.current.screenHeightDp < 480
    Column(Modifier.width(width).fillMaxHeight().background(C.surface).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)).padding(horizontal = 10.dp, vertical = if (short) 4.dp else 12.dp)) {
        if (open || !short) Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Brand(open)
            if (open) { Spacer(Modifier.weight(1f)); Focusable(shape = CircleShape, onClick = onToggle) { ExpandDot(Ion.chevronBack) } }
        }
        if (!open) Focusable(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp), shape = CircleShape, onClick = onToggle) { ExpandDot(Ion.chevronForward) }
        val bottom: @Composable () -> Unit = {
            RailItem(Ion.settingsOutline, "Settings", C.textSecondary, nav.section == "settings", open, Modifier) { nav.section("settings") }
            RailItem(Ion.peopleOutline, sections.profile.name, C.textSecondary, false, open, Modifier) { profileMenu(app, nav, sheets) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = if (short) 0.dp else 8.dp), Arrangement.spacedBy(if (short) 0.dp else 6.dp)) {
            sections.visible.forEach { id -> sectionMeta(id).let { RailItem(it.icon, sections.name(id), it.tint, nav.section == id, open, Modifier) { nav.section(id) } } }
            if (short) bottom()
        }
        if (!short) {
            Hairline()
            Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp)) { bottom() }
        }
    }
}

@Composable
private fun ExpandDot(icon: String) = Box(Modifier.size(28.dp).background(C.surfaceAlt), contentAlignment = Alignment.Center) { Icon(icon, 16.dp, C.textSecondary) }

@Composable
fun Brand(words: Boolean) {
    Image(painterResource(R.drawable.walkerlab_icon), "WalkerLab", Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
    if (words) Text(buildAnnotatedString { append("Walker"); withStyle(SpanStyle(color = C.brand)) { append("Lab") } }, color = C.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
}

@Composable
private fun RailItem(icon: String, label: String, tint: Color, on: Boolean, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tv = LocalTv.current
    Focusable(modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), zoom = 1.03f, onClick = onClick) {
        Row(Modifier.fillMaxWidth().background(if (on && (tv || open)) tint.copy(alpha = 0.15f) else Color.Transparent).padding(horizontal = if (tv) 9.dp else 8.dp, vertical = if (tv) 6.dp else 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(if (tv) 32.dp else 36.dp).clip(CircleShape).background(if (on && tv) tint else tint.copy(alpha = if (tv || on || open) 0.15f else 0f)), contentAlignment = Alignment.Center) {
                Icon(icon, 19.dp, if (on && tv) C.background else if (on || tv || open || tint == C.danger) tint else C.textSecondary, label = if (open) null else label)
            }
            if (open) Text(label, color = if (on) C.text else C.textSecondary, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val RAIL = 76.dp
private val RAIL_OPEN = 250.dp

/**
 * TV: the icon rail opens over the page while focus is on it. Going Left into it always lands on the
 * section you're in, and Right goes back to the card you left. Search sits at the top, one press Up
 * from Home, so it's never a long scroll away.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvShell(app: AppState, nav: Nav, sections: Setup, content: @Composable () -> Unit) {
    val sheets = LocalSheets.current
    var open by remember { mutableStateOf(false) }
    val active = remember { FocusRequester() }
    val page = remember { FocusRequester() }
    var clock by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { clock = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)); delay(15_000) } }
    Box(Modifier.fillMaxSize().background(C.background)) {
        Box(Modifier.fillMaxSize().padding(start = RAIL).focusRequester(page).focusRestorer().focusGroup()) { content() }
        Text(clock, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Light, modifier = Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 40.dp))
        val width by animateDpAsState(if (open) RAIL_OPEN else RAIL, label = "rail")
        Column(
            Modifier.width(width).fillMaxHeight()
                .drawBehind { drawRect(if (open) C.surface else C.background); drawRect(C.border, topLeft = Offset(size.width - 1.dp.toPx(), 0f), size = androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height)) }
                .onFocusChanged { open = it.hasFocus }
                .focusProperties { onEnter = { active.requestFocus() } }
                .focusGroup().padding(vertical = 18.dp, horizontal = 10.dp),
        ) {
            Row(Modifier.height(38.dp).padding(horizontal = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Brand(open) }
            Column(Modifier.weight(1f).padding(top = 10.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp), Arrangement.spacedBy(3.dp)) {
                RailItem(Ion.search, "Search", C.brand, false, open, Modifier) { nav.go(Screen.Search()) }
                sections.visible.forEach { id ->
                    val look = sectionMeta(id)
                    val on = nav.section == id
                    RailItem(look.icon, sections.name(id), look.tint, on, open, if (on) Modifier.focusRequester(active) else Modifier) { if (on) page.requestFocus() else nav.section(id) }
                }
            }
            Hairline()
            Column(Modifier.padding(top = 6.dp), Arrangement.spacedBy(3.dp)) {
                RailItem(Ion.settingsOutline, "Settings", C.textSecondary, nav.section == "settings", open, if (nav.section == "settings") Modifier.focusRequester(active) else Modifier) { if (nav.section == "settings") page.requestFocus() else nav.section("settings") }
                RailItem(Ion.peopleOutline, sections.profile.name, C.textSecondary, false, open, Modifier) { profileMenu(app, nav, sheets) }
            }
        }
    }
}

/** Every profile, to swap to another, and the way to the page that manages them. */
fun profileMenu(app: AppState, nav: Nav, sheets: Sheets) {
    val s = app.setup.value
    sheets.menu("Profiles", s.profiles.map { p -> Act(p.name, icon = Ion.personOutline, selected = p.id == s.active) { if (p.id != s.active) app.act { app.switchTo(p.id) } } } +
        Act("Manage profiles", icon = Ion.settingsOutline) { nav.go(Screen.Settings("profiles")) })
}
