package com.jaso1000.walkerlab.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** Sonarr, Radarr and Lidarr are near enough the same program: this is where they differ. */
enum class Kind(val service: String, val section: String, val api: String, val one: String, val word: String, val many: String, val tmdb: String) {
    TV("sonarr", "tvShows", "/api/v3", "series", "show", "shows", "tv"),
    MOVIE("radarr", "movies", "/api/v3", "movie", "movie", "movies", "movie"),
    MUSIC("lidarr", "music", "/api/v1", "artist", "artist", "artists", "");

    val label get() = serviceMeta(service).label
    val ids get() = "${one}Ids"
    /** What a file belongs to: an episode, a movie or a track. */
    val file get() = when (this) { TV -> "episodefile"; MOVIE -> "moviefile"; MUSIC -> "trackfile" }
}

@Serializable
data class Art(val coverType: String = "", val remoteUrl: String? = null, val url: String? = null, val extension: String? = null)

@Serializable
data class Counts(val episodeFileCount: Int = 0, val episodeCount: Int = 0, val trackFileCount: Int = 0, val trackCount: Int = 0, val sizeOnDisk: Long = 0)

/** A show, movie or artist in the library: only what lists need, as there can be thousands. */
@Serializable
data class LibItem(
    val id: Int, val title: String = "", val artistName: String? = null, val year: Int = 0, val status: String? = null, val added: String? = null,
    val monitored: Boolean = false, val qualityProfileId: Int = 0, val tags: List<Int> = emptyList(), val path: String? = null, val rootFolderPath: String? = null,
    val genres: List<String> = emptyList(), val images: List<Art> = emptyList(), val ratings: JsonElement? = null, val statistics: Counts? = null,
    val hasFile: Boolean = false, val sizeOnDisk: Long = 0, val tmdbId: Int = 0, val tvdbId: Int = 0, val nextAiring: String? = null,
    val digitalRelease: String? = null, val physicalRelease: String? = null, val inCinemas: String? = null,
    val popularity: Double? = null, val studio: String? = null,
) {
    val name get() = artistName ?: title
    val have get() = statistics?.let { it.episodeFileCount + it.trackFileCount } ?: 0
    val total get() = statistics?.let { it.episodeCount + it.trackCount } ?: 0
    val size get() = statistics?.sizeOnDisk?.takeIf { it > 0 } ?: sizeOnDisk
    fun missing(k: Kind) = if (k == Kind.MOVIE) !hasFile else statistics == null || have < total
    /** The score it's known by: IMDb's for movies, the service's own otherwise. */
    val rating: Double? get() = (ratings.at("imdb").dbl("value") ?: ratings.at("tmdb").dbl("value") ?: ratings.dbl("value"))?.takeIf { it > 0 }
}

/** Sonarr, Radarr or Lidarr. */
class Arr(val kind: Kind, val svc: Svc) {
    private val v = kind.api
    private suspend fun get(path: String, vararg p: Pair<String, Any?>) = svc.get("$v/$path", *p)

    suspend fun library(): List<LibItem> = json.decodeFromString(svc.text("$v/${kind.one}"))
    suspend fun item(id: Int): J = get("${kind.one}/$id") as J
    suspend fun update(item: J): J = svc.put("$v/${kind.one}/${item.int("id")}", item) as? J ?: item
    suspend fun monitor(ids: List<Int>, on: Boolean) { svc.put("$v/${kind.one}/editor", obj(kind.ids to ids, "monitored" to on)) }
    suspend fun remove(id: Int, files: Boolean) { svc.delete("$v/${kind.one}/$id", null, "deleteFiles" to files) }
    suspend fun lookup(term: String): List<J> = get("${kind.one}/lookup", "term" to term).objects()

    suspend fun profiles() = get("qualityprofile").objects()
    suspend fun metadataProfiles() = if (kind == Kind.MUSIC) get("metadataprofile").objects() else emptyList()
    suspend fun folders() = get("rootfolder").objects()
    suspend fun tags() = if (kind == Kind.MUSIC) emptyList() else get("tag").objects()
    suspend fun version() = get("system/status").str("version")
    suspend fun disks() = get("diskspace").objects()

    // Episodes, albums and tracks
    suspend fun episodes(series: Int) = get("episode", "seriesId" to series, "includeImages" to true).objects()
    /** What each episode's file is, by the file's number. */
    suspend fun episodeFiles(series: Int) = get("episodefile", "seriesId" to series).objects().associateBy { it.int("id") }
    suspend fun monitorEpisodes(ids: List<Int>, on: Boolean) { svc.put("$v/episode/monitor", obj("episodeIds" to ids, "monitored" to on)) }
    suspend fun albums(artist: Int) = get("album", "artistId" to artist).objects()
    suspend fun album(id: Int) = get("album/$id") as J
    suspend fun monitorAlbums(ids: List<Int>, on: Boolean) { svc.put("$v/album/monitor", obj("albumIds" to ids, "monitored" to on)) }
    suspend fun tracks(album: Int) = get("track", "albumId" to album).objects()
    suspend fun trackFiles(album: Int) = get("trackfile", "albumId" to album).objects()
    suspend fun file(id: Int) = get("${kind.file}/$id") as J
    suspend fun deleteFile(id: Int) { svc.delete("$v/${kind.file}/$id") }
    suspend fun deleteFiles(ids: List<Int>) {
        if (ids.isEmpty()) return
        if (kind == Kind.MOVIE) ids.forEach { deleteFile(it) }
        else svc.delete("$v/${kind.file}/bulk", obj((if (kind == Kind.TV) "episodeFileIds" else "trackFileIds") to ids))
    }

    // Commands
    suspend fun command(name: String, vararg p: Pair<String, Any?>) { svc.post("$v/command", obj("name" to name, *p)) }
    suspend fun refreshAll() = command(when (kind) { Kind.TV -> "RefreshSeries"; Kind.MOVIE -> "RefreshMovie"; Kind.MUSIC -> "RefreshArtist" })
    suspend fun searchMissing() = command(when (kind) { Kind.TV -> "MissingEpisodeSearch"; Kind.MOVIE -> "MissingMoviesSearch"; Kind.MUSIC -> "MissingAlbumSearch" })
    suspend fun search(id: Int) = when (kind) { Kind.TV -> command("SeriesSearch", "seriesId" to id); Kind.MOVIE -> command("MoviesSearch", "movieIds" to listOf(id)); Kind.MUSIC -> command("ArtistSearch", "artistId" to id) }
    suspend fun searchSeason(series: Int, season: Int) = command("SeasonSearch", "seriesId" to series, "seasonNumber" to season)
    suspend fun searchEpisodes(ids: List<Int>) = command("EpisodeSearch", "episodeIds" to ids)
    suspend fun searchAlbums(ids: List<Int>) = command("AlbumSearch", "albumIds" to ids)

    // What's coming, happening and happened
    private val includes: Array<Pair<String, Any?>> get() = when (kind) {
        Kind.TV -> arrayOf("includeSeries" to true, "includeEpisode" to true)
        Kind.MOVIE -> arrayOf("includeMovie" to true)
        Kind.MUSIC -> arrayOf("includeArtist" to true, "includeAlbum" to true)
    }
    suspend fun calendar(from: String, to: String) = get("calendar", "start" to from, "end" to to, *includes.take(1).toTypedArray()).objects()
    suspend fun queue() = get("queue", *includes, "pageSize" to 250).list("records")
    suspend fun history(n: Int = 50) = get("history", "page" to 1, "pageSize" to n, "sortKey" to "date", "sortDirection" to "descending", *includes).list("records")
    suspend fun removeQueued(id: Int, blocklist: Boolean) { svc.delete("$v/queue/$id", null, "removeFromClient" to true, "blocklist" to blocklist, "skipRedownload" to false) }
    suspend fun imports(downloadId: String) = get("manualimport", "downloadId" to downloadId, "filterExistingFiles" to true).objects()
    suspend fun qualities() = get("qualitydefinition").objects()

    // Releases
    suspend fun releases(p: Map<String, Int>) = get("release", *p.toList().toTypedArray()).objects()
    suspend fun grab(r: J) { svc.post("$v/release", obj("guid" to r.str("guid"), "indexerId" to r.int("indexerId"))) }

    suspend fun add(body: J): J = svc.post("$v/${kind.one}", body) as J

    /** A picture that can be loaded as it is. Lidarr keeps its own; the others know where theirs came from. */
    fun picture(images: List<Art>, type: String, id: Int, of: String = "artist", size: Int = 500): String? {
        val i = images.find { it.coverType == type } ?: (if (kind == Kind.MUSIC && type == "poster") images.firstOrNull() else null) ?: return null
        i.remoteUrl?.takeIf { it.startsWith("http") }?.let { return it }
        if (kind != Kind.MUSIC) return null
        val ext = i.extension ?: i.url?.substringBefore('?')?.substringAfterLast('.', "")?.let { ".$it" } ?: ".jpg"
        val file = "${i.coverType}-$size$ext"
        return svc.server?.image("/api/image-proxy/${svc.profile}/lidarr", "entityType" to of, "entityId" to "$id", "filename" to file)
            ?: "${svc.config.base}/api/v1/mediacover/$of/$id/$file?apikey=${svc.config.apiKey}"
    }
}

fun J.art(): List<Art> = list("images").map { Art(it.str("coverType") ?: "", it.str("remoteUrl"), it.str("url"), it.str("extension")) }

/** A smaller copy of a picture where its site has one. */
fun sized(url: String?, tmdb: String, thumb: Boolean = false): String? = when {
    url == null -> null
    "image.tmdb.org/t/p/original/" in url -> url.replace("/t/p/original/", "/t/p/$tmdb/")
    thumb && "artworks.thetvdb.com/" in url && url.endsWith(".jpg") && !url.endsWith("_t.jpg") -> url.dropLast(4) + "_t.jpg"
    else -> url
}
private fun List<Art>.remote(type: String) = find { it.coverType == type }?.remoteUrl?.takeIf { it.startsWith("http") }
fun List<Art>.poster() = sized(remote("poster"), "w342", true)
fun List<Art>.backdrop() = sized(remote("fanart") ?: remote("poster"), "w1280")
fun List<Art>.logo() = sized(remote("clearlogo"), "w500")
fun List<Art>.still() = sized(remote("screenshot"), "w300", true)

// ---- Streaming instead of downloading (only while InfiniDysk is on) ----
private val STREAM_FOLDER = Regex("(^|[\\\\/])stream(ing)?([\\\\/]|$)", RegexOption.IGNORE_CASE)

/** How streamed titles are told apart: a “stream” tag and a Streaming root folder. */
data class StreamSetup(val tag: Int, val folder: String)

class Streaming(val on: Boolean) {
    fun isFolder(path: String?) = on && path != null && STREAM_FOLDER.containsMatchIn(path)
    fun tag(tags: List<J>) = tags.find { it.str("label").equals("stream", true) }?.int("id")
    fun setup(tags: List<J>, folders: List<J>): StreamSetup? {
        val f = folders.firstNotNullOfOrNull { x -> x.str("path")?.takeIf(::isFolder) } ?: return null
        return tag(tags)?.let { StreamSetup(it, f) }
    }
    fun keepFolders(folders: List<J>) = folders.mapNotNull { it.str("path") }.filterNot(::isFolder)
    fun has(path: String?, root: String?, itemTags: List<Int>, tags: List<J>) = isFolder(path) || isFolder(root) || (on && tag(tags)?.let { it in itemTags } == true)
}

private val SOURCES = mapOf("blurayraw" to 6, "bluray" to 5, "web" to 4, "webrip" to 3, "television" to 2, "televisionraw" to 2, "tv" to 2, "dvd" to 1)
private fun score(q: J): Int {
    val mod = q.str("modifier")?.lowercase()
    if (mod == "brdisk" || mod == "rawhd") return -1
    return (q.int("resolution") ?: 0) * 10 + if (mod == "remux") 6 else SOURCES[q.str("source")?.lowercase()] ?: 0
}
private fun qualitiesIn(i: J): List<J> = (i.at("quality") as? JsonObject)?.let { listOf(it) } ?: i.list("items").flatMap(::qualitiesIn)

/** The profile that goes for the best picture, for streaming, where size on disk doesn't matter. */
fun bestProfile(profiles: List<J>): Int? = profiles.maxWithOrNull(
    compareBy<J>(
        { p -> p.list("items").filter { it.yes("allowed") }.flatMap(::qualitiesIn).maxOfOrNull(::score) ?: -1 },
        { p -> p.list("items").find { (it.at("quality").int("id") ?: it.int("id")) == p.int("cutoff") }?.let { c -> qualitiesIn(c).maxOfOrNull(::score) } ?: -1 },
        { p -> p.list("items").filter { it.yes("allowed") }.flatMap(::qualitiesIn).count { score(it) >= 0 } },
    ).thenComparing { a, b -> profiles.indexOf(b).compareTo(profiles.indexOf(a)) }, // the first of equals
)?.int("id")
