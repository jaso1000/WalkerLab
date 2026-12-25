package com.jaso1000.walkerlab

import androidx.test.core.app.ApplicationProvider
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

/** What's kept, backed up and checked for, without any screens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataTest {
    private val home = FakeHome()
    private val ctx get() = ApplicationProvider.getApplicationContext<WalkerLabApp>()
    @Before fun before() { home.start(); Store.testKey = SecretKeySpec(ByteArray(32) { 7 }, "AES"); home.catchAll() }
    @After fun after() = home.web.shutdown()

    /** What the app before this one left behind is picked up as it is. */
    @Test fun carriesOver() {
        val s = Store(ctx)
        s["walkerlab_profiles"] = """[{"id":"default","name":"Home"},{"id":"pabc","name":"Away"}]"""
        s["walkerlab_active_profile_id"] = "pabc"
        s.setSecret("walkerlab_profile_pabc_walkerlab_sonarr_config", """{"baseUrl":"http://10.0.0.2:8989/","apiKey":"k","somethingOld":1}""")
        s["walkerlab_profile_pabc_walkerlab_tab_order"] = """["movies","tvShows"]"""
        s["walkerlab_profile_pabc_walkerlab_section_names"] = """{"movies":"Films"}"""
        s["walkerlab_profile_pabc_walkerlab_startup_screen"] = "movies"
        Thread.sleep(300)
        val x = AppState(ctx).setup.value
        assertEquals("Away", x.profile.name); assertEquals("http://10.0.0.2:8989", x.configs["sonarr"]!!.base); assertEquals(listOf("movies", "tvShows", "discover"), x.order.take(3)); assertEquals("Films", x.name("movies")); assertEquals("movies", x.startup)
    }

    @Test fun backups() = runBlocking {
        val a = AppState(ctx)
        a.saveConfig("sonarr", home.config("sonarr")); a.rename("tvShows", "Telly"); a.saveStartup("spin")
        val code = a.backup("long enough")
        assertEquals("Wrong passphrase, or the code is damaged.", assertThrows(ApiError::class.java) { Backup.unlock("not the one", code) }.message)
        assertEquals("That doesn’t look like a WalkerLab backup code.", assertThrows(ApiError::class.java) { Backup.unlock("x", "hello") }.message)
        a.restore(code, "long enough")
        assertEquals(2, a.setup.value.profiles.size); assertEquals("Telly", a.setup.value.name("tvShows")); assertEquals("spin", a.setup.value.startup); assertEquals("key", a.setup.value.configs["sonarr"]!!.apiKey)
    }
    /** Codes made by the web version (crypto-js) open here. */
    @Test fun othersBackups() {
        assertEquals("Home", Backup.unlock("a passphrase", V2).str("profileName"))
        assertEquals("Old", Backup.unlock("old one", V1).str("profileName"))
    }

    @Test fun news() = runBlocking {
        val a = AppState(ctx)
        for (n in CHECKED) a.saveConfig(n, home.config(n))
        a.checks = CheckPrefs("default", 30, CHECKED.associateWith { true })
        assertEquals("the first look only notes where things are", emptyList<News>(), a.news())
        assertEquals(emptyList<News>(), a.news())
        home.newest += 1 // everything moves up one, so one more of each is new
        val l = a.news()
        assertTrue("$l", l.any { it.title == "New Request" && "Sam" in it.body })
        assertNull(emptyList<News>().summary())
        assertEquals("4 new items - a, a, a…", List(4) { News("t", "a") }.summary()!!.body)
    }

    /** If the new container can't be made, the old one gets its name back and starts again. */
    @Test fun recreateGoesBack() {
        home.down = setOf("create")
        val d = Docker(Svc("portainer", home.config("portainer"), "default"))
        assertThrows(ApiError::class.java) { runBlocking { d.recreate("c1", false) } }
        val calls = home.asked.filter { "/containers/c1/" in it && "POST" in it }.map { it.substringAfterLast('/') }
        assertEquals(listOf("stop", "rename", "rename", "start"), calls)
        assertTrue(home.asked.none { "DELETE" in it && it.endsWith("/c1") })
    }

    /** Two shows with one name are told apart by year, and a poor match is no match. */
    @Test fun plexPages() {
        val r = parse("""{"MediaContainer":{"SearchResults":[{"SearchResult":[{"Metadata":{"type":"show","title":"Travel Guides","year":2015,"slug":"travel-guides"}},{"Metadata":{"type":"show","title":"Travel Guides (AU)","year":2017,"slug":"travel-guides-au"}},{"Metadata":{"type":"movie","title":"Travel Guides","year":2017,"slug":"a-film"}}]}]}}""")!!
        assertEquals("travel-guides-au", com.jaso1000.walkerlab.ui.plexSlug(r, "Travel Guides", 2017, false)); assertEquals("travel-guides", com.jaso1000.walkerlab.ui.plexSlug(r, "Travel Guides", 2015, false))
        assertEquals("a-film", com.jaso1000.walkerlab.ui.plexSlug(r, "Travel Guides", 2017, true)); assertNull(com.jaso1000.walkerlab.ui.plexSlug(r, "Something Else", 2015, false))
    }

    companion object {
        val V2 by lazy { DataTest::class.java.getResource("/backup-v2.txt")!!.readText() }
        val V1 by lazy { DataTest::class.java.getResource("/backup-v1.txt")!!.readText() }
    }
}
