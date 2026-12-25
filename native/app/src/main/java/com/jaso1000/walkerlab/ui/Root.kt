@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jaso1000.walkerlab.ui

import com.jaso1000.walkerlab.data.Kind
import com.jaso1000.walkerlab.data.J
import com.jaso1000.walkerlab.data.Setup
import com.jaso1000.walkerlab.data.sectionMeta
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.jaso1000.walkerlab.data.ApiError
import com.jaso1000.walkerlab.data.AppState
import com.jaso1000.walkerlab.data.Filters
import com.jaso1000.walkerlab.data.Named
import kotlinx.coroutines.launch

/** Where you are in the app. A plain back stack - Back pops it. */
sealed interface Screen {
    /** One of the app's sections, or settings. */
    data class Section(val id: String) : Screen
    /** A title on Discover. */
    data class Title(val type: String, val id: Int) : Screen
    /** A show, movie or artist in the library. */
    data class Item(val kind: Kind, val id: Int, val season: Int? = null) : Screen
    data class Season(val series: Int, val season: Int) : Screen
    data class Album(val artist: Int, val id: Int) : Screen
    /** Looking for something to add to a library. */
    data class Add(val kind: Kind, val term: String = "") : Screen
    /** The choices for adding one title: from Discover (by TMDB number), or as a lookup found it. */
    data class AddTitle(val kind: Kind, val tmdb: Int? = null, val found: J? = null) : Screen
    /** Choosing a release by hand. */
    data class Releases(val kind: Kind, val title: String, val params: Map<String, Int>) : Screen
    /** Putting a finished download where it belongs. */
    data class Import(val kind: Kind, val download: String, val title: String) : Screen
    data class Person(val id: Int) : Screen
    /** A See all page; a streaming service, studio or person narrows it from the start. */
    data class Category(val category: String, val media: String = "all", val title: String? = null, val preset: Filters = Filters()) : Screen
    data class MusicCategory(val tag: String? = null) : Screen
    data class MusicArtist(val name: String) : Screen
    data class Gallery(val title: String, val type: String = "", val id: Int = 0, val pictures: List<String> = emptyList()) : Screen
    data class Search(val query: String = "", val voice: Boolean = false, val music: Boolean = false) : Screen
    data class Settings(val page: String, val arg: String = "") : Screen
    /** Spinning a saved wheel, and making or changing one. */
    data class Wheel(val id: String) : Screen
    data class WheelEdit(val id: String? = null) : Screen
    data class Container(val id: String) : Screen
    data class Stack(val id: Int) : Screen
    data class Viewer(val id: Int, val name: String) : Screen
}

/** A page on the stack. `kept` holds what it has loaded, so coming Back shows it as you left it. */
class Entry(val key: String, val screen: Screen, val kept: HashMap<String, Any> = HashMap())

val LocalKept = staticCompositionLocalOf { HashMap<String, Any>() }

/** Like remember, but survives opening another page on top and coming back. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> keep(key: String, init: () -> T): T {
    val kept = LocalKept.current
    return remember(kept, key) { kept.getOrPut(key, init) as T }
}

class Nav(start: Screen) {
    private var n = 0
    private val sections = HashMap<String, Entry>()
    private fun entry(s: Screen) = if (s is Screen.Section) sections.getOrPut(s.id) { Entry("section-${s.id}", s) } else Entry("${n++}", s)
    /** Another profile: nothing the sections remembered applies any more. */
    fun forgetSections() = sections.clear()
    val stack = mutableStateListOf(entry(start))
    val top get() = stack.last()
    /** The nav section you're in, whatever is open on top of it. */
    val section get() = (stack.lastOrNull { it.screen is Screen.Section }?.screen as? Screen.Section)?.id
    fun go(s: Screen) { stack.add(entry(s)) }
    /** Swaps the page you're on for another (Choose release -> player), so Back skips it. */
    fun swap(s: Screen) { stack[stack.lastIndex] = entry(s) }
    fun replace(s: Screen) { val e = entry(s); stack.clear(); stack.add(e) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    /** Sections are siblings: switching replaces the section instead of stacking them. */
    fun section(id: String) {
        if (section != id || stack.size > 1) replace(Screen.Section(id))
    }
}

/** Where the app opens, and where Back ends up: Discover on a TV, the section chosen in Settings elsewhere. */
fun Setup.home(tv: Boolean): String = visible.let { v -> if (tv && "discover" in v && configs.containsKey("tmdb")) "discover" else startup.takeIf { it in v } ?: v.firstOrNull() ?: "settings" }

@Composable
fun Root(app: AppState) {
    val tv = LocalTv.current
    // Phones: letters and lines as close together as the web has them.
    val type = androidx.compose.material3.Typography().let { t -> if (tv) t else t.copy(bodyLarge = t.bodyLarge.copy(letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified)) }
    MaterialTheme(colorScheme = darkColorScheme(primary = C.brand, background = C.background, surface = C.surface, onSurface = C.text), typography = type) {
        val setup by app.setup.collectAsState()
        val server by app.server.collectAsState()
        // A server's set-up is remembered from last time, so there's only something to wait for on the first go.
        var ready by remember { mutableStateOf(app.server.value == null || app.setup.value.configs.isNotEmpty()) }
        var problem by remember { mutableStateOf<String?>(null) }
        var attempt by remember { mutableIntStateOf(0) }
        val sheets = remember { Sheets() }
        val home = setup.home(tv)
        val nav = remember { Nav(Screen.Section(if (app.setup.value.configs.isEmpty() && app.server.value == null) "settings" else home)) }

        LaunchedEffect(attempt, server?.sessionId) {
            if (server?.sessionId == null) return@LaunchedEffect
            problem = null
            try { app.load(); ready = true }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { if ((e as? ApiError)?.status != 401) { if (ready) app.say(e.message ?: "Can’t reach your WalkerLab server.", true) else problem = e.message ?: "" } }
        }
        // Another profile or server: nothing the pages remembered applies any more.
        val whose = "${server?.url}|${server?.sessionId != null}|${setup.active}"
        val was = remember { arrayOf(whose) }
        LaunchedEffect(whose) {
            if (was[0] == whose) return@LaunchedEffect
            was[0] = whose
            nav.forgetSections()
            nav.replace(nav.stack.first().screen.takeIf { it == Screen.Section("settings") } ?: Screen.Section(app.setup.value.home(tv)))
        }
        val ask by app.open.collectAsState()
        LaunchedEffect(ask) { ask?.let { app.open.value = null; if (!app.signedOut && ready) { if (it is Screen.Section) nav.section(it.id) else if (nav.top.screen != it) nav.go(it) } } }

        // Back from another section goes Home before leaving the app. (Pages add their own, which come first.)
        BackHandler(enabled = nav.stack.size == 1 && nav.section != home) { nav.section(home) }
        BackHandler(enabled = nav.stack.size > 1) { nav.back() }

        val holder = rememberSaveableStateHolder()
        val live = nav.stack.map { it.key }.toSet()
        val known = remember { mutableSetOf<String>() }
        LaunchedEffect(live) {
            (known - live).filterNot { it.startsWith("section-") }.forEach { holder.removeState(it); known.remove(it) }
            known.addAll(live)
        }

        Box(Modifier.fillMaxSize().background(C.background)) {
            CompositionLocalProvider(LocalSheets provides sheets, LocalBringIntoViewSpec provides if (tv) rememberRoomy() else LocalBringIntoViewSpec.current) {
                val down = problem
                if (server != null && server?.sessionId == null) SignInAgain(app)
                else if (down != null && !ready) Centered {
                    Text("Can’t reach your WalkerLab server at ${server?.url}.\n$down", color = C.textSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
                    ActionButton("Try again", Ion.refresh, primary = true, initial = true) { attempt++ }
                    ActionButton("Use without the server") { app.standalone(); problem = null; ready = true }
                }
                else if (!ready) Loading()
                else {
                    val top = nav.top
                    Chrome(app, nav, top.screen) {
                        key(top.key, whose) {
                            holder.SaveableStateProvider(top.key + whose) {
                                CompositionLocalProvider(LocalFocusMemory provides rememberFocusMemory(), LocalKept provides top.kept, LocalTint provides (nav.section?.let { sectionMeta(it).tint.takeIf { _ -> it != "settings" } } ?: C.brand)) { Show(app, nav, top.screen) }
                            }
                        }
                    }
                }
                sheets.Host()
            }
            NoticeHost(app)
        }
    }
}

@Composable
private fun Show(app: AppState, nav: Nav, s: Screen) = when (s) {
    is Screen.Section -> when (s.id) {
        "discover" -> DiscoverScreen(app, nav)
        "tvShows" -> LibraryScreen(app, nav, Kind.TV)
        "movies" -> LibraryScreen(app, nav, Kind.MOVIE)
        "music" -> LibraryScreen(app, nav, Kind.MUSIC)
        "downloads" -> DownloadsScreen(app, nav, "sabnzbd")
        "nzbget" -> DownloadsScreen(app, nav, "nzbget")
        "torrents" -> TorrentsScreen(app, nav, "qbittorrent")
        "transmission" -> TorrentsScreen(app, nav, "transmission")
        "spin" -> SpinScreen(app, nav)
        "requests" -> RequestsScreen(app, nav)
        "stats" -> StatsScreen(app, nav)
        "containers" -> ContainersScreen(app, nav)
        "infinidysk" -> InfiniDyskScreen(app, nav)
        else -> SettingsScreen(app, nav)
    }
    is Screen.Title -> TitleScreen(app, nav, s.type, s.id)
    is Screen.Item -> when (s.kind) { Kind.TV -> SeriesScreen(app, nav, s.id, s.season); Kind.MOVIE -> MovieScreen(app, nav, s.id); Kind.MUSIC -> ArtistScreen(app, nav, s.id) }
    is Screen.Season -> SeasonScreen(app, nav, s.series, s.season)
    is Screen.Album -> AlbumScreen(app, nav, s.artist, s.id)
    is Screen.Add -> AddScreen(app, nav, s)
    is Screen.AddTitle -> AddTitleScreen(app, nav, s)
    is Screen.Releases -> ReleasesScreen(app, nav, s)
    is Screen.Import -> ImportScreen(app, nav, s)
    is Screen.Person -> PersonScreen(app, nav, s.id)
    is Screen.Category -> CategoryScreen(app, nav, s)
    is Screen.MusicCategory -> MusicCategoryScreen(app, nav, s.tag)
    is Screen.MusicArtist -> MusicArtistScreen(app, nav, s.name)
    is Screen.Gallery -> GalleryScreen(app, nav, s)
    is Screen.Search -> SearchScreen(app, nav, s)
    is Screen.Settings -> SettingsPage(app, nav, s.page, s.arg)
    is Screen.Wheel -> WheelScreen(app, nav, s.id)
    is Screen.WheelEdit -> WheelEditScreen(app, nav, s.id)
    is Screen.Container -> ContainerScreen(app, nav, s.id)
    is Screen.Stack -> StackScreen(app, nav, s.id)
    is Screen.Viewer -> ViewerScreen(app, nav, s.id, s.name)
}
