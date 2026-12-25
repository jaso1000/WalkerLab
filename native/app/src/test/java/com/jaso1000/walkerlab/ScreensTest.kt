package com.jaso1000.walkerlab

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.request.allowHardware
import com.jaso1000.walkerlab.data.*
import com.jaso1000.walkerlab.ui.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.spec.SecretKeySpec

/** Opens the app's pages at each size and with the remote, and saves a picture of each. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
abstract class Screens {
    @get:Rule val ui = createEmptyComposeRule()
    protected val home = FakeHome()
    protected var scenario: ActivityScenario<MainActivity>? = null
    protected val app get() = (ApplicationProvider.getApplicationContext<Context>() as WalkerLabApp).state

    /** Pictures are drawn on the spot: the simulator can't decode real ones. */
    private val drawn = coil3.intercept.Interceptor { chain ->
        val url = chain.request.data.toString()
        val f = url.substringAfterLast('/').substringBefore('?')
        val n = Regex("\\d+").find(f)?.value?.toInt() ?: (url.hashCode() and 31)
        val poster = !f.startsWith("b") && !f.startsWith("s"); val logo = f.startsWith("n")
        val w = if (logo) 200 else if (poster) 200 else 480; val h = if (logo) 200 else if (poster) 300 else 270
        val img = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(img)
        fun hue(d: Int, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(((n * 47 + d) % 360).toFloat(), s, v))
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), hue(0, 0.5f, 0.6f), hue(60, 0.6f, 0.22f), Shader.TileMode.CLAMP) })
        c.drawCircle(w * 0.7f, h * 0.35f, h * 0.15f, Paint().apply { color = hue(0, 0.35f, 0.85f); alpha = 140; isAntiAlias = true })
        if (f.startsWith("p")) c.drawText(FakeHome.NAMES[n % FakeHome.NAMES.size], w / 2f, h * 0.8f, Paint().apply { color = -1; textSize = 26f; textAlign = Paint.Align.CENTER; isAntiAlias = true; isFakeBoldText = true })
        coil3.request.SuccessResult(img.asImage(), chain.request, coil3.decode.DataSource.MEMORY)
    }

    @Before fun before() { home.start(); Store.testKey = SecretKeySpec(ByteArray(32) { 7 }, "AES") }
    @After fun after() { scenario?.close(); home.web.shutdown() }

    /** `server` signs in to a made-up WalkerLab server; otherwise every service is set up on the device. */
    protected fun open(qualifiers: String, server: Boolean = false, set: List<String> = SERVICES.map { it.name }) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(!BuildConfig.TV)
        val ctx = ApplicationProvider.getApplicationContext<Context>() as WalkerLabApp
        home.catchAll()
        SingletonImageLoader.setUnsafe(ctx.newImageLoader(ctx).newBuilder().components { add(drawn) }.allowHardware(false).build())
        val store = Store(ctx)
        if (server) store.setSecret("walkerlab_server_session", """{"url":"${home.web.url("/").toString().trimEnd('/')}","username":"sam","sessionId":"abc","imageToken":"pic"}""")
        else {
            set.forEach { store.setSecret("walkerlab_${it}_config", json.encodeToString(ServiceConfig.serializer(), home.config(it))) }
            store["walkerlab_service_enabled"] = """{"infinidysk":true}"""
        }
        store["walkerlab_default_region"] = "US"
        Thread.sleep(200)
        // The app may have read its settings already, before any of that was there.
        WalkerLabApp::class.java.getDeclaredField("state\$delegate").apply { isAccessible = true }.set(ctx, lazyOf(AppState(ctx)))
        ui.mainClock.autoAdvance = false
        scenario = ActivityScenario.launch(MainActivity::class.java)
        settle(2500)
    }
    protected val size get() = if (BuildConfig.TV) TV else PHONE
    protected fun section(id: String) = go(Screen.Section(id))
    protected fun go(s: Screen) { app.open.value = s; settle(2000) }

    /** Spinners never go idle, so time moves by hand while the made-up services answer for real. */
    protected fun settle(ms: Long = 1200) = repeat((ms / 50).toInt()) { Thread.sleep(12); shadowOf(Looper.getMainLooper()).idle(); ui.mainClock.advanceTimeBy(50) }
    protected fun shot(name: String) {
        val views = ui.onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view.rootView }.distinct()
        val bmp = Bitmap.createBitmap(views[0].width, views[0].height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { views.forEach { it.draw(Canvas(bmp)) } }
        File(System.getProperty("shots")!!).apply { mkdirs() }.resolve("${if (BuildConfig.TV) "tv" else "phone"}-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    protected fun found(text: String) = (ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes() + ui.onAllNodesWithContentDescription(text).fetchSemanticsNodes()).isNotEmpty()
    protected fun see(text: String) { repeat(16) { if (!found(text)) settle(400) }; if (!found(text)) { shot("FAILED-" + text.filter { it.isLetterOrDigit() }); error("'$text' isn't on screen") } }
    protected fun tap(text: String) {
        see(text)
        val words = ui.onAllNodesWithText(text)
        // On a TV the side bar can have the same word, and isn't what's meant.
        val at = ui.onAllNodesWithText(text).fetchSemanticsNodes()
        if (BuildConfig.TV && at.size > 1 && at.last().boundsInRoot.left < 300) { words[at.indexOfFirst { it.boundsInRoot.left >= 300 }.coerceAtLeast(0)].performClick(); settle(); return }
        (if (words.fetchSemanticsNodes().isNotEmpty()) words else if (ui.onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty()) ui.onAllNodesWithContentDescription(text) else ui.onAllNodesWithText(text, substring = true)).onLast().performClick()
        settle()
    }
    /** Further down the page than what's drawn yet. */
    protected fun reach(text: String) {
        repeat(16) { if (!found(text)) { if (BuildConfig.TV) key(Key.DirectionDown) else down() } }
        see(text)
    }
    protected fun hold(text: String) { see(text); ui.onAllNodesWithText(text, substring = true).onFirst().performTouchInput { longClick() }; settle() }
    protected fun down(times: Int = 1) = repeat(times) { ui.onAllNodes(isRoot())[0].performTouchInput { swipeUp(height * 0.75f, height * 0.3f, 300) }; settle(600) }
    protected fun back() { scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle() }
    protected fun key(k: Key, times: Int = 1) = repeat(times) { ui.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(k) }; settle(250) }
    protected fun asked(what: String) { repeat(10) { if (home.asked.none { it == what }) settle(300) }; check(home.asked.any { it == what }) { "never asked $what; last: ${home.asked.toList().takeLast(8)}" } }
    protected fun focusedOn(text: String) { ui.onNode(isFocused()).assert(hasAnyDescendant(hasContentDescription(text)) or hasContentDescription(text) or hasText(text) or hasAnyDescendant(hasText(text))) }

    protected companion object {
        const val PHONE = "w360dp-h780dp-port-xhdpi"
        const val FOLD = "w700dp-h840dp-port-xhdpi"
        const val TV = "w960dp-h540dp-land-television-xhdpi"
    }
}

/** What both the phone and the TV have: every page opens with something on it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PagesTest : Screens() {
    @Test fun library() {
        open(size)
        section("tvShows"); see("Amber Skies"); shot("shows")
        section("movies"); see("Alder Road"); shot("movies")
        section("music"); see("Alder Road"); shot("music")
    }
    @Test fun libraryTabs() {
        open(size); section("tvShows")
        tap("Upcoming"); see("Tomorrow"); shot("upcoming"); tap("Activity"); see("importPending".let { "Import pending" }); shot("activity")
        tap("History"); see("Imported"); shot("history"); if (!BuildConfig.TV) { ui.onAllNodesWithText("Activity").onFirst().performTouchInput { swipeLeft(startX = right, endX = -600f, durationMillis = 200) }; settle(600) }; tap("Server"); see("4.0.10"); see(if (BuildConfig.TV) "Sonarr settings" else "Sonarr Settings"); shot("server")
    }
    @Test fun show() { open(size); go(Screen.Item(Kind.TV, 5)); see("Cold Signal"); see("Monitored"); settle(); shot("show"); tap("More"); see("Remove from library"); shot("show-more") }
    @Test fun movie() { open(size); go(Screen.Item(Kind.MOVIE, 6)); see("Copper Lane"); see("Downloaded"); shot("movie"); if (!BuildConfig.TV) tap("Show file details"); reach("1920x1080"); reach("8.2 Mbps"); shot("movie-file"); if (BuildConfig.TV) reach("Actor 1"); reach("Streamer"); reach("friendship"); shot("movie-details"); if (!BuildConfig.TV) { reach("Actor 1"); shot("movie-cast") }; go(Screen.Item(Kind.MOVIE, 5)); tap("Search"); see("Interactive search"); tap("Interactive search"); see("GROUP1"); shot("releases") }
    @Test fun artist() { open(size); go(Screen.Item(Kind.MUSIC, 5)); see("Harbour Songs"); shot("artist"); go(Screen.Album(5, 1)); see("The Keeper"); shot("album")
        if (BuildConfig.TV) { tap("Select"); tap("(part 1)") } else tap("Pick The Keeper (part 1)"); see(if (BuildConfig.TV) "Delete 1 track" else "1 selected"); shot("album-picked"); tap(if (BuildConfig.TV) "Delete 1 track" else "Delete the picked files"); tap("Delete"); asked("lidarr DELETE /api/v1/trackfile/bulk")
    }
    /** A movie that isn't out to keep says so, with the date it will be. */
    @Test fun inTheatres() { open(size); go(Screen.Item(Kind.MOVIE, 4)); see("Only in theaters"); see("Digital from"); shot("movie-theaters") }
    @Test fun recent() {
        open(size); go(Screen.Category("recent", "movie")); see("All releases"); tap("All releases"); tap("In Theaters"); tap("Done"); see("Digital & Disc"); shot("recent")
        home.asked.clear(); settle(1500)
    }
    @Test fun discover() { open(size); section("discover"); see("Trending"); shot("discover"); go(Screen.Title("movie", 1007)); see("Distant Shores"); shot("title"); reach("Actor 1"); shot("title-cast"); reach("More Like This"); shot("title-more") }
    @Test fun adding() {
        open(size); go(Screen.Add(Kind.TV, "brand")); see("Brand New Thing"); shot("add"); tap("Brand New Thing"); see("Add to Sonarr"); shot("add-look"); tap("Add to Sonarr"); see("Root folder"); shot("add-title"); tap("Storage"); tap("Stream from Usenet"); check(!found("Root folder"))
        ui.onAllNodesWithText("Add to Sonarr").onLast().performClick(); asked("sonarr POST /api/v3/series")
        val b = home.bodies.last { it.startsWith("sonarr /api/v3/series ") }; check("/media/Streaming/TV" in b && "\"tags\":[7]" in b) { b }
    }
    @Test fun importing() { open(size); go(Screen.Import(Kind.TV, "d1", "Harbour.Lights.S03E06")); see("sample.mkv"); shot("import"); tap(if (BuildConfig.TV) "Import 1 file" else "Import Selected (1)"); asked("sonarr POST /api/v3/command"); check("\"episodeIds\":[306]" in home.bodies.last { "ManualImport" in it }) }
}

/** The other services’ pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PagesServicesTest : Screens() {
    @Test fun downloads() {
        open(size); section("downloads"); see("42.3 MB/s"); shot("downloads"); tap("History"); see("Not enough repair blocks")
        section("nzbget"); see("Blackwater"); section("torrents"); see("Seeding"); shot("torrents"); section("transmission"); see("Amber Skies")
    }
    @Test fun requests() { open(size); section("requests"); see("Waiting for an answer"); see("Alder Road"); shot("requests"); tap("Alder Road"); tap("Approve"); asked("overseerr POST /api/v1/request/100/approve") }
    @Test fun stats() { open(size); section("stats"); see("Living Room TV"); shot("stats"); tap("Users"); see("412 plays"); tap("Stats"); see("Most Watched Shows"); shot("stats-tops"); tap("Graphs"); see("Plays by day of the week"); shot("stats-graphs") }
    @Test fun containers() {
        open(size); section("containers"); see("old-thing"); shot("containers"); tap("Stacks"); see("Stopped"); go(Screen.Container("c1")); see("172.18.0.2"); shot("container")
        tap("Restart"); asked("portainer POST /api/endpoints/2/docker/containers/c1/restart"); go(Screen.Stack(1)); see("CONTAINERS (3)"); shot("stack")
    }
    @Test fun streaming() { open(size); section("infinidysk"); see("Harbour Lights 2024 1080p"); shot("infinidysk"); tap("Health"); see("Degraded"); tap("Server"); see("Some Provider"); shot("infinidysk-server") }
}

/** Settings, search, and what happens when things aren’t there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PagesSettingsTest : Screens() {
    @Test fun settings() {
        open(size); section("settings"); see("Section Order"); shot("settings"); go(Screen.Settings("service", "sonarr")); see("CONNECTION"); shot("service")
        go(Screen.Settings("service", "tmdb")); tap("Your region"); see("Australia"); shot("region"); tap("Australia"); assertEquals("AU", app.region.value)
        go(Screen.Settings("profiles")); see("Home Lab"); shot("profiles"); go(Screen.Settings("order")); see("TV Shows"); shot("order"); go(Screen.Settings("server")); see("Server address"); shot("server-page")
    }
    @Test fun spin() { open(size); section("spin"); see("New Wheel"); tap("New Wheel"); see("On the wheel"); shot("wheel-new") }
    @Test fun people() { open(size); go(Screen.Person(5)); see("Alex Actor"); shot("person"); go(Screen.Category("trending")); settle(1500); shot("see-all"); go(Screen.MusicArtist("Alder Road")); if (BuildConfig.TV) see("Top Songs") else see("Similar Artists"); shot("music-artist"); go(Screen.Search("harbour")); see("Harbour".let { "Bright Harbour" }); shot("search") }

    /** The same pages through a WalkerLab server, where the keys never reach the device. */
    @Test fun throughServer() {
        open(size, server = true)
        section("tvShows"); see("Amber Skies"); section("stats"); see("Living Room TV"); section("downloads"); see("42.3 MB/s"); section("nzbget"); see("Blackwater"); section("transmission"); see("Amber Skies")
        section("settings"); see("Manage users"); shot("settings-server"); go(Screen.Settings("users")); see("alex"); shot("users")
        go(Screen.Settings("service", "radarr")); see("Currently set"); shot("service-server"); tap("Use Radarr"); check(home.kept["/api/service-enabled/default"]!!.let { "\"radarr\":false" in it && "\"infinidysk\":true" in it }) { home.kept }
    }
    /** Nothing set up: straight to settings, and sections say what they need. */
    @Test fun firstRun() { open(size, set = emptyList()); see("Welcome to WalkerLab"); shot("first"); section("movies"); see("Radarr isn’t set up yet."); shot("not-set-up") }
    /** A service that's switched off at the wall says so and can be tried again. */
    @Test fun serviceDown() { home.down = setOf("radarr"); open(size); section("movies"); see("Try again"); shot("down"); home.down = emptySet(); tap("Try again"); see("Alder Road") }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalTestApi::class)
class PhoneTest : Screens() {
    @Test fun season() {
        assumeFalse(BuildConfig.TV)
        open(PHONE); go(Screen.Item(Kind.TV, 5)); tap("Season 3"); see("The Keeper"); see("Tap to select all"); shot("season"); reach("Slack Water"); tap("E5 · Two Lights"); see("reading their letters"); see("Manual"); shot("episode-open")
        tap("Stop monitoring episode 5"); asked("sonarr PUT /api/v3/episode/monitor"); check("[305]" in home.bodies.last { "episode/monitor" in it } && "\"monitored\":false" in home.bodies.last { "episode/monitor" in it })
        down(); reach("x265"); shot("episode-file"); go(Screen.Season(5, 2)); see("Season 2"); go(Screen.Season(5, 3)); settle(1500)
        hold("E4 · Static"); see("1 selected"); tap("Pick episode 3"); see("2 selected"); shot("episodes-picked"); tap("Search for the picked ones"); asked("sonarr POST /api/v3/command")
        check("[304,303]" in home.bodies.last { "EpisodeSearch" in it } || "[303,304]" in home.bodies.last { "EpisodeSearch" in it })
    }
    @Test fun albums() {
        assumeFalse(BuildConfig.TV)
        open(PHONE); go(Screen.Item(Kind.MUSIC, 5)); tap("Stop monitoring Winter Sessions"); asked("lidarr PUT /api/v1/album/monitor"); check("[4]" in home.bodies.last { "album/monitor" in it })
    }
    @Test fun movieOrders() {
        assumeFalse(BuildConfig.TV)
        open(PHONE); section("movies"); see("Alder Road"); tap("Title"); see("Digital Release"); tap("Studio"); tap("Done"); see("Copper Films"); shot("movies-studio")
    }
    @Test fun personAndWheel() {
        assumeFalse(BuildConfig.TV)
        open(PHONE); go(Screen.Person(5)); see("Best rated"); tap("Best rated"); tap("A to Z"); settle(); shot("person-sorted")
        section("spin"); tap("New Wheel"); see("Downloaded only"); tap("Title"); tap("Year"); see("Year"); shot("wheel-sorted")
    }
    @Test fun fold() { assumeFalse(BuildConfig.TV); open(FOLD); see("Amber Skies"); shot("fold-shows"); go(Screen.Item(Kind.TV, 5)); settle(); shot("fold-show"); go(Screen.Season(5, 3)); settle(); shot("fold-season"); go(Screen.Section("discover")); settle(); shot("fold-discover") }
    @Test fun menus() { assumeFalse(BuildConfig.TV); open(PHONE); tap("Title"); see("Quality Profile"); shot("sort"); tap("Size"); tap("Done"); see("Size"); hold("Amber Skies"); see("Remove from library"); shot("hold") }
    @Test fun notifications() { assumeFalse(BuildConfig.TV); open(PHONE); go(Screen.Settings("notifications")); see("Check every"); tap("Sonarr"); shot("notifications"); check(app.checks!!.services["sonarr"] == true) }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalTestApi::class)
class TvTest : Screens() {
    @Test fun remote() {
        assumeTrue(BuildConfig.TV)
        open(TV); see("Trending"); shot("home")
        key(Key.DirectionDown, 3); key(Key.DirectionRight, 3); shot("home-row"); back(); shot("home-back")
        key(Key.DirectionLeft, 2); settle(); see("Search"); shot("sidebar")
    }
    @Test fun episodes() {
        assumeTrue(BuildConfig.TV)
        open(TV); go(Screen.Item(Kind.TV, 5)); see("Season 3"); key(Key.DirectionDown); focusedOn("Season 3"); shot("seasons"); key(Key.DirectionDown); settle(); shot("episodes"); key(Key.DirectionCenter); see("Automatic search"); shot("episode-menu")
    }
    /** Every section puts the remote on something of its own, and choosing a tab stays on the tabs. */
    @Test fun firstHighlight() {
        assumeTrue(BuildConfig.TV)
        open(TV)
        for ((id, first) in listOf("tvShows" to "101 Nights", "downloads" to "Alder.Road.S01E00.1080p.WEB-DL", "torrents" to "Alder Road 1080p", "requests" to "Alder Road", "stats" to "Blackwater - Low Tide", "containers" to "old-thing", "infinidysk" to "Harbour Lights 2024 1080p", "settings" to "WalkerLab Server")) {
            go(Screen.Section(id)); settle(800); println("section $id"); focusedOn(first)
        }
        go(Screen.Section("stats")); settle(800); key(Key.DirectionUp); focusedOn("Activity"); key(Key.DirectionRight); key(Key.DirectionCenter); settle(); see("412 plays"); focusedOn("Users"); shot("tab-kept")
        key(Key.DirectionRight, 3); key(Key.DirectionCenter); settle(); see("Plays by day of the week"); focusedOn("Graphs"); key(Key.DirectionDown); key(Key.DirectionUp); focusedOn("Graphs")
    }
    @Test fun emptyPage() {
        assumeTrue(BuildConfig.TV)
        home.quiet = true; open(TV); go(Screen.Section("infinidysk")); settle(1500); see("Nothing is streaming"); focusedOn("Live")
    }
    @Test fun backGoesHome() {
        assumeTrue(BuildConfig.TV)
        open(TV); go(Screen.Section("movies")); see("Alder Road"); back(); if (!found("Trending")) back(); see("Trending")
    }
}
