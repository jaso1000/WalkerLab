package com.jaso1000.walkerlab.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** How a title stands in the library. */
enum class Standing { Have, Waiting, Streaming, Deleted }

/** What Radarr, Sonarr and Lidarr have, shared by every page that shows it. */
class Library(private val app: AppState) {
    val items = MutableStateFlow<Map<Kind, List<LibItem>>>(emptyMap())
    val tags = MutableStateFlow<Map<Kind, List<J>>>(emptyMap())
    /** A show's TMDB number → the one in Sonarr. */
    val shows = MutableStateFlow<Map<Int, LibItem>>(emptyMap())
    val movies = MutableStateFlow<Map<Int, LibItem>>(emptyMap())
    /** Titles removed with their files, so Discover can say so. */
    val deleted = MutableStateFlow(readDeleted())
    private val locks = Kind.entries.associateWith { Mutex() }
    private var at = mutableMapOf<Kind, Long>()

    fun clear() {
        at.clear()
        items.value = emptyMap(); tags.value = emptyMap(); shows.value = emptyMap(); movies.value = emptyMap()
    }

    val streaming get() = Streaming(app.setup.value.streaming)

    /** Loads one library; `fresh` asks again even if it was just loaded. */
    suspend fun load(kind: Kind, fresh: Boolean = false): List<LibItem> {
        val asked = System.currentTimeMillis()
        val arr = app.arr(kind) ?: return emptyList()
        return locks.getValue(kind).withLock {
            val have = items.value[kind]
            val when0 = at[kind] ?: 0
            // Two pages asking at once share one answer.
            if (have != null && (when0 >= asked || (!fresh && asked - when0 < 30_000))) return have
            val profile = app.setup.value.active
            coroutineScope {
                if (tags.value[kind] == null && kind != Kind.MUSIC) launch { runCatching { arr.tags() }.onSuccess { t -> tags.value += kind to t } }
                val l = arr.library()
                if (app.setup.value.active != profile) return@coroutineScope l
                at[kind] = System.currentTimeMillis()
                items.value += kind to l
                if (kind == Kind.MOVIE) movies.value = l.filter { it.tmdbId > 0 }.associateBy { it.tmdbId }
                if (kind == Kind.TV) app.scope.launch { match(arr, l) }
                l
            }
        }
    }
    /** Both libraries Discover marks titles from; a service that's down just leaves its marks off. */
    suspend fun loadForDiscover() = coroutineScope {
        listOf(Kind.MOVIE, Kind.TV).filter { app.arr(it) != null }.map { k -> launch { try { load(k) } catch (e: CancellationException) { throw e } catch (_: Exception) {} } }
        Unit
    }

    /** Sonarr knows shows by TheTVDB's numbers; Discover uses TMDB's. Looked up once each and kept. */
    private suspend fun match(arr: Arr, l: List<LibItem>) {
        val key = "walkerlab_series_tmdb_cache_${arr.svc.config.baseUrl}"
        val known = (app.store.read<Map<String, Int>>(key) ?: emptyMap()).toMutableMap()
        fun id(i: LibItem) = i.tmdbId.takeIf { it > 0 } ?: known["${i.id}"]
        fun publish() { shows.value = l.mapNotNull { i -> id(i)?.let { it to i } }.toMap() }
        publish()
        val todo = l.filter { id(it) == null && it.tvdbId > 0 }
        if (todo.isEmpty() || !app.tmdb.ready) return
        val gate = Semaphore(5)
        val found = coroutineScope { todo.map { i -> async { gate.withPermit { runCatching { app.tmdb.fromTvdb(i.tvdbId) }.getOrNull()?.let { "${i.id}" to it } } } }.awaitAll() }.filterNotNull()
        if (found.isEmpty()) return
        known += found
        app.store.write(key, known)
        publish()
    }

    fun find(type: String, tmdb: Int) = if (type == "movie") movies.value[tmdb] else shows.value[tmdb]
    fun streamed(kind: Kind, i: LibItem) = kind != Kind.MUSIC && streaming.has(i.path, i.rootFolderPath, i.tags, tags.value[kind].orEmpty())

    /** How a TMDB title stands, or null if it was never here. */
    fun standing(type: String, tmdb: Int): Standing? {
        val i = find(type, tmdb) ?: return if ("$type:$tmdb" in deleted.value) Standing.Deleted else null
        return standing(if (type == "movie") Kind.MOVIE else Kind.TV, i)
    }
    fun standing(kind: Kind, i: LibItem): Standing = when {
        i.missing(kind) || (kind == Kind.TV && i.total == 0) -> Standing.Waiting
        streamed(kind, i) -> Standing.Streaming
        else -> Standing.Have
    }

    // ---- Titles deleted before ----
    private fun readDeleted(): Set<String> =
        app.store.read<List<Int>>("walkerlab_deleted_movies").orEmpty().map { "movie:$it" }.toSet() + app.store.read<List<Int>>("walkerlab_deleted_series_tmdb").orEmpty().map { "tv:$it" }
    private fun change(key: String, id: Int, on: Boolean) {
        val l = app.store.read<List<Int>>(key).orEmpty()
        app.store.write(key, if (on) (l + id).distinct() else l - id)
    }
    fun markDeleted(kind: Kind, i: LibItem, on: Boolean) {
        if (kind == Kind.MOVIE && i.tmdbId > 0) change("walkerlab_deleted_movies", i.tmdbId, on)
        if (kind == Kind.TV) {
            if (i.tvdbId > 0) change("walkerlab_deleted_series", i.tvdbId, on)
            (i.tmdbId.takeIf { it > 0 } ?: shows.value.entries.find { it.value.id == i.id }?.key)?.let { change("walkerlab_deleted_series_tmdb", it, on) }
        }
        deleted.value = readDeleted()
    }
    private fun undelete(type: String, tmdb: Int) { change(if (type == "movie") "walkerlab_deleted_movies" else "walkerlab_deleted_series_tmdb", tmdb, false); deleted.value = readDeleted() }

    // ---- Adding ----
    /** The title as Radarr or Sonarr know it, ready to add. */
    suspend fun match(type: String, tmdb: Int): J {
        if (type == "movie") return app.arr(Kind.MOVIE).orSay(Kind.MOVIE).lookup("tmdb:$tmdb").firstOrNull() ?: throw ApiError("Radarr couldn’t find this movie.")
        val tvdb = app.tmdb.detail("tv", tmdb).externalIds?.tvdbId ?: throw ApiError("This show couldn’t be matched to TheTVDB.")
        return app.arr(Kind.TV).orSay(Kind.TV).lookup("tvdb:$tvdb").firstOrNull() ?: throw ApiError("Sonarr couldn’t find this show.")
    }
    private fun Arr?.orSay(k: Kind) = this ?: throw ApiError("${k.label} isn’t set up yet. Add it in Settings.")

    fun lastProfile(kind: Kind): Int? = app.store["walkerlab_last_quality_profile_${kind.service}"]?.trim('"')?.toIntOrNull()
    fun rememberProfile(kind: Kind, id: Int) { app.store["walkerlab_last_quality_profile_${kind.service}"] = "$id" }

    /** Adds a title straight from its poster, with the usual choices, and starts looking for it. */
    suspend fun quickAdd(type: String, tmdb: Int, stream: Boolean) = coroutineScope {
        val kind = if (type == "movie") Kind.MOVIE else Kind.TV
        val arr = app.arr(kind).orSay(kind)
        val found = async { match(type, tmdb) }
        val profiles = async { arr.profiles() }
        val folders = async { arr.folders() }
        val tags = async { arr.tags() }
        val to = streaming.setup(tags.await(), folders.await())
        if (stream && to == null) throw ApiError("Streaming isn’t set up here: it needs a “stream” tag and a Streaming root folder.")
        val folder = if (stream) to!!.folder else streaming.keepFolders(folders.await()).firstOrNull() ?: throw ApiError("${kind.label} has no root folder yet.")
        val last = lastProfile(kind)
        val profile = (if (stream) bestProfile(profiles.await()) else last?.takeIf { id -> profiles.await().any { it.int("id") == id } }) ?: profiles.await().firstOrNull()?.int("id") ?: throw ApiError("${kind.label} has no quality profiles.")
        add(kind, found.await(), profile, folder, if (stream) listOf(to!!.tag) else emptyList())
        undelete(type, tmdb)
        if (!stream) rememberProfile(kind, profile)
    }

    /** Adds what a lookup found. `monitor` is which episodes or albums to look out for. */
    suspend fun add(kind: Kind, found: J, profile: Int, folder: String, tags: List<Int> = emptyList(), monitored: Boolean = true, search: Boolean = true, monitor: String = "all", availability: String = "released", metadata: Int? = null): J {
        val arr = app.arr(kind).orSay(kind)
        val common = arrayOf("qualityProfileId" to profile, "rootFolderPath" to folder, "monitored" to monitored)
        val made = arr.add(when (kind) {
            Kind.TV -> found.with(*common, "tags" to tags, "seasonFolder" to true, "addOptions" to obj("monitor" to monitor, "searchForMissingEpisodes" to search))
            Kind.MOVIE -> found.with(*common, "tags" to tags, "minimumAvailability" to availability, "addOptions" to obj("searchForMovie" to search))
            Kind.MUSIC -> found.with(*common, "metadataProfileId" to metadata, "addOptions" to obj("monitor" to monitor, "searchForMissingAlbums" to search))
        })
        runCatching { load(kind, fresh = true) }
        found.int("tmdbId")?.takeIf { kind == Kind.MOVIE }?.let { undelete("movie", it) }
        return made
    }
}
