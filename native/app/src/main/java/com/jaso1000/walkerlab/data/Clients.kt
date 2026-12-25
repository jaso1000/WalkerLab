package com.jaso1000.walkerlab.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

// ---- Usenet downloads: SABnzbd and NZBGet ----
data class Queued(val id: String, val name: String, val status: String, val percent: Float, val left: String, val size: String, val remaining: String, val index: Int) { val paused get() = status == "Paused" }
data class Done(val id: String, val name: String, val status: String, val size: String, val folder: String, val problem: String) { val failed get() = status == "Failed" }
data class DownloadQueue(val jobs: List<Queued>, val speed: String, val paused: Boolean, val left: String, val remaining: String)

class Downloads(private val s: Svc) {
    private val sab get() = s.name == "sabnzbd"
    private suspend fun sab(mode: String, vararg p: Pair<String, Any?>) = s.get("/api", "mode" to mode, "output" to "json", *p)
    private suspend fun rpc(method: String, vararg p: Any?): JsonElement = s.post("/jsonrpc", obj("method" to method, "params" to p.toList()))
    private fun clock(seconds: Long) = if (seconds <= 0) "" else "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    private fun mb(j: JsonElement?, k: String) = j.dbl(k)?.times(1048576)?.toLong() ?: 0

    suspend fun queue(): DownloadQueue = if (sab) {
        val q = sab("queue").at("queue")
        DownloadQueue(
            q.list("slots").mapIndexed { i, x -> Queued(x.str("nzo_id") ?: "", x.str("filename") ?: "", x.str("status") ?: "", (x.dbl("percentage") ?: 0.0).toFloat() / 100, x.str("timeleft") ?: "", x.str("size") ?: "", x.str("sizeleft") ?: "", x.int("index") ?: i) },
            // "12.3 M" → "12.3 MB/s"
            (q.str("speed")?.trim()?.takeIf { it.isNotEmpty() && it != "0" } ?: "0 K") + "B/s", q.yes("paused"), q.str("timeleft") ?: "", q.str("sizeleft") ?: "",
        )
    } else coroutineScope {
        val status = async { rpc("status") }
        val groups = rpc("listgroups").objects()
        val st = status.await(); val rate = st.long("DownloadRate") ?: 0
        DownloadQueue(
            groups.mapIndexed { i, g ->
                val all = mb(g, "FileSizeMB"); val left = mb(g, "RemainingSizeMB"); val going = g.str("Status") == "DOWNLOADING"
                Queued(g.str("NZBID") ?: "", g.str("NZBName") ?: "", sentence(g.str("Status")), if (all > 0) ((all - left).toFloat() / all).coerceIn(0f, 1f) else 0f, if (going && rate > 0) clock(left / rate) else "", bytes(all), bytes(left), i)
            },
            speed(rate), st.yes("DownloadPaused"), if (rate > 0) clock(mb(st, "RemainingSizeMB") / rate) else "", bytes(mb(st, "RemainingSizeMB")),
        )
    }
    suspend fun history(): List<Done> = if (sab) sab("history", "limit" to 50).at("history").list("slots").map { Done(it.str("nzo_id") ?: "", it.str("name") ?: "", it.str("status") ?: "", it.str("size") ?: "", it.str("storage") ?: "", it.str("fail_message") ?: "") }
    else rpc("history").objects().map { h ->
        val bad = h.str("Status").orEmpty().startsWith("FAILURE")
        Done(h.str("NZBID") ?: "", h.str("Name") ?: "", if (bad) "Failed" else "Completed", bytes(mb(h, "FileSizeMB")), h.str("FinalDir")?.ifEmpty { null } ?: h.str("DestDir") ?: "", if (bad) h.str("Status") ?: "" else "")
    }
    suspend fun pauseAll(on: Boolean) { if (sab) sab(if (on) "pause" else "resume") else rpc(if (on) "pausedownload" else "resumedownload") }
    suspend fun pause(j: Queued, on: Boolean) { if (sab) sab("queue", "name" to if (on) "pause" else "resume", "value" to j.id) else edit(if (on) "GroupPause" else "GroupResume", "", j) }
    suspend fun remove(j: Queued) { if (sab) sab("queue", "name" to "delete", "value" to j.id, "del_files" to 1) else edit("GroupFinalDelete", "", j) }
    suspend fun move(j: Queued, by: Int) { if (sab) sab("switch", "value" to j.id, "value2" to (j.index + by)) else edit("GroupMoveOffset", "$by", j) }
    private suspend fun edit(what: String, param: String, j: Queued) = rpc("editqueue", what, param, listOf(j.id.toInt()))
}

// ---- Torrents: qBittorrent and Transmission ----
data class Torrent(val id: String, val name: String, val size: Long, val done: Float, val down: Long, val up: Long, val ratio: Double, val eta: Long?, val state: String, val paused: Boolean) { val bad get() = state == "Error" }
val TORRENT_TABS = listOf("All", "Active", "Downloading", "Finished", "Error")

class Torrents(private val s: Svc) {
    private val qb get() = s.name == "qbittorrent"
    private suspend fun rpc(method: String, args: J) = s.post("/transmission/rpc", obj("method" to method, "arguments" to args))
    private suspend fun form(what: String, ids: List<String>, vararg p: Pair<String, String>) { s.call("/api/v2/torrents/$what", "POST", form = mapOf("hashes" to ids.joinToString("|"), *p)) }

    suspend fun all(): List<Torrent> = if (qb) s.get("/api/v2/torrents/info", "filter" to "all").objects().map { t ->
        val st = t.str("state") ?: ""
        val label = when (st) {
            "error", "missingFiles" -> "Error"
            "pausedDL", "pausedUP", "stoppedDL", "stoppedUP" -> "Paused"
            "uploading", "stalledUP", "forcedUP", "queuedUP", "checkingUP" -> "Seeding"
            "downloading", "metaDL", "forcedMetaDL", "stalledDL", "forcedDL", "allocating", "checkingDL", "queuedDL" -> "Downloading"
            "moving" -> "Moving"
            "checkingResumeData" -> "Checking"
            else -> sentence(st)
        }
        Torrent(t.str("hash") ?: "", t.str("name") ?: "", t.long("size") ?: 0, (t.dbl("progress") ?: 0.0).toFloat(), t.long("dlspeed") ?: 0, t.long("upspeed") ?: 0, t.dbl("ratio") ?: 0.0, t.long("eta")?.takeIf { it in 1 until 8640000 }, label, label == "Paused")
    } else rpc("torrent-get", obj("fields" to listOf("id", "name", "status", "percentDone", "rateDownload", "rateUpload", "sizeWhenDone", "uploadRatio", "eta", "error", "errorString"))).list("torrents").map { t ->
        val st = t.int("status") ?: 0
        val label = if ((t.int("error") ?: 0) != 0) "Error" else when (st) { 0 -> "Paused"; 1, 3, 5 -> "Queued"; 2 -> "Checking"; 4 -> "Downloading"; 6 -> "Seeding"; else -> "Unknown" }
        Torrent(t.str("id") ?: "", t.str("name") ?: "", t.long("sizeWhenDone") ?: 0, (t.dbl("percentDone") ?: 0.0).toFloat(), t.long("rateDownload") ?: 0, t.long("rateUpload") ?: 0, t.dbl("uploadRatio") ?: 0.0, t.long("eta")?.takeIf { it >= 0 }, label, st == 0)
    }
    // qBittorrent 5 calls these stop and start; the old names are gone there.
    suspend fun pause(ids: List<String>, on: Boolean) {
        if (!qb) { rpc(if (on) "torrent-stop" else "torrent-start", obj("ids" to ids.map { it.toInt() })); return }
        try { form(if (on) "pause" else "resume", ids) } catch (e: ApiError) { if (e.status != 404) throw e; form(if (on) "stop" else "start", ids) }
    }
    suspend fun remove(ids: List<String>, files: Boolean) { if (qb) form("delete", ids, "deleteFiles" to "$files") else rpc("torrent-remove", obj("ids" to ids.map { it.toInt() }, "delete-local-data" to files)) }
}
fun List<Torrent>.onTab(i: Int) = filter { t -> when (i) { 1 -> t.down > 0 || t.up > 0; 2 -> !t.paused && t.done < 1f && !t.bad; 3 -> t.done >= 1f; 4 -> t.bad; else -> true } }

// ---- Requests: Overseerr / Jellyseerr ----
class Requests(private val s: Svc) {
    suspend fun list(filter: String, skip: Int = 0) = s.get("/api/v1/request", "take" to 25, "skip" to skip, "filter" to filter, "sort" to "added")
    suspend fun title(type: String, tmdb: Int) = s.get("/api/v1/${if (type == "tv") "tv" else "movie"}/$tmdb")
    suspend fun answer(id: Int, yes: Boolean) { s.post("/api/v1/request/$id/${if (yes) "approve" else "decline"}") }
    suspend fun delete(id: Int) { s.delete("/api/v1/request/$id") }
}

// ---- Plex statistics: Tautulli ----
class Stats(val s: Svc) {
    suspend fun ask(cmd: String, vararg p: Pair<String, Any?>) = s.get("/api/v2", "cmd" to cmd, "out_type" to "json", *p)
    suspend fun activity() = ask("get_activity")
    suspend fun history(start: Int, user: Int? = null) = ask("get_history", "start" to start, "length" to 25, "order_column" to "date", "order_dir" to "desc", "user_id" to user).list("data")
    suspend fun users() = ask("get_users_table", "order_column" to "plays", "order_dir" to "desc", "length" to 100).list("data")
    suspend fun top(days: Int) = ask("get_home_stats", "time_range" to days, "stats_count" to 5).objects()
    /** Plays over days, days of the week or months: what each bar is called, and how many of each kind. */
    suspend fun plays(by: String, range: Int): Pair<List<String>, List<Pair<String, List<Int>>>> {
        val r = ask(by, "time_range" to range)
        return r.strs("categories") to r.list("series").map { (it.str("name") ?: "") to it.ints("data") }
    }
    fun picture(thumb: String?, ratingKey: String? = null, width: Int = 300, height: Int = 450): String? {
        if (thumb.isNullOrEmpty() && ratingKey.isNullOrEmpty()) return null
        val p = arrayOf(if (thumb.isNullOrEmpty()) "rating_key" to ratingKey!! else "img" to thumb, "width" to "$width", "height" to "$height", "fallback" to "poster")
        if (s.server != null) return s.server.image("/api/image-proxy/${s.profile}/tautulli", *p)
        return "${s.config.base}/api/v2?apikey=${s.config.apiKey}&cmd=pms_image_proxy&" + p.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
    }
}

// ---- Containers and stacks: Portainer ----
class Docker(private val s: Svc) {
    private var env: Int? = null
    suspend fun env(): Int = env ?: (s.get("/api/endpoints").objects().firstOrNull()?.int("Id") ?: throw ApiError("Portainer has no Docker environment yet.")).also { env = it }
    private suspend fun at() = "/api/endpoints/${env()}/docker"
    suspend fun containers() = s.get("${at()}/containers/json", "all" to true).objects()
    suspend fun inspect(id: String) = s.get("${at()}/containers/$id/json") as J
    suspend fun run(id: String, what: String) { s.post("${at()}/containers/$id/$what") }
    suspend fun remove(id: String) { s.delete("${at()}/containers/$id", null, "force" to true) }
    suspend fun stacks() = s.get("/api/stacks").objects()
    suspend fun runStack(id: Int, start: Boolean, env: Int) { s.post("/api/stacks/$id/${if (start) "start" else "stop"}", null, "endpointId" to env) }
    suspend fun page(id: String) = "${s.config.base}/#!/${env()}/docker/containers/$id"

    /** Makes the same container again from its own settings, on a freshly pulled image if asked. */
    suspend fun recreate(id: String, pull: Boolean) {
        val c = inspect(id)
        val image = c.at("Config").str("Image") ?: throw ApiError("This container has no image to make it from.")
        if (pull) {
            if (s.server != null) s.server.raw("POST", "/api/proxy/${s.profile}/portainer/pull-image", obj("envId" to env(), "image" to image))
            else {
                val tagged = image.substringAfterLast('/').contains(':') && '@' !in image
                val r = s.post("${at()}/images/create", null, "fromImage" to if (tagged) image.substringBeforeLast(':') else image, "tag" to if (tagged) image.substringAfterLast(':') else if ('@' in image) null else "latest")
                // The answer is progress, one line each; a failed pull is only said in one of them.
                (r as? JsonPrimitive)?.content?.lineSequence()?.mapNotNull { parse(it).str("error") }?.firstOrNull()?.let { throw ApiError("Couldn’t pull the image: $it") }
                (r as? J).str("error")?.let { throw ApiError("Couldn’t pull the image: $it") }
            }
        }
        val name = c.str("Name").orEmpty().removePrefix("/")
        val running = c.at("State").yes("Running")
        if (running) run(id, "stop")
        // Kept under another name until the new one is running, so a failure leaves the old one to go back to.
        val old = "$name-old-${System.currentTimeMillis() / 1000}"
        try { s.post("${at()}/containers/$id/rename", null, "name" to old) } catch (e: Exception) { if (running) runCatching { run(id, "start") }; throw e }
        try {
            val made = s.post("${at()}/containers/create", (c.at("Config") as J).with("HostConfig" to c.at("HostConfig"), "NetworkingConfig" to obj("EndpointsConfig" to (c.at("NetworkSettings").at("Networks") ?: obj()))), "name" to name)
            run(made.str("Id") ?: throw ApiError("Docker didn’t make the new container."), "start")
        } catch (e: Exception) {
            runCatching { containers().find { x -> "/$name" in x.strs("Names") && x.str("Id") != id }?.str("Id")?.let { remove(it) } }
            runCatching { s.post("${at()}/containers/$id/rename", null, "name" to name); run(id, "start") }
            throw e
        }
        remove(id)
    }
}

// ---- Usenet streaming: InfiniDysk ----
class Infini(private val s: Svc) { suspend fun ask(path: String, vararg p: Pair<String, Any?>) = s.get("/api/v1/$path", *p) }

// ---- Scores: OMDb ----
data class Scores(val imdb: String?, val tomatoes: String?, val metacritic: String?)
suspend fun AppState.scores(imdbId: String?): Scores? = runCatching {
    val r = svc("omdb")?.get("", "i" to (imdbId ?: return null)) ?: return null
    fun by(source: String) = r.list("Ratings").find { it.str("Source") == source }?.str("Value")
    Scores(r.str("imdbRating")?.takeIf { it != "N/A" }, by("Rotten Tomatoes"), by("Metacritic")?.substringBefore('/'))
}.getOrNull()

// ---- Music discovery: Last.fm, with Apple's pictures ----
class Music(private val app: AppState) {
    val ready get() = app.svc("lastfm") != null
    private val pictures = java.util.concurrent.ConcurrentHashMap<String, String>()
    private suspend fun fm(method: String, vararg p: Pair<String, Any?>) = (app.svc("lastfm") ?: throw ApiError("Music isn’t set up yet. Add a Last.fm API key in Settings.")).get("", "method" to method, *p)
    suspend fun top(page: Int = 1, limit: Int = 30) = fm("chart.getTopArtists", "limit" to limit, "page" to page).at("artists").list("artist").mapNotNull { it.str("name") }
    suspend fun genres() = fm("chart.getTopTags", "limit" to 30).at("tags").list("tag").mapNotNull { it.str("name") }
    suspend fun genre(tag: String, page: Int = 1) = fm("tag.getTopArtists", "tag" to tag, "limit" to 30, "page" to page).at("topartists").list("artist").mapNotNull { it.str("name") }
    suspend fun search(q: String) = fm("artist.search", "artist" to q, "limit" to 30).at("results").at("artistmatches").list("artist").mapNotNull { it.str("name") }
    suspend fun artist(name: String) = fm("artist.getInfo", "artist" to name, "autocorrect" to 1).at("artist")
    suspend fun similar(name: String) = fm("artist.getSimilar", "artist" to name, "limit" to 15, "autocorrect" to 1).at("similarartists").list("artist").mapNotNull { it.str("name") }
    suspend fun tracks(name: String) = fm("artist.getTopTracks", "artist" to name, "limit" to 10, "autocorrect" to 1).at("toptracks").list("track")
    private fun big(url: String?) = url?.replace("100x100bb", "400x400bb")

    /** An artist's picture: the cover of their best-known album. */
    suspend fun picture(name: String): String? {
        pictures[name]?.let { return it.ifEmpty { null } }
        val r = runCatching {
            val srv = app.server.value
            if (srv != null) srv.raw("GET", "/api/itunes/search?term=${URLEncoder.encode(name, "UTF-8")}&entity=album&limit=1")
            else Http.json("https://itunes.apple.com/search", "term" to name, "entity" to "album", "limit" to "1")
        }.getOrNull() ?: return null
        return big(r.list("results").firstOrNull()?.str("artworkUrl100")).also { pictures[name] = it ?: "" }
    }
    /** Apple's most played albums: title, artist, picture. */
    suspend fun newReleases(): List<Triple<String, String, String?>> {
        val srv = app.server.value
        val r = if (srv != null) srv.raw("GET", "/api/itunes/new-releases") else Http.json("https://rss.marketingtools.apple.com/api/v2/us/music/most-played/25/albums.json")
        return (r.at("feed") ?: r).list("results").map { Triple(it.str("name") ?: "", it.str("artistName") ?: "", big(it.str("artworkUrl100"))) }
    }
}
