package com.jaso1000.walkerlab

import com.jaso1000.walkerlab.data.*
import kotlinx.serialization.json.JsonElement
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/** Every service there is with made-up things in it, reached straight (http://…/sonarr) or through a made-up WalkerLab server. */
class FakeHome {
    val web = MockWebServer()
    /** What was asked: "sonarr GET /api/v3/series". */
    val asked = ConcurrentLinkedQueue<String>()
    val bodies = ConcurrentLinkedQueue<String>()
    /** What the made-up server has been told to keep, by path. */
    val kept = ConcurrentHashMap<String, String>()
    /** Nobody is streaming anything. */
    @Volatile var quiet = false
    @Volatile var down = emptySet<String>()
    private val today = LocalDate.now()
    private fun ago(days: Long) = Instant.now().minus(days, ChronoUnit.DAYS).toString()

    private fun img(i: Int) = listOf(obj("coverType" to "poster", "remoteUrl" to "https://image.tmdb.org/t/p/original/p$i.png"), obj("coverType" to "fanart", "remoteUrl" to "https://image.tmdb.org/t/p/original/b$i.png"))
    private val movies = NAMES.mapIndexed { i, n ->
        val have = i % 3 != 0
        obj("id" to i + 1, "tmdbId" to 1000 + i, "imdbId" to "tt$i", "title" to n, "sortTitle" to n.lowercase(), "year" to 2010 + i % 15, "certification" to listOf("M", "PG", "NR")[i % 3], "runtime" to 95 + i, "monitored" to (i % 4 != 0), "hasFile" to have, "movieFileId" to if (have) i + 1 else 0,
            "sizeOnDisk" to if (have) 4_000_000_000 + i * 300_000_000L else 0, "status" to if (i == 3) "inCinemas" else "released", "inCinemas" to if (i == 3) ago(20) else "2023-11-01T00:00:00Z", "qualityProfileId" to 1, "minimumAvailability" to "released", "rootFolderPath" to "/movies", "path" to if (i == 4) "/media/Streaming/Movies/$n" else "/movies/$n", "images" to img(i), "genres" to listOf("Drama", "Mystery"),
            "overview" to STORY, "ratings" to obj("imdb" to obj("value" to 7.4 - i * 0.1), "tmdb" to obj("value" to 7.2)), "studio" to if (i % 2 == 0) "Harbour Pictures" else "Copper Films", "popularity" to (i * 7 % 23) + 0.5, "originalLanguage" to obj("id" to 1, "name" to "English"), "added" to ago(i * 20L), "digitalRelease" to if (i == 3) Instant.now().plus(5, ChronoUnit.DAYS).toString() else "2024-06-01T00:00:00Z", "tags" to emptyList<Int>())
    }
    private val series = NAMES.mapIndexed { i, n ->
        val all = if (i % 2 == 0) 21 else 24
        obj("id" to i + 1, "tvdbId" to 2000 + i, "tmdbId" to 1000 + i, "imdbId" to "tt$i", "title" to n, "year" to 2008 + i % 16, "certification" to "TV-14", "status" to if (i % 2 == 0) "continuing" else "ended", "monitored" to true, "network" to "ABC", "runtime" to 45, "qualityProfileId" to 1, "rootFolderPath" to "/tv", "path" to "/tv/$n",
            "images" to img(i), "genres" to listOf("Comedy", "Crime"), "overview" to STORY, "ratings" to obj("value" to 8.1), "added" to ago(i * 20L), "firstAired" to "2008-02-02T00:00:00Z", "nextAiring" to if (i == 4) Instant.now().plus(3, ChronoUnit.DAYS).toString() else null, "tags" to emptyList<Int>(),
            "seasons" to (0..3).map { s -> obj("seasonNumber" to s, "monitored" to (s > 0), "statistics" to obj("episodeFileCount" to if (s == 0) 0 else if (s < 3) 8 else 5, "episodeCount" to if (s == 0) 0 else 8, "sizeOnDisk" to if (s == 0) 0 else 9_000_000_000)) },
            "statistics" to obj("episodeFileCount" to 21, "episodeCount" to all, "sizeOnDisk" to 27_000_000_000))
    }
    private val episodes = (1..3).flatMap { s -> EPISODES.mapIndexed { i, n ->
        val e = i + 1; val out = s < 3 || e < 7; val have = s < 3 || e < 6
        obj("id" to s * 100 + e, "seriesId" to 5, "seasonNumber" to s, "episodeNumber" to e, "title" to n, "overview" to STORY, "images" to listOf(obj("coverType" to "screenshot", "remoteUrl" to "https://image.tmdb.org/t/p/original/s$e.png")),
            "airDateUtc" to Instant.now().plus(if (out) -(60L - s * 10 - e) else e * 2L, ChronoUnit.DAYS).toString(), "hasFile" to have, "episodeFileId" to if (have) s * 100 + e else 0, "monitored" to true)
    } }
    private val artists = NAMES.take(12).mapIndexed { i, n -> obj("id" to i + 1, "foreignArtistId" to "a$i", "artistName" to n, "status" to "continuing", "artistType" to "Group", "monitored" to true, "qualityProfileId" to 1, "metadataProfileId" to 1, "path" to "/music/$n", "rootFolderPath" to "/music", "genres" to listOf("Folk"), "overview" to STORY, "images" to img(i), "ratings" to obj("value" to 7.9), "added" to ago(4), "statistics" to obj("trackFileCount" to 20, "trackCount" to if (i % 2 == 0) 20 else 30, "sizeOnDisk" to 900_000_000)) }
    private val albums = (1..4).map { i -> obj("id" to i, "artistId" to 5, "title" to listOf("First Light", "Harbour Songs", "The Long Way", "Winter Sessions")[i - 1], "releaseDate" to "${2012 + i * 3}-04-01T00:00:00Z", "monitored" to (i != 2), "images" to listOf(obj("coverType" to "cover", "remoteUrl" to "https://image.tmdb.org/t/p/original/p${i + 20}.png")), "artist" to artists[4], "statistics" to obj("trackFileCount" to if (i == 2) 0 else 10, "trackCount" to 10, "sizeOnDisk" to 220_000_000)) }
    private fun record(k: String, i: Int, event: String? = null) = obj("id" to 500 - i, "title" to "${NAMES[i].replace(' ', '.')}.1080p.WEB-DL", "sourceTitle" to NAMES[i], "eventType" to event, "date" to ago(i.toLong()), "downloadId" to "d$i", "size" to 4_000_000_000, "sizeleft" to 4_000_000_000 / (i + 2), "timeleft" to "00:12:4$i", "status" to "downloading",
        "trackedDownloadState" to if (i == 2) "importPending" else "downloading", "trackedDownloadStatus" to if (i == 2) "warning" else "ok", "statusMessages" to if (i == 2) listOf(obj("title" to "x", "messages" to listOf("Found archive file, might need to be extracted"))) else emptyList<J>(), "quality" to obj("quality" to obj("name" to "WEBDL-1080p")),
        "${k}Id" to i + 1, k to when (k) { "series" -> series[i]; "movie" -> movies[i]; else -> artists[i] }, "episode" to if (k == "series") episodes[i] else null, "album" to if (k == "artist") albums[i] else null)

    private fun arr(name: String, method: String, p: String, q: Map<String, String>): Any? {
        val k = if (name == "sonarr") "series" else if (name == "radarr") "movie" else "artist"
        val all = if (name == "sonarr") series else if (name == "radarr") movies else artists
        return when {
            p == "/$k" && method == "GET" -> all
            p == "/$k" -> all[4]
            p.startsWith("/$k/lookup") -> listOf(all[4].with("id" to null, "tmdbId" to 1090, "tvdbId" to 2099, "title" to "Brand New Thing", "artistName" to "Brand New Thing", "remotePoster" to "https://image.tmdb.org/t/p/original/p9.png"), all[5])
            p == "/$k/editor" -> obj()
            p.startsWith("/$k/") -> all[p.substringAfterLast('/').toInt() - 1]
            p == "/episode" -> episodes
            p == "/album" -> albums
            p.startsWith("/album/") -> albums[(p.substringAfterLast('/').toIntOrNull() ?: 1) - 1]
            p == "/track" -> (1..10).map { obj("id" to it, "absoluteTrackNumber" to it, "title" to "${EPISODES[it % 8]} (part $it)", "duration" to 180_000 + it * 9000, "hasFile" to (it != 7), "trackFileId" to if (it != 7) it else 0) }
            p == "/trackfile" -> (1..10).map { obj("id" to it, "size" to 22_000_000, "quality" to obj("quality" to obj("name" to "FLAC"))) }
            p == "/episodefile" -> episodes.filter { it.yes("hasFile") }.map { file(it.int("id")!!) }
            p.startsWith("/episodefile") || p.startsWith("/moviefile") -> file(1)
            p == "/qualityprofile" -> listOf(obj("id" to 1, "name" to "HD-1080p"), obj("id" to 2, "name" to "Ultra-HD"))
            p == "/metadataprofile" -> listOf(obj("id" to 1, "name" to "Standard"))
            p == "/rootfolder" -> listOf(obj("id" to 1, "path" to if (name == "sonarr") "/tv" else if (name == "radarr") "/movies" else "/music"), obj("id" to 2, "path" to "/media/Streaming/${if (name == "sonarr") "TV" else "Movies"}"))
            p == "/tag" -> listOf(obj("id" to 7, "label" to "stream"))
            p == "/system/status" -> obj("version" to "4.0.10")
            p == "/diskspace" -> listOf(obj("path" to "/media", "freeSpace" to 2_000_000_000_000, "totalSpace" to 8_000_000_000_000), obj("path" to "/", "freeSpace" to 9_000_000_000, "totalSpace" to 200_000_000_000))
            p == "/calendar" -> if (k == "series") (0..3).map { episodes[22 + it % 2].with("id" to 900 + it, "airDateUtc" to Instant.now().plus(it / 2 + 1L, ChronoUnit.DAYS).toString(), "series" to series[it], "seriesId" to it + 1) } else if (k == "movie") (0..2).map { movies[it].with("digitalRelease" to "${today.plusDays(it * 3L)}T00:00:00Z") } else listOf(albums[0].with("releaseDate" to "${today.plusDays(5)}T00:00:00Z"))
            p == "/queue" -> obj("records" to (0..2).map { record(k, it) })
            p == "/history" -> obj("records" to (0..9).map { record(k, it % 3, if (it % 3 == 0) "grabbed" else if (k == "artist") "trackFileImported" else "downloadFolderImported").with("id" to newest - it) })
            p == "/manualimport" -> listOf(obj("id" to 1, "path" to "/dl/a.mkv", "name" to "Harbour.Lights.S03E06.mkv", "folderName" to "a", "size" to 2_000_000_000, k to all[4], "seasonNumber" to 3, "episodes" to listOf(episodes[21]), "quality" to obj("quality" to obj("id" to 3, "name" to "WEBDL-1080p"), "revision" to obj("version" to 1)), "languages" to listOf(obj("id" to 1, "name" to "English"))), obj("id" to 2, "path" to "/dl/sample.mkv", "name" to "sample.mkv", "size" to 20_000_000, "quality" to obj("quality" to obj("name" to "Unknown")), "rejections" to listOf(obj("reason" to "Sample"))))
            p == "/qualitydefinition" -> listOf(obj("id" to 1, "title" to "WEBDL-1080p", "quality" to obj("id" to 3, "name" to "WEBDL-1080p")), obj("id" to 2, "title" to "Bluray-2160p", "quality" to obj("id" to 19, "name" to "Bluray-2160p")))
            p == "/release" && method == "GET" -> (0..7).map { obj("guid" to "g$it", "title" to "${NAMES[4].replace(' ', '.')}.S03.1080p.WEB-DL.DDP5.1.H.264-GROUP$it", "indexerId" to 1, "indexer" to "Some Indexer", "size" to 9_000_000_000 + it * 700_000_000L, "age" to it * 3, "rejected" to (it % 3 == 2), "rejections" to if (it % 3 == 2) listOf("Existing file on disk is of equal or higher preference") else emptyList<String>(), "quality" to obj("quality" to obj("name" to "WEBDL-1080p"))) }
            else -> obj()
        }
    }
    private fun file(id: Int) = obj("id" to id, "relativePath" to "Season 3/File.mkv", "size" to 2_100_000_000, "dateAdded" to ago(3), "quality" to obj("quality" to obj("name" to "WEBDL-1080p")),
        "mediaInfo" to obj("resolution" to "1920x1080", "videoCodec" to "x265", "videoBitDepth" to 10, "videoBitrate" to 8_200_000, "videoFps" to 23.976, "videoDynamicRangeType" to "HDR10", "audioCodec" to "EAC3", "audioChannels" to 5.1, "audioBitrate" to 640_000, "audioStreamCount" to 2, "audioLanguages" to "eng/fre", "subtitles" to "eng"))
    /** The number of the newest thing in every history. */
    @Volatile var newest = 100

    private fun item(i: Int, tv: Boolean) = obj("id" to 1000 + i, "media_type" to if (tv) "tv" else "movie", (if (tv) "name" else "title") to NAMES[i % NAMES.size], (if (tv) "first_air_date" else "release_date") to "2024-02-02", "poster_path" to "/p$i.png", "backdrop_path" to "/b$i.png", "vote_average" to 7.2, "overview" to STORY, "genre_ids" to listOf(18))
    private fun tmdb(p: String, page: Int): Any? {
        val tv = "/tv" in p
        return when {
            Regex("/(movie|tv)/\\d+").matches(p) -> item(p.substringAfterLast('/').toInt() - 1000, tv).with(
                "genres" to listOf(obj("id" to 18, "name" to "Drama"), obj("id" to 9648, "name" to "Mystery")), "runtime" to 118, "status" to "Released", "imdb_id" to "tt9", "external_ids" to obj("imdb_id" to "tt9", "tvdb_id" to 2004), "number_of_seasons" to 3, "original_language" to "en",
                "release_dates" to obj("results" to listOf(obj("iso_3166_1" to "US", "release_dates" to listOf(obj("type" to 3, "certification" to "PG-13", "release_date" to "2024-02-02T00:00:00Z"), obj("type" to 4, "release_date" to "2024-04-02T00:00:00Z"))))), "content_ratings" to obj("results" to listOf(obj("iso_3166_1" to "US", "rating" to "TV-14"))),
                (if (tv) "aggregate_credits" else "credits") to obj("cast" to (1..9).map { obj("id" to it, "name" to "Actor $it", "character" to "Part $it", "profile_path" to "/p${30 - it}.png") }, "crew" to listOf(obj("id" to 50, "name" to "Dana Director", "job" to "Director"))), "production_companies" to listOf(obj("id" to 1, "name" to "Harbour Pictures")), "networks" to listOf(obj("id" to 2, "name" to "ABC")),
                "keywords" to obj((if (tv) "results" else "keywords") to listOf(obj("id" to 1, "name" to "friendship"), obj("id" to 2, "name" to "small town"))), "watch/providers" to obj("results" to obj("US" to obj("flatrate" to listOf(obj("provider_id" to 8, "provider_name" to "Streamer", "logo_path" to "/n1.png"))))), "images" to obj("logos" to emptyList<J>(), "posters" to listOf(obj("file_path" to "/p1.png"), obj("file_path" to "/p2.png")), "backdrops" to emptyList<J>()),
            )
            p.startsWith("/genre") -> obj("genres" to listOf(obj("id" to 18, "name" to "Drama"), obj("id" to 35, "name" to "Comedy"), obj("id" to 28, "name" to "Action")))
            p.startsWith("/watch/providers/regions") -> obj("results" to listOf(obj("iso_3166_1" to "AU", "english_name" to "Australia"), obj("iso_3166_1" to "US", "english_name" to "United States")))
            p.startsWith("/watch/providers") -> obj("results" to listOf(obj("provider_id" to 8, "provider_name" to "Streamer", "logo_path" to "/n1.png", "display_priority" to 1), obj("provider_id" to 9, "provider_name" to "Prime Time", "logo_path" to "/n2.png", "display_priority" to 2)))
            p.contains("combined_credits") -> obj("cast" to (0..12).map { item(it, false).with("character" to "Someone") }, "crew" to emptyList<J>())
            p.endsWith("/images") -> obj("profiles" to listOf(obj("file_path" to "/p3.png")), "posters" to listOf(obj("file_path" to "/p1.png"), obj("file_path" to "/p2.png")), "logos" to emptyList<J>())
            p.startsWith("/person/") -> obj("id" to 5, "name" to "Alex Actor", "biography" to "Born somewhere, acted in things.", "known_for_department" to "Acting", "profile_path" to "/p7.png")
            p.startsWith("/find") -> obj("tv_results" to emptyList<J>())
            p.startsWith("/company/") -> obj("id" to 1, "name" to "Studio", "logo_path" to "/n3.png")
            p == "/authentication" -> obj("success" to true)
            else -> obj("page" to page, "total_pages" to 3, "results" to (0 until 20).map { item((it + page * 3) % NAMES.size, tv || (it % 3 == 0 && "movie" !in p)) })
        }
    }

    /** What a service answers. */
    fun service(name: String, method: String, path: String, q: Map<String, String>, body: JsonElement?): Any? {
        asked += "$name $method $path"; if (body != null) bodies += "$name $path $body"
        val gb = 1_000_000_000L
        return when (name) {
            "sonarr", "radarr", "lidarr" -> arr(name, method, path.replace(Regex("^/api/v\\d"), ""), q)
            "tmdb" -> tmdb(path.removePrefix("/3"), q["page"]?.toIntOrNull() ?: 1)
            "omdb" -> obj("imdbRating" to "7.4", "Ratings" to listOf(obj("Source" to "Rotten Tomatoes", "Value" to "91%"), obj("Source" to "Metacritic", "Value" to "77/100")))
            "lastfm" -> when (q["method"]) {
                "artist.getInfo" -> obj("artist" to obj("name" to q["artist"], "stats" to obj("listeners" to "1204551"), "tags" to obj("tag" to listOf(obj("name" to "folk"), obj("name" to "indie"))), "bio" to obj("summary" to "$STORY <a href=\"x\">Read more on Last.fm</a>")))
                "artist.getSimilar" -> obj("similarartists" to obj("artist" to NAMES.take(8).map { obj("name" to it) }))
                "artist.getTopTracks" -> obj("toptracks" to obj("track" to EPISODES.map { obj("name" to it, "listeners" to "51234") }))
                "chart.getTopTags" -> obj("tags" to obj("tag" to listOf("rock", "jazz", "folk", "metal").map { obj("name" to it) }))
                "artist.search" -> obj("results" to obj("artistmatches" to obj("artist" to NAMES.take(9).map { obj("name" to it) })))
                else -> obj("artists" to obj("artist" to NAMES.take(20).map { obj("name" to it) }), "topartists" to obj("artist" to NAMES.take(20).map { obj("name" to it) }))
            }
            "sabnzbd" -> when (q["mode"]) {
                "queue" -> obj("queue" to obj("paused" to false, "speed" to "42.3 M", "timeleft" to "0:21:10", "sizeleft" to "18.2 GB", "slots" to (0..3).map { obj("nzo_id" to "n$it", "index" to it, "filename" to "${NAMES[it].replace(' ', '.')}.S01E0$it.1080p.WEB-DL", "status" to if (it == 0) "Downloading" else if (it == 2) "Paused" else "Queued", "percentage" to if (it == 0) "46" else "0", "timeleft" to "0:0$it:20", "size" to "4.1 GB", "sizeleft" to "2.2 GB") }))
                "history" -> obj("history" to obj("slots" to (0..4).map { obj("nzo_id" to "h$it", "name" to NAMES[it], "status" to if (it == 1) "Failed" else "Completed", "size" to "3.9 GB", "storage" to "/downloads/${NAMES[it]}", "fail_message" to if (it == 1) "Not enough repair blocks" else "") }))
                else -> obj("status" to true)
            }
            "nzbget" -> obj("result" to when (body.str("method")) { "status" -> obj("DownloadRate" to 21_000_000, "DownloadPaused" to false, "RemainingSizeMB" to 5200); "listgroups" -> listOf(obj("NZBID" to 4, "NZBName" to NAMES[2], "Status" to "DOWNLOADING", "FileSizeMB" to 8000, "RemainingSizeMB" to 5200)); "history" -> listOf(obj("NZBID" to 3, "Name" to NAMES[3], "Status" to "SUCCESS/ALL", "FileSizeMB" to 4000, "DestDir" to "/dl")); else -> true })
            "qbittorrent" -> if (path.endsWith("/info")) (0..5).map { obj("hash" to "h$it", "name" to "${NAMES[it]} 1080p", "size" to 3 * gb + it * gb, "progress" to if (it < 2) 0.4 + it * 0.2 else 1.0, "dlspeed" to if (it < 2) 5_200_000 else 0, "upspeed" to it * 40_000, "ratio" to it * 0.7, "eta" to if (it < 2) 940 else 8640000, "state" to listOf("downloading", "stalledDL", "uploading", "pausedUP", "error", "stalledUP")[it]) } else "Ok."
            "transmission" -> obj("result" to "success", "arguments" to obj("torrents" to listOf(obj("id" to 1, "name" to NAMES[1], "status" to 4, "percentDone" to 0.3, "rateDownload" to 900_000, "rateUpload" to 0, "sizeWhenDone" to gb, "uploadRatio" to 0.1, "eta" to 600, "error" to 0))))
            "overseerr" -> if (path.startsWith("/api/v1/request")) obj("results" to if (q["skip"] == "0") (0..5).map { obj("id" to newest - it, "status" to if (q["filter"] == "pending") 1 else 2, "type" to if (it % 2 == 0) "movie" else "tv", "createdAt" to ago(it.toLong()), "media" to obj("tmdbId" to 1000 + it, "status" to 2 + it % 4), "requestedBy" to obj("displayName" to listOf("Sam", "Alex", "Robin")[it % 3])) } else emptyList<J>())
                else path.substringAfterLast('/').toIntOrNull()?.let { obj("title" to NAMES[it - 1000], "posterPath" to "/p${it - 1000}.png") } ?: obj("id" to 1)
            "tautulli" -> obj("response" to obj("result" to "success", "data" to when (q["cmd"]) {
                "get_activity" -> obj("total_bandwidth" to 24000, "sessions" to (0..1).map { obj("session_key" to "$it", "full_title" to "${NAMES[it + 2]} - ${EPISODES[it]}", "friendly_name" to listOf("Sam", "Alex")[it], "player" to "Living Room TV", "state" to listOf("playing", "paused")[it], "progress_percent" to 30 + it * 25, "transcode_decision" to listOf("direct play", "transcode")[it], "video_resolution" to "1080", "video_codec" to "hevc", "audio_codec" to "eac3", "stream_video_resolution" to "720", "stream_video_codec" to "h264", "stream_audio_codec" to "aac", "thumb" to "/t$it", "rating_key" to "$it") })
                "get_users_table" -> obj("data" to listOf("Sam", "Alex", "Robin").mapIndexed { i, n -> obj("user_id" to i + 1, "friendly_name" to n, "plays" to 412 - i * 100, "duration" to 1_000_000 - i * 200_000) })
                "get_history" -> obj("data" to if (q["start"] == "0") (0..9).map { obj("row_id" to it, "full_title" to "${NAMES[it]} - ${EPISODES[it % 8]}", "friendly_name" to "Sam", "player" to "Phone", "date" to Instant.now().epochSecond - it * 40000, "play_duration" to 2500, "percent_complete" to 90 - it, "thumb" to "/t$it") } else emptyList<J>())
                "get_home_stats" -> listOf("top_tv", "popular_movies", "top_users", "most_concurrent").map { s -> obj("stat_id" to s, "rows" to (0..4).map { obj("title" to NAMES[it + 3], "friendly_name" to "Person $it", "total_plays" to 40 - it * 6, "users_watched" to 5 - it, "thumb" to "/t$it") }) }
                else -> (if (q["cmd"] == "get_plays_by_dayofweek") listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday") else if (q["cmd"] == "get_plays_by_date") (0..29).map { "${today.minusDays(29L - it)}" } else (0..11).map { "Month $it" }).let { c -> obj("categories" to c, "series" to listOf(obj("name" to "TV", "data" to c.indices.map { (it * 7) % 11 }), obj("name" to "Movies", "data" to c.indices.map { (it * 5) % 6 }))) }
            }))
            "portainer" -> when {
                path == "/api/endpoints" -> listOf(obj("Id" to 2, "Name" to "local"))
                path.endsWith("/containers/json") -> containers
                path == "/api/stacks" -> listOf(obj("Id" to 1, "Name" to "media", "Type" to 2, "Status" to 1, "EndpointId" to 2), obj("Id" to 2, "Name" to "old", "Type" to 2, "Status" to 2, "EndpointId" to 2))
                path.endsWith("/json") -> obj("Id" to "c1", "Name" to "/sonarr", "Config" to obj("Image" to "linuxserver/sonarr:latest"), "HostConfig" to obj("Memory" to 0), "State" to obj("Running" to true), "NetworkSettings" to obj("Networks" to obj("media" to obj())))
                path.endsWith("/containers/create") -> if ("create" in down) null else obj("Id" to "c-new")
                else -> obj()
            }
            "infinidysk" -> when (path.removePrefix("/api/v1/")) {
                "status" -> obj("version" to "1.9.0", "started_ms" to System.currentTimeMillis() - 90_000_000, "mount" to obj("mounted" to true), "disk_cache" to obj("used_bytes" to 12 * gb, "limit_bytes" to 50 * gb))
                "live" -> obj("fetch_bps" to 6_000_000, "reads" to if (quiet) emptyList<J>() else listOf(obj("id" to 1, "path" to "/m/Harbour.Lights.2024.1080p.mkv", "bps" to 5_000_000, "position" to 3 * gb, "size" to 9 * gb, "stalls" to 1, "seeks" to 2)), "providers" to listOf(obj("key" to "p", "name" to "Some Provider", "live" to 20, "max_connections" to 50, "bps" to 6_000_000)), "imports" to emptyList<J>())
                "overview" -> obj("totals" to totals, "lifetime" to totals, "reads" to listOf(obj("path" to "/m/Copper.Lane.mkv", "opened_at" to System.currentTimeMillis() - 7_200_000, "size" to 8 * gb, "served" to 8 * gb, "stalls" to 0, "first_byte_ms" to 1400)))
                "providers/status" -> listOf(obj("id" to "p", "state" to "connected"))
                "health/summary" -> listOf(obj("state" to "healthy", "files" to 40), obj("state" to "degraded", "files" to 1))
                "health/action-needed" -> obj("files" to emptyList<J>(), "total" to 0)
                else -> emptyList<J>()
            }
            else -> obj()
        }
    }
    private val totals = obj("served" to 80_000_000_000, "fetched" to 84_000_000_000, "reads" to 14, "stalls" to 2, "stall_ms" to 3400, "first_byte_ms_avg" to 1500, "peak_fetch_bps" to 30_000_000, "imports" to 9, "import_failures" to 1)
    private val containers = listOf("sonarr", "radarr", "plex", "old-thing").mapIndexed { i, n -> obj("Id" to "c${i + 1}", "Names" to listOf("/$n"), "Image" to "linuxserver/$n:latest", "State" to if (i == 3) "exited" else "running", "Status" to if (i == 3) "Exited (0) 3 days ago" else if (i == 0) "Up 2 days (healthy)" else "Up 2 days", "Created" to 1_760_000_000 + i, "Labels" to if (i < 3) obj("com.docker.compose.project" to "media") else obj(), "Ports" to listOf(obj("PublicPort" to 8989 + i, "PrivatePort" to 8989)), "NetworkSettings" to obj("Networks" to obj("media" to obj("IPAddress" to "172.18.0.${i + 2}")))) }

    private fun reply(v: Any?) = if (v == null) MockResponse().setResponseCode(500).setBody("""{"message":"It didn’t work"}""") else MockResponse().setHeader("Content-Type", "application/json").setBody(if (v is String) v else toJson(v).toString())

    private fun server(r: RecordedRequest, path: String, body: String): MockResponse {
        if (r.method == "PUT") kept[path] = body
        val mine = kept[path]
        if (path == "/api/auth/login") return MockResponse().setHeader("Content-Type", "application/json").setBody(if (body.contains("right-one")) """{"username":"sam","role":"admin","sessionId":"abc","imageToken":"pic"}""" else "").setResponseCode(if (body.contains("right-one")) 200 else 401)
        if (path.startsWith("/api/proxy/")) {
            val j = parse(body)
            val name = path.substringAfterLast('/')
            val v = service(name, j.str("method") ?: "GET", j.str("path") ?: "", (j.at("params") as? J).orEmpty().keys.associateWith { k -> j.at("params").str(k) ?: "" }, j.at("body"))
            // The server unwraps these two itself.
            return reply(when (name) { "tautulli" -> (v as J).at("response").at("data"); "nzbget" -> (v as J).at("result"); "transmission" -> (v as J).at("arguments"); else -> v })
        }
        return reply(when {
            path == "/api/auth/session" -> obj("username" to "sam", "role" to "admin")
            path == "/api/auth/users" -> listOf(obj("id" to "a", "username" to "sam", "role" to "admin"), obj("id" to "b", "username" to "alex", "role" to "user"))
            path == "/api/profiles" -> mine ?: listOf(obj("id" to "default", "name" to "Home Lab"), obj("id" to "p2", "name" to "Holiday House"))
            path == "/api/profiles/active" -> mine ?: obj("id" to "default")
            path.startsWith("/api/config/") -> obj("isConfigured" to true, "hasApiKey" to true, "baseUrl" to "http://10.0.0.9:1234", "apiKey" to "")
            path.startsWith("/api/service-enabled/") -> mine ?: obj("infinidysk" to true)
            path.startsWith("/api/tab-order/") -> mine ?: obj("order" to emptyList<String>())
            path.startsWith("/api/section-names/") -> mine ?: obj()
            path.startsWith("/api/startup-screen/") -> mine ?: obj("id" to "tvShows")
            path.startsWith("/api/wheels/") -> emptyList<J>()
            path.startsWith("/api/itunes/") -> obj("results" to emptyList<J>())
            else -> obj()
        })
    }

    fun start() {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val path = r.requestUrl!!.encodedPath; val body = r.body.readUtf8()
                return try {
                    if (path.startsWith("/api/")) server(r, path, body)
                    else {
                        val name = path.substring(1).substringBefore('/')
                        if (name in down) MockResponse().setResponseCode(503)
                        else reply(service(name, r.method!!, path.removePrefix("/$name"), r.requestUrl!!.let { u -> u.queryParameterNames.associateWith { u.queryParameter(it) ?: "" } }, parse(body)))
                    }
                } catch (e: Exception) { e.printStackTrace(); MockResponse().setResponseCode(500).setBody("$e") }
            }
        }
        web.start()
    }

    /** Services with an address of their own on the internet are answered from here too. */
    fun catchAll() {
        Http.client = Http.client.newBuilder().cache(null).addInterceptor(Interceptor { chain ->
            val u = chain.request().url
            if (u.host == web.hostName || u.host == "localhost" || u.host == "127.0.0.1") return@Interceptor chain.proceed(chain.request())
            val name = when { "themoviedb" in u.host -> "tmdb"; "omdbapi" in u.host -> "omdb"; "audioscrobbler" in u.host -> "lastfm"; else -> "" }
            val v = if (name.isEmpty()) obj("results" to emptyList<J>()) else service(name, chain.request().method, u.encodedPath, u.queryParameterNames.associateWith { u.queryParameter(it) ?: "" }, null)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(toJson(v).toString().toResponseBody("application/json".toMediaType())).build()
        }).build()
    }
    fun config(name: String) = ServiceConfig(if (serviceMeta(name).port == null) "" else web.url("/$name").toString().trimEnd('/'), "key", "sam", "pw")

    companion object {
        const val STORY = "Two old friends come home to settle a debt and find the town has changed more than they have. By the time the ferry stops running for the winter, neither of them is sure which side of the harbour they belong on, and someone has been reading their letters. What follows is a slow unpicking of every promise they made the summer they left, told over nine cold weeks."
        val NAMES = "Alder Road,Amber Skies,Blackwater,Bright Harbour,Cold Signal,Copper Lane,Dark Meridian,Distant Shores,Ember Falls,Ferry Town,Glass Garden,Golden Hour,Hollow Pines,Iron Coast,Jade River,Kestrel,Last Lantern,Long Winter,Midnight Ferry,North Point,Old Bridges,Paper Moon,Quiet Hours,Red Canyon,Salt & Stone,Silver Lake,The Far Side,The Orchard,Under Glass,Velvet Road,West Wind,Yellow Door,Zero Mile,101 Nights,A Loose End,Bell Tower,Cinder Street,Drift,Echo Bay,Fallow,Green Mile End,High Water".split(",")
        val EPISODES = listOf("Low Tide", "The Keeper", "Northbound", "Static", "Two Lights", "Undertow", "Slack Water", "High Tide")
    }
}
