package com.jaso1000.walkerlab.data

import android.content.Context
import android.util.Log
import com.jaso1000.walkerlab.ui.Screen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.io.File

@Serializable
data class Profile(val id: String, val name: String)

/** Everything the profile in use has set up. */
@Serializable
data class Setup(
    val profiles: List<Profile> = listOf(Profile("default", "Home Lab")), val active: String = "default",
    val configs: Map<String, ServiceConfig> = emptyMap(), val enabled: Map<String, Boolean> = emptyMap(),
    val order: List<String> = DEFAULT_ORDER, val names: Map<String, String> = emptyMap(), val startup: String = DEFAULT_STARTUP,
) {
    val profile get() = profiles.find { it.id == active } ?: profiles.first()
    fun isOn(service: String) = enabled[service] ?: (service != "infinidysk")
    /** Titles can be streamed instead of downloaded only while InfiniDysk is switched on. */
    val streaming get() = isOn("infinidysk")
    fun shows(section: String) = SERVICES.filter { it.section == section }.let { l -> l.isEmpty() || l.any { isOn(it.name) } }
    val visible get() = order.filter { shows(it) }
    fun name(section: String) = names[section] ?: sectionMeta(section).name
}

/** Kept small files the app can do without (Discover's logos, the last look at a server's set-up). */
class DiskCache(ctx: Context) {
    val dir = File(ctx.filesDir, "cache").apply { mkdirs() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    inline fun <reified T> read(name: String): T? = runCatching { json.decodeFromString<T>(File(dir, "$name.json").readText()) }.getOrNull()
    inline fun <reified T> write(name: String, crossinline value: () -> T) = schedule(name) {
        runCatching {
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(json.encodeToString(value()))
            File(dir, "$name.json").let { if (!tmp.renameTo(it)) { it.delete(); tmp.renameTo(it) } }
        }
    }

    @Synchronized
    fun schedule(name: String, work: () -> Unit) {
        jobs[name]?.cancel()
        jobs[name] = scope.launch { delay(1000); work() }
    }
}

/** The app's state: who's signed in where, the profile in use and what it has set up. */
class AppState(val ctx: Context) {
    val store = Store(ctx)
    val disk = DiskCache(ctx)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** The WalkerLab server this device uses, if it isn't standalone. */
    val server = MutableStateFlow(store.secret(SESSION)?.let { runCatching { json.decodeFromString<ServerSession>(it) }.getOrNull() })
    val setup = MutableStateFlow(Setup())
    val admin = MutableStateFlow(false)
    /** A page asked for from outside it (the remote's search key). */
    val open = MutableStateFlow<Screen?>(null)
    /** A line shown for a moment: something worked, or didn't. */
    val notice = MutableStateFlow<Notice?>(null)
    val region = MutableStateFlow(store["walkerlab_default_region"] ?: "AU")

    val tmdb = Tmdb(this)
    val library = Library(this)
    val wheels = Wheels(this)

    /** On a server but not signed in to it. */
    val signedOut get() = server.value.let { it != null && it.sessionId == null }

    init {
        Server.signedOut = { s -> if (server.value?.sessionId == s.sessionId) keepSession(s.copy(sessionId = null)) }
        setup.value = if (server.value == null) local() else disk.read<Setup>("setup") ?: Setup()
    }

    // ---- Connections ----
    /** A service that's set up and switched on. */
    fun svc(name: String, evenIfOff: Boolean = false): Svc? {
        val s = setup.value
        val c = s.configs[name]?.takeIf { evenIfOff || s.isOn(name) } ?: return null
        return Svc(name, c, s.active, server.value)
    }
    /** A service of any profile, for work done while the app isn't open. */
    suspend fun serviceIn(profile: String, name: String): Svc? {
        val s = server.value
        val c = if (s == null) store.secret(key(profile, "walkerlab_${name}_config"))?.let { runCatching { json.decodeFromString<ServiceConfig>(it) }.getOrNull() }
        else s.raw("GET", "/api/config/$profile/$name").takeIf { it.yes("isConfigured") }?.let { json.decodeFromJsonElement(ServiceConfig.serializer(), it) }
        return c?.let { Svc(name, it, profile, s) }
    }
    fun arr(kind: Kind): Arr? = svc(kind.service)?.let { Arr(kind, it) }
    fun isSetUp(name: String) = setup.value.configs[name]?.let { it.baseUrl.isNotBlank() || it.apiKey.isNotBlank() || it.hasApiKey == true } == true

    // ---- Where things are kept: on the device, or on the server ----
    private fun key(profile: String, k: String) = if (profile == "default") k else "walkerlab_profile_${profile}_$k"

    private fun local(want: String? = null): Setup {
        val profiles = store.read<List<Profile>>("walkerlab_profiles")?.takeIf { it.isNotEmpty() } ?: Setup().profiles
        val p = (want ?: store["walkerlab_active_profile_id"]).let { a -> profiles.find { it.id == a } ?: profiles.first() }.id
        return Setup(
            profiles, p,
            SERVICES.mapNotNull { s -> store.secret(key(p, "walkerlab_${s.name}_config"))?.let { t -> runCatching { json.decodeFromString<ServiceConfig>(t) }.getOrNull() }?.let { s.name to it } }.toMap(),
            store.read(key(p, "walkerlab_service_enabled")) ?: emptyMap(), order(store.read(key(p, "walkerlab_tab_order"))),
            store.read(key(p, "walkerlab_section_names")) ?: emptyMap(), startup(store[key(p, "walkerlab_startup_screen")]),
        )
    }
    /** A saved order from before a section existed still counts: the new one goes at the end. */
    private fun order(l: List<String>?) = l.orEmpty().filter { it in DEFAULT_ORDER }.distinct().let { k -> k + DEFAULT_ORDER.filter { it !in k } }
    private fun startup(id: String?) = id?.trim('"')?.takeIf { it in DEFAULT_ORDER } ?: DEFAULT_STARTUP

    private suspend fun remote(s: ServerSession, want: String? = null): Setup = coroutineScope {
        suspend fun ask(path: String): JsonElement = s.raw("GET", path)
        val profiles = async { ask("/api/profiles").objects().mapNotNull { p -> p.str("id")?.let { Profile(it, p.str("name") ?: "Profile") } }.ifEmpty { Setup().profiles } }
        val p = (want ?: ask("/api/profiles/active").str("id")).let { a -> profiles.await().find { it.id == a } ?: profiles.await().first() }.id
        val configs = SERVICES.map { m -> async { m.name to ask("/api/config/$p/${m.name}") } }
        val enabled = async { ask("/api/service-enabled/$p") }
        val order = async { ask("/api/tab-order/$p") }
        val names = async { ask("/api/section-names/$p") }
        val startup = async { ask("/api/startup-screen/$p") }
        Setup(
            profiles.await(), p,
            configs.awaitAll().mapNotNull { (n, c) -> if (c.yes("isConfigured")) n to json.decodeFromJsonElement(ServiceConfig.serializer(), c) else null }.toMap(),
            (enabled.await() as? J).orEmpty().keys.associateWith { enabled.await().yes(it) },
            order(order.await().strs("order")), (names.await() as? J).orEmpty().keys.mapNotNull { k -> names.await().str(k)?.let { k to it } }.toMap(), startup(startup.await().str("id")),
        )
    }

    private var loading = 0
    /** Reads the set-up again, for the profile asked for or the one in use. */
    suspend fun load(want: String? = null) {
        val n = ++loading
        val s = server.value
        if (s != null && s.sessionId == null) return
        val got = if (s == null) local(want) else remote(s, want)
        if (n != loading || server.value != s) return // overtaken
        if (got.active != setup.value.active) { library.clear(); tmdb.clear() }
        setup.value = got
        if (s != null) {
            disk.write("setup") { got }
            admin.value = runCatching { s.raw("GET", "/api/auth/session").str("role") }.getOrNull() == "admin"
        } else admin.value = false
    }

    // ---- Signing in to a server, or going without one ----
    private fun keepSession(s: ServerSession?) {
        store.setSecret(SESSION, s?.let { json.encodeToString(it) })
        server.value = s
    }
    suspend fun signIn(url: String, user: String, password: String) {
        val s = Server.signIn(url, user, password)
        store.setSecret(LAST, json.encodeToString(ServerSession(s.url, s.username)))
        library.clear(); tmdb.clear()
        keepSession(s)
        load()
    }
    val lastServer get() = store.secret(LAST)?.let { runCatching { json.decodeFromString<ServerSession>(it) }.getOrNull() }
    fun signOut() {
        val s = server.value ?: return
        if (s.sessionId != null) scope.launch { runCatching { s.raw("POST", "/api/auth/logout") } }
        keepSession(s.copy(sessionId = null, imageToken = null))
        library.clear()
    }
    fun standalone() {
        server.value?.takeIf { it.sessionId != null }?.let { s -> scope.launch { runCatching { s.raw("POST", "/api/auth/logout") } } }
        keepSession(null)
        library.clear(); tmdb.clear(); admin.value = false
        loading++
        setup.value = local()
    }

    // ---- Changing the set-up ----
    private suspend fun put(path: String, body: JsonElement) { server.value!!.raw("PUT", path, body) }

    suspend fun saveConfig(name: String, c: ServiceConfig, profile: String = setup.value.active) {
        if (server.value == null) store.setSecret(key(profile, "walkerlab_${name}_config"), json.encodeToString(c.copy(isConfigured = null, hasApiKey = null, hasPassword = null)))
        // Left out when blank: the server keeps the ones it has.
        else put("/api/config/$profile/$name", some("baseUrl" to c.baseUrl, "apiKey" to c.apiKey.ifBlank { null }, "username" to c.username, "password" to c.password?.ifBlank { null }, "trustedCertFingerprint" to c.trustedCertFingerprint))
        if (profile == setup.value.active) { load(); if (name == "sonarr" || name == "radarr" || name == "lidarr") library.clear(); if (name == "tmdb") tmdb.clear() }
    }
    suspend fun saveEnabled(all: Map<String, Boolean>, profile: String = setup.value.active) {
        if (profile == setup.value.active) setup.value = setup.value.copy(enabled = all)
        if (server.value == null) store.write(key(profile, "walkerlab_service_enabled"), all) else put("/api/service-enabled/$profile", toJson(all))
    }
    suspend fun turn(service: String, on: Boolean) = saveEnabled(setup.value.enabled.toMutableMap().apply { if (on == (service != "infinidysk")) remove(service) else put(service, on) })
    suspend fun saveOrder(l: List<String>) {
        setup.value = setup.value.copy(order = l)
        val p = setup.value.active
        if (server.value == null) store.write(key(p, "walkerlab_tab_order"), l) else put("/api/tab-order/$p", obj("order" to l))
    }
    suspend fun saveNames(all: Map<String, String>, profile: String = setup.value.active) {
        if (profile == setup.value.active) setup.value = setup.value.copy(names = all)
        if (server.value == null) store.write(key(profile, "walkerlab_section_names"), all) else put("/api/section-names/$profile", toJson(all))
    }
    suspend fun rename(section: String, name: String) = saveNames(setup.value.names.toMutableMap().apply { if (name.isBlank() || name.trim() == sectionMeta(section).name) remove(section) else put(section, name.trim()) })
    suspend fun saveStartup(id: String, profile: String = setup.value.active) {
        if (profile == setup.value.active) setup.value = setup.value.copy(startup = id)
        if (server.value == null) store[key(profile, "walkerlab_startup_screen")] = id else put("/api/startup-screen/$profile", obj("id" to id))
    }

    // ---- Profiles ----
    private suspend fun saveProfiles(l: List<Profile>) {
        if (server.value == null) store.write("walkerlab_profiles", l) else put("/api/profiles", toJson(l.map { obj("id" to it.id, "name" to it.name) }))
        setup.value = setup.value.copy(profiles = l)
    }
    suspend fun switchTo(id: String) {
        if (server.value == null) store["walkerlab_active_profile_id"] = id else put("/api/profiles/active", obj("id" to id))
        load(id)
    }
    suspend fun addProfile(name: String): String {
        val id = "p" + System.currentTimeMillis().toString(36) + (0 until 6).map { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("")
        saveProfiles(setup.value.profiles + Profile(id, name.trim().ifEmpty { "New Profile" }))
        return id
    }
    suspend fun renameProfile(id: String, name: String) { if (name.isNotBlank()) saveProfiles(setup.value.profiles.map { if (it.id == id) it.copy(name = name.trim()) else it }) }
    suspend fun deleteProfile(id: String) {
        val rest = setup.value.profiles.filter { it.id != id }
        if (rest.isEmpty()) return
        saveProfiles(rest)
        if (setup.value.active == id) switchTo(rest[0].id)
    }
    suspend fun loadWheels(p: String = setup.value.active): JsonElement = server.value?.raw("GET", "/api/wheels/$p") ?: store[key(p, "walkerlab_wheels")]?.let(::parse) ?: toJson(emptyList<J>())
    suspend fun saveWheel(w: J, delete: Boolean = false) {
        val p = setup.value.active
        val id = w.str("id")
        val s = server.value
        if (s != null) { s.raw(if (delete) "DELETE" else "PUT", "/api/wheels/$p/$id", if (delete) null else w); return }
        val all = loadWheels(p).objects()
        store[key(p, "walkerlab_wheels")] = toJson(if (delete) all.filter { it.str("id") != id } else if (all.any { it.str("id") == id }) all.map { if (it.str("id") == id) w else it } else all + w).toString()
    }

    // ---- Saying how it went ----
    fun say(text: String, bad: Boolean = false) { notice.value = Notice(text, bad) }
    /** Does something in the background, saying `done` when it worked or what went wrong when it didn't. */
    fun act(done: String? = null, after: suspend () -> Unit = {}, work: suspend () -> Unit): Job = scope.launch {
        try { work(); if (done != null) say(done); after() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w("WalkerLab", "Couldn't do that", e); say(e.message ?: "That didn’t work.", true) }
    }

    fun setRegion(code: String) { store["walkerlab_default_region"] = code; region.value = code }

    companion object {
        private const val SESSION = "walkerlab_server_session"
        private const val LAST = "walkerlab_last_server"
    }
}

class Notice(val text: String, val bad: Boolean = false)
