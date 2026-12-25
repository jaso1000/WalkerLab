package com.jaso1000.walkerlab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jaso1000.walkerlab.data.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---- Settings ----
@Composable
fun SettingsScreen(app: AppState, nav: Nav) {
    val setup by app.setup.collectAsState()
    val server by app.server.collectAsState()
    val admin by app.admin.collectAsState()
    var password by remember { mutableStateOf(false) }
    if (password) ChangePassword(app) { password = false }
    fun page(p: String, arg: String = "") = nav.go(Screen.Settings(p, arg))
    Page("Settings", null, SETTINGS.icon, SETTINGS.tint) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side(), vertical = 8.dp).padding(bottom = LocalClearance.current + 16.dp).widthIn(max = 760.dp), Arrangement.spacedBy(12.dp)) {
            if (setup.configs.isEmpty()) Text("Welcome to WalkerLab. Set up the services you use below, or connect to your WalkerLab server and they come with it.", color = C.textSecondary, fontSize = 15.sp, lineHeight = 21.sp)
            GroupLabel("APP")
            CardBlock {
                ListRow("WalkerLab Server", if (server != null) server!!.url else "Share one set-up between your devices", value = if (server != null) "Connected" else "Not used", icon = Ion.serverOutline, tint = C.brand, chevron = true, divider = false, initial = true) { page("server") }
                ListRow("Profiles", setup.profile.name, icon = Ion.peopleOutline, tint = C.brand, chevron = true) { page("profiles") }
                ListRow("Section Order", "What comes first in the ${if (LocalTv.current) "side" else "nav"} bar", icon = Ion.reorderFourOutline, tint = C.brand, chevron = true) { page("order") }
                if (!LocalTv.current) ListRow("Notifications", "New downloads and requests", icon = Ion.notificationsOutline, tint = C.brand, chevron = true) { page("notifications") }
            }
            if (server != null) {
                GroupLabel("ACCOUNT")
                CardBlock {
                    ListRow("Change password", server!!.username, icon = Ion.keyOutline, tint = C.brand, chevron = true, divider = false) { password = true }
                    if (admin) ListRow("Manage users", "Who can sign in to your server", icon = Ion.peopleCircleOutline, tint = C.brand, chevron = true) { page("users") }
                }
            }
            GroupLabel("SERVICES")
            CardBlock {
                SERVICES.forEachIndexed { i, m ->
                    val set = app.isSetUp(m.name); val on = setup.isOn(m.name)
                    ListRow(m.label, if (m.section != null && m.section == setup.startup) "Opens when the app starts" else null, value = if (!on) "Off" else if (set) "On" else "Not set up", icon = m.icon, tint = if (on) m.tint else C.textMuted, chevron = true, divider = i > 0) { page("service", m.name) }
                }
            }
            Text("WalkerLab ${com.jaso1000.walkerlab.BuildConfig.VERSION_NAME}", color = C.textMuted, fontSize = 13.sp)
        }
    }
}

@Composable
fun SettingsPage(app: AppState, nav: Nav, page: String, arg: String) = when (page) {
    "service" -> ServicePage(app, nav, arg)
    "profiles" -> ProfilesPage(app, nav)
    "order" -> OrderPage(app, nav)
    "notifications" -> ChecksPage(app, nav)
    "users" -> UsersPage(app, nav)
    else -> ServerPage(app, nav)
}

@Composable
private fun Hint(text: String) = Text(text, color = C.textSecondary, fontSize = 13.sp, lineHeight = 19.sp)

/** The least a service needs to answer, to see that its address and key work. */
private suspend fun Svc.tryOut() {
    when (name) {
        "sonarr", "radarr" -> if (get("/api/v3/system/status").str("version") == null) throw ApiError("That isn’t ${serviceMeta(name).label}.")
        "lidarr" -> if (get("/api/v1/system/status").str("version") == null) throw ApiError("That isn’t Lidarr.")
        "sabnzbd", "nzbget" -> Downloads(this).queue()
        "qbittorrent", "transmission" -> Torrents(this).all()
        "overseerr" -> get("/api/v1/auth/me")
        "tmdb" -> get("/authentication")
        "omdb" -> get("", "i" to "tt0111161")
        "lastfm" -> get("", "method" to "chart.getTopArtists", "limit" to 1)
        "tautulli" -> Stats(this).activity()
        "portainer" -> Docker(this).env()
        "infinidysk" -> if (Infini(this).ask("status").str("version") == null) throw ApiError("That isn’t InfiniDysk.")
    }
}

@Composable
private fun ServicePage(app: AppState, nav: Nav, name: String) {
    val m = serviceMeta(name)
    val sheets = LocalSheets.current
    val ctx = LocalContext.current
    val setup by app.setup.collectAsState()
    val saved = setup.configs[name]
    var url by rememberSaveable { mutableStateOf(saved?.baseUrl ?: "") }
    // With a server the real keys never come here: blank keeps what it has.
    var key by rememberSaveable { mutableStateOf(saved?.apiKey ?: "") }
    var user by rememberSaveable { mutableStateOf(saved?.username ?: "") }
    var pass by rememberSaveable { mutableStateOf(saved?.password ?: "") }
    var pin by rememberSaveable { mutableStateOf(saved?.trustedCertFingerprint ?: "") }
    var testing by remember { mutableStateOf(false) }
    val needsUrl = m.port != null
    val kept = "Currently set, leave blank to keep"
    fun config(p: String = pin) = ServiceConfig(
        url.trim().trimEnd('/').let { if (needsUrl && it.isNotEmpty() && "://" !in it) "http://$it" else it }, key.trim(), user.trim().ifEmpty { null }.takeIf { m.credentials }, pass.ifEmpty { null }.takeIf { m.credentials }, p.ifEmpty { null },
    )
    val ok = (!needsUrl || url.isNotBlank()) && (m.credentials || key.isNotBlank() || saved?.hasApiKey == true)
    fun test(p: String = pin) {
        testing = true
        app.act {
            try { Svc(name, config(p), setup.active, app.server.value).tryOut(); app.say("Connected to ${m.label}.") }
            catch (e: ApiError) {
                val at = config().base
                if (!m.ownCert || p.isNotEmpty() || !at.startsWith("https://", true)) throw e
                // Signed in to a server it's the server that connects, so it's the one to look.
                val srv = app.server.value
                val c = runCatching {
                    if (srv == null) Http.certificate(at).let { listOf(it.subjectX500Principal.name, it.issuerX500Principal.name, "${it.notAfter}", Http.fingerprint(it)) }
                    else android.net.Uri.parse(at).let { u -> srv.raw("GET", "/api/tls/certificate-info?host=${android.net.Uri.encode(u.host)}&port=${if (u.port > 0) u.port else 443}") }.let { i -> listOf("subject", "issuer", "notAfter", "sha256").map { k -> i.str(k) ?: "" } }
                }.getOrNull()?.takeIf { it[3].isNotEmpty() } ?: throw e
                val print = c[3]
                sheets.ask("Trust this certificate?", "${m.label} answered, but its certificate isn’t one this device knows. It’s most likely its own.\n\nFor: ${c[0]}\nFrom: ${c[1]}\nUntil: ${c[2]}\nFingerprint: $print\n\nOnly trust it if this is your server.",
                    Act("Trust it", icon = Ion.shieldCheckmarkOutline, tint = C.success) { pin = print; test(print) })
            } finally { testing = false }
        }
    }
    CompositionLocalProvider(LocalTint provides m.tint) {
        CardsPage(m.label, nav) {
            Hint(m.description)
            val on = setup.isOn(name)
            CardBlock { ListRow("Use ${m.label}", "In this profile", icon = m.icon, tint = m.tint, toggle = on, divider = false, initial = true) { app.act { app.turn(name, !on) } } }
            GroupLabel("CONNECTION")
            if (needsUrl) Field(url, { url = it }, placeholder = "http://192.168.1.10:${m.port}", label = "Address", keyboard = KeyboardType.Uri, imeAction = ImeAction.Next, background = C.surface)
            if (m.credentials) {
                Field(user, { user = it }, placeholder = "Username", label = "Username", imeAction = ImeAction.Next, background = C.surface)
                Field(pass, { pass = it }, placeholder = if (saved?.hasPassword == true) kept else "Password", label = "Password", secret = true, imeAction = ImeAction.Next, background = C.surface)
            }
            Field(key, { key = it }, placeholder = if (saved?.hasApiKey == true) kept else "API key", label = if (m.credentials) "API key (optional)" else "API key", secret = true, background = C.surface)
            if (m.credentials) Hint("Only needed if ${m.label} sits behind a reverse proxy that takes a key instead. Leave it blank to use the username and password.")
            if (pin.isNotEmpty()) CardBlock { ListRow("Trusting its certificate", pin, value = "Forget", icon = Ion.shieldCheckmarkOutline, tint = C.success, divider = false) { pin = "" } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("Save", Ion.checkmark, primary = true, enabled = ok) { app.act("${m.label} saved") { app.saveConfig(name, config()); if (!setup.isOn(name)) app.turn(name, true) } }
                ActionButton("Test", Ion.pulseOutline, enabled = ok, busy = testing) { test() }
            }
            m.signup?.let { u -> if (LocalTv.current) Hint("Get a free key at $u") else ActionButton("Get a free key", Ion.openOutline) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } } }
            if (name == "tmdb") {
                val region by app.region.collectAsState()
                val regions by produceState(emptyList<Named>(), saved) { if (saved != null) value = runCatching { app.tmdb.regions() }.getOrDefault(emptyList()) }
                GroupLabel("REGION")
                CardBlock { ListRow("Your region", "For streaming services, release dates and age ratings", value = regions.find { it.code == region }?.name ?: region, icon = Ion.globeOutline, tint = m.tint, chevron = true, divider = false) { if (regions.isEmpty()) app.say("Save your TMDB key first. The list comes from TMDB.") else sheets.menu("Your region", regions.map { r -> Act(r.name, selected = r.code == region) { app.setRegion(r.code) } }) } }
            }
            m.section?.let { id ->
                GroupLabel("SECTION")
                CardBlock {
                    ListRow("Name", value = setup.name(id), icon = Ion.textOutline, tint = m.tint, chevron = true, divider = false) { sheets.prompt("Rename ${sectionMeta(id).name}", PromptField(placeholder = sectionMeta(id).name, initial = setup.name(id)), "Save") { n -> app.act { app.rename(id, n) } } }
                    val first = setup.startup == id
                    ListRow("Open when the app starts", icon = Ion.home, tint = m.tint, toggle = first) { app.act { app.saveStartup(if (first) DEFAULT_STARTUP else id) } }
                }
            }
        }
    }
}

// ---- Profiles, and backups of them ----
@Composable
private fun ProfilesPage(app: AppState, nav: Nav) {
    val sheets = LocalSheets.current
    val ctx = LocalContext.current
    val setup by app.setup.collectAsState()
    val server by app.server.collectAsState()
    var making by remember { mutableStateOf(false) }
    var putting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    if (making) {
        var problem by remember { mutableStateOf<String?>(null) }
        Prompt("Back up “${setup.profile.name}”", listOf(PromptField("Passphrase", "At least ${Backup.SHORTEST} characters", secret = true), PromptField("Passphrase again", secret = true)), "Make backup", { making = false }, problem, busy) { (a, b) ->
            if (a.length < Backup.SHORTEST) problem = "Use at least ${Backup.SHORTEST} characters."
            else if (a != b) problem = "Those don’t match."
            else {
                busy = true
                app.act {
                    try {
                        val code = app.backup(a)
                        making = false
                        ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, code), "Keep your backup code"))
                    } finally { busy = false }
                }
            }
        }
    }
    if (putting) Prompt("Restore a backup", listOf(PromptField("Backup code", "Paste it here"), PromptField("Its passphrase", secret = true)), "Restore", { putting = false }, busy = busy) { (code, pass) ->
        busy = true
        app.act { try { val n = app.restore(code, pass); putting = false; app.say("Restored “$n”") } finally { busy = false } }
    }
    CardsPage("Profiles", nav) {
        Hint("Each profile has its own services, names and order: one for home and one for a friend’s server, say.")
        CardBlock {
            setup.profiles.forEachIndexed { i, p ->
                val now = p.id == setup.active
                ListRow(p.name, if (now) "In use" else null, icon = Ion.personOutline, tint = if (now) C.success else C.brand, selected = now, divider = i > 0, initial = i == 0) {
                    sheets.menu(p.name, listOfNotNull(
                        if (!now) Act("Use this profile", icon = Ion.checkmarkCircleOutline) { app.act { app.switchTo(p.id) } } else null,
                        Act("Rename", icon = Ion.pencil) { sheets.prompt("Rename “${p.name}”", PromptField(initial = p.name), "Save") { n -> app.act { app.renameProfile(p.id, n) } } },
                        if (setup.profiles.size > 1) Act("Delete", icon = Ion.trashOutline, danger = true) { sheets.confirm("Delete “${p.name}”?", "Its services and settings are gone for good. What’s in your libraries stays.", "Delete") { app.act("Deleted “${p.name}”") { app.deleteProfile(p.id) } } } else null,
                    ))
                }
            }
        }
        ActionButton("Add a profile", Ion.add) { sheets.prompt("New profile", PromptField(placeholder = "Its name"), "Add") { n -> app.act("Added") { app.switchTo(app.addProfile(n)) } } }
        GroupLabel("BACKUPS")
        CardBlock {
            if (server == null && !LocalTv.current) ListRow("Back up this profile", "A code with everything in it, locked with a passphrase", icon = Ion.shareOutline, tint = C.brand, divider = false) { making = true }
            ListRow("Restore a backup", "Into a new profile", icon = Ion.downloadOutline, tint = C.brand, divider = server == null && !LocalTv.current) { putting = true }
        }
        if (server != null) Hint("Your API keys stay on your WalkerLab server, so backups are made on its web page.")
    }
}

@Composable
private fun OrderPage(app: AppState, nav: Nav) {
    val sheets = LocalSheets.current
    val setup by app.setup.collectAsState()
    val tv = LocalTv.current
    CardsPage("Section Order", nav) {
        val shown = setup.visible
        fun move(id: String, to: Int) {
            val l = shown.toMutableList().apply { remove(id); add(to.coerceIn(0, size), id) }
            // Sections that are off keep their places around the ones that moved.
            val next = l.iterator()
            app.act { app.saveOrder(setup.order.map { if (it in shown) next.next() else it }) }
        }
        @Composable fun rows(ids: List<String>, from: Int) = CardBlock {
            ids.forEachIndexed { i, id ->
                val m = sectionMeta(id); val at = from + i
                ListRow(setup.name(id), if (shown.count { setup.name(it) == setup.name(id) } > 1) SERVICES.find { it.section == id }?.label else null, icon = m.icon, tint = m.tint, divider = i > 0, initial = at == 0, chevron = true) {
                    sheets.menu(setup.name(id), listOfNotNull(
                        if (at > 0) Act("Move up", icon = Ion.arrowUp) { move(id, at - 1) } else null, if (at < shown.lastIndex) Act("Move down", icon = Ion.arrowDown) { move(id, at + 1) } else null, if (at > 1) Act("Move to the top", icon = Ion.chevronUp) { move(id, 0) } else null,
                    ))
                }
            }
        }
        if (tv) rows(shown, 0) else {
            GroupLabel("NAV BAR"); rows(shown.take(PRIMARY), 0)
            if (shown.size > PRIMARY) { GroupLabel("UNDER MORE"); rows(shown.drop(PRIMARY), PRIMARY) }
        }
    }
}

// ---- Notifications (phones) ----
@Composable
private fun ChecksPage(app: AppState, nav: Nav) {
    val sheets = LocalSheets.current
    val ctx = LocalContext.current
    val setup by app.setup.collectAsState()
    var p by remember { mutableStateOf(app.checks ?: CheckPrefs(setup.active)) }
    var busy by remember { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(com.jaso1000.walkerlab.CheckJob.allowed(ctx)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { allowed = it; if (!it) app.say("Turn on notifications for WalkerLab in Android’s settings to see them.", true) }
    fun save(n: CheckPrefs) { p = n; app.checks = n; com.jaso1000.walkerlab.CheckJob.schedule(ctx); if (n.on && !allowed && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    CardsPage("Notifications", nav) {
        Hint("WalkerLab looks at these every so often and tells you what’s new. It looks at the profile you’re in now, “${setup.profile.name}”.")
        CardBlock {
            CHECKED.forEachIndexed { i, n ->
                val m = serviceMeta(n); val set = app.isSetUp(n); val on = p.services[n] == true
                ListRow(m.label, if (!set) "Set it up first" else if (n == "overseerr") "New requests" else "New downloads", icon = m.icon, tint = m.tint, toggle = on, divider = i > 0) { if (set || on) save(p.copy(profileId = setup.active, services = p.services + (n to !on))) else nav.go(Screen.Settings("service", n)) }
            }
        }
        CardBlock {
            ListRow("Check every", value = if (p.intervalMinutes == 60) "Hour" else "${p.intervalMinutes} minutes", icon = Ion.timeOutline, tint = C.brand, chevron = true, divider = false) { sheets.menu("Check every", listOf(15, 30, 60).map { n -> Act(if (n == 60) "Hour" else "$n minutes", selected = n == p.intervalMinutes) { save(p.copy(intervalMinutes = n)) } }) }
            ListRow("Make it more reliable", "Turn off battery optimisation for WalkerLab", icon = Ion.batteryChargingOutline, tint = C.brand, chevron = true) { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
        }
        ActionButton("Check now", Ion.refresh, busy = busy, enabled = p.on) { busy = true; app.act { try { val n = com.jaso1000.walkerlab.CheckJob.check(ctx); app.say(if (n == 0) "Nothing new." else "$n new.") } finally { busy = false } } }
    }
}

// ---- The server ----
@Composable
private fun Connect(app: AppState, button: String, first: Boolean = true) {
    val last = remember { app.server.value ?: app.lastServer }
    var url by rememberSaveable { mutableStateOf(last?.url ?: "") }
    var user by rememberSaveable { mutableStateOf(last?.username ?: "") }
    var pass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ok = url.isNotBlank() && user.isNotBlank() && pass.isNotEmpty()
    fun go() { if (!ok || busy) return; busy = true; app.act("Connected") { try { app.signIn(url, user.trim(), pass) } finally { busy = false } } }
    Field(url, { url = it }, placeholder = "http://192.168.1.10:3000", label = "Server address", keyboard = KeyboardType.Uri, imeAction = ImeAction.Next, background = C.surface)
    Field(user, { user = it }, placeholder = "Your WalkerLab username", label = "Username", imeAction = ImeAction.Next, background = C.surface)
    Field(pass, { pass = it }, placeholder = "Password", label = "Password", secret = true, background = C.surface, onSubmit = { go() })
    ActionButton(button, Ion.serverOutline, primary = true, enabled = ok, busy = busy, initial = first) { go() }
}

@Composable
private fun ServerPage(app: AppState, nav: Nav) {
    val sheets = LocalSheets.current
    val server by app.server.collectAsState()
    CardsPage("WalkerLab Server", nav) {
        val s = server
        if (s == null) {
            Hint("This device connects straight to your services. Connect it to your WalkerLab server instead and it uses the profiles and keys kept there, on every device and away from home if your server is reachable.")
            Connect(app, "Connect")
            return@CardsPage
        }
        CardBlock { ListRow(s.url, "Signed in as ${s.username}", icon = Ion.cloudDoneOutline, tint = C.success, divider = false, initial = true) {} }
        CardBlock {
            ListRow("Sign out", icon = Ion.logOutOutline, tint = C.brand, divider = false) { app.signOut() }
            ListRow("Use this device without the server", "Goes back to the services set up on this device", icon = Ion.phonePortraitOutline, tint = C.danger, labelColor = C.danger) { sheets.confirm("Use this device without the server?", "It goes back to the services set up on this device itself. Nothing on your server changes, and you can connect again whenever you like.", "Go without it") { app.standalone() } }
        }
    }
}

/** Signed out of the server: nothing can be shown until someone signs in again, or goes without it. */
@Composable
fun SignInAgain(app: AppState) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 440.dp), Arrangement.spacedBy(14.dp)) {
            Text("Sign in to WalkerLab", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Connect(app, "Sign in")
            ActionButton("Use without the server") { app.standalone() }
        }
    }
}

@Composable
private fun ChangePassword(app: AppState, close: () -> Unit) {
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Prompt("Change password", listOf(PromptField("Password now", secret = true), PromptField("New password", "At least 8 characters", secret = true), PromptField("New password again", secret = true)), "Change", close, problem, busy) { (now, a, b) ->
        if (a.length < 8) problem = "Use at least 8 characters."
        else if (a != b) problem = "Those don’t match."
        else {
            busy = true; problem = null
            app.scope.launch {
                try { app.server.value!!.raw("POST", "/api/auth/change-password", obj("currentPassword" to now, "newPassword" to a)); app.say("Password changed"); close() }
                catch (e: ApiError) { problem = e.message } finally { busy = false }
            }
        }
    }
}

@Composable
private fun UsersPage(app: AppState, nav: Nav) {
    val sheets = LocalSheets.current
    val l = rememberLoad("users") { (app.server.value ?: throw ApiError("This needs a WalkerLab server.")).raw("GET", "/api/auth/users").let { r -> r.objects().ifEmpty { r.list("users") } } }
    var adding by remember { mutableStateOf(false) }
    if (adding) {
        var problem by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        Prompt("Add someone", listOf(PromptField("Username"), PromptField("Password", "At least 8 characters", secret = true), PromptField("Password again", secret = true)), "Add", { adding = false }, problem, busy) { (n, a, b) ->
            if (n.isBlank() || a.length < 8) problem = "Enter a username, and a password of at least 8 characters."
            else if (a != b) problem = "Those don’t match."
            else {
                busy = true; problem = null
                app.scope.launch { try { app.server.value!!.raw("POST", "/api/auth/users", obj("username" to n.trim(), "password" to a)); adding = false; app.say("Added ${n.trim()}"); l.again() } catch (e: ApiError) { problem = e.message } finally { busy = false } }
            }
        }
    }
    if (l.value == null) { Page("Manage users", { nav.back() }) { Ready(l) {} }; return }
    CardsPage("Manage users", nav) {
        Hint("Everyone who signs in has their own profiles and services. They can’t see each other’s.")
        CardBlock {
            l.value!!.forEachIndexed { i, u ->
                val boss = u.str("role") == "admin"; val n = u.str("username") ?: ""
                ListRow(n, if (boss) "Admin" else null, icon = if (boss) Ion.shieldCheckmarkOutline else Ion.personOutline, tint = C.brand, divider = i > 0, chevron = !boss) {
                    if (!boss) sheets.menu(n, listOf(Act("Delete", icon = Ion.trashOutline, danger = true) { sheets.confirm("Delete “$n”?", "They can’t sign in any more, and their profiles are gone for good.", "Delete") { app.act("Deleted $n", { l.again() }) { app.server.value!!.raw("DELETE", "/api/auth/users/${u.str("id")}") } } }))
                }
            }
        }
        ActionButton("Add someone", Ion.personAddOutline) { adding = true }
    }
}
