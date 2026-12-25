package com.jaso1000.walkerlab.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** TMDB image sizes picked for how big they're drawn (like Wholphin asking Jellyfin for the layout size). */
object Img {
    private const val BASE = "https://image.tmdb.org/t/p"
    /** Pictures from elsewhere are whole addresses already. */
    private fun at(size: String, p: String) = if (p.startsWith("http")) p else "$BASE/$size$p"
    fun poster(p: String?) = p?.let { at("w342", it) }
    fun posterLarge(p: String?) = p?.let { at("w780", it) }
    fun still(p: String?) = p?.let { at("w300", it) }
    fun backdrop(p: String?) = p?.let { at("w1280", it) }
    /** Some logos are SVGs, which Android can't draw. TMDB has a PNG of each under the same name. */
    private fun png(p: String) = if (p.startsWith("http")) p else p.removeSuffix(".svg").let { if (it == p) p else "$it.png" }
    fun wide(p: String?) = p?.let { at("w780", it) }
    fun logo(p: String?) = p?.let { at("w500", png(it)) }
    fun face(p: String?) = p?.let { at("w185", it) }
    fun badge(p: String?) = p?.let { at("w185", png(it)) }
    fun any(p: String?) = poster(p)
}

fun <T> interleave(a: List<T>, b: List<T>): List<T> = buildList {
    for (i in 0 until maxOf(a.size, b.size)) {
        a.getOrNull(i)?.let { add(it) }
        b.getOrNull(i)?.let { add(it) }
    }
}

@Serializable
private data class ProviderList(val results: List<Provider> = emptyList())

@Serializable
private data class GenreList(val genres: List<Genre> = emptyList())

@Serializable
private data class RegionRow(@SerialName("iso_3166_1") val code: String, @SerialName("english_name") val name: String = "")

@Serializable
private data class RegionList(val results: List<RegionRow> = emptyList())

@Serializable
private data class LanguageRow(@SerialName("iso_639_1") val code: String, @SerialName("english_name") val name: String = "")

@Serializable
private data class Company(val id: Int, val name: String = "", @SerialName("logo_path") val logoPath: String? = null, @SerialName("profile_path") val profilePath: String? = null)

@Serializable
private data class CompanyList(val results: List<Company> = emptyList())

@Serializable
private data class PersonCredits(val cast: List<PersonCredit> = emptyList(), val crew: List<PersonCredit> = emptyList())

/**
 * Discover's Genres row. TMDB numbers films' and shows' genres
 * separately, and some are only one or the other: those open on just that side.
 */
class HomeGenre(val name: String, val movie: Int?, val tv: Int?) {
    val media get() = if (tv == null) "movie" else if (movie == null) "tv" else "all"
    val filters get() = Filters(movieGenres = listOfNotNull(movie?.let { Named(it, name) }), tvGenres = listOfNotNull(tv?.let { Named(it, name) }))
}

val HOME_GENRES = listOf(
    HomeGenre("Action", 28, 10759),
    HomeGenre("Adventure", 12, 10759),
    HomeGenre("Animation", 16, 16),
    HomeGenre("Comedy", 35, 35),
    HomeGenre("Crime", 80, 80),
    HomeGenre("Documentary", 99, 99),
    HomeGenre("Drama", 18, 18),
    HomeGenre("Family", 10751, 10751),
    HomeGenre("Fantasy", 14, 10765),
    HomeGenre("History", 36, null),
    HomeGenre("Horror", 27, null),
    HomeGenre("Kids", null, 10762),
    HomeGenre("Music", 10402, null),
    HomeGenre("Mystery", 9648, 9648),
    HomeGenre("Reality", null, 10764),
    HomeGenre("Romance", 10749, null),
    HomeGenre("Sci-Fi", 878, 10765),
    HomeGenre("Thriller", 53, null),
    HomeGenre("War", 10752, 10768),
    HomeGenre("Western", 37, 37),
)

/** Studios for Discover's Studios row (TMDB has no "all studios" list). */
private val STUDIOS = listOf(
    2 to "Walt Disney Pictures", 3 to "Pixar", 420 to "Marvel Studios", 1 to "Lucasfilm", 174 to "Warner Bros. Pictures", 12 to "New Line Cinema",
    33 to "Universal Pictures", 521 to "DreamWorks Animation", 4 to "Paramount Pictures", 5 to "Columbia Pictures", 25 to "20th Century Studios",
    923 to "Legendary Pictures", 3172 to "Blumhouse Productions", 41077 to "A24",
)

/**
 * TMDB. Decoded results are cached in memory (a limited number, for an hour), so going back to a page or
 * the banner revisiting a title costs nothing.
 */
class Tmdb(private val app: AppState) {
    private class Hit(val at: Long, val value: Any)
    private val cache = android.util.LruCache<String, Hit>(160)

    fun clear() = cache.evictAll()

    private fun hit(key: String): Any? = cache.get(key)?.takeIf { System.currentTimeMillis() - it.at < 3_600_000 }?.value

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, load: suspend () -> T): T =
        hit(key) as T? ?: load().also { cache.put(key, Hit(System.currentTimeMillis(), it)) }

    val ready get() = app.svc("tmdb") != null

    suspend fun raw(path: String, params: Map<String, String> = emptyMap()): JsonElement =
        (app.svc("tmdb") ?: throw ApiError("Discover isn’t set up yet. Add a TMDB API key in Settings.")).call(path, params = params)

    /** One page of titles. */
    suspend fun page(path: String, params: Map<String, String> = emptyMap(), type: String? = null, page: Int = 1): Paged {
        val q = params.toMutableMap()
        if (page > 1) q["page"] = page.toString()
        return cached("$path|${q.toSortedMap()}") {
            val r = json.decodeFromJsonElement<TmdbPage>(raw(path, q))
            val items = r.results.map { if (it.mediaType == null && type != null) it.copy(mediaType = type) else it }.filter { it.mediaType != "person" }
            Paged(items.distinctBy { "${it.typeOr("movie")}:${it.id}" }, r.totalPages.coerceAtMost(500))
        }
    }

    suspend fun search(q: String) = page("/search/multi", mapOf("query" to q)).items
    suspend fun recommendations(type: String, id: Int, page: Int = 1) = page("/$type/$id/recommendations", type = type, page = page).items
    suspend fun discover(type: String, params: Map<String, String>, page: Int = 1) = page("/discover/$type", params, type, page)

    /**
     * A title. `full` adds cast, release dates, keywords and streaming services for its page; the
     * lighter one (the banner) is quick.
     */
    suspend fun detail(type: String, id: Int, full: Boolean = false): Detail {
        val d = cached("detail|$full|$type|$id") {
            val extra = when {
                !full -> "images,external_ids," + if (type == "movie") "release_dates" else "content_ratings" // for the content rating
                type == "movie" -> "images,external_ids,release_dates,credits,keywords,watch/providers"
                else -> "images,external_ids,aggregate_credits,keywords,content_ratings,watch/providers"
            }
            json.decodeFromJsonElement<Detail>(raw("/$type/$id", mapOf("append_to_response" to extra, "include_image_language" to "en,null")))
                .let { x -> x.copy(images = x.images?.copy(posters = emptyList(), backdrops = x.images.backdrops.filter { it.lang == "en" }.take(1))) }
        }
        return d
    }

    /** What's already in memory, so a page can draw at once. */
    fun peek(type: String, id: Int): Detail? = (hit("detail|true|$type|$id") ?: hit("detail|false|$type|$id")) as Detail?

    suspend fun season(id: Int, season: Int): SeasonDetail = cached("season|$id|$season") { json.decodeFromJsonElement(raw("/tv/$id/season/$season")) }

    suspend fun posters(type: String, id: Int): List<String> = cached("posters|$type|$id") {
        json.decodeFromJsonElement<Images>(raw("/$type/$id/images", mapOf("include_image_language" to "en,null"))).let { it.posters + it.profiles }.map { it.path }
    }

    // ---- People ----
    suspend fun person(id: Int): Person = cached("person|$id") { json.decodeFromJsonElement(raw("/person/$id")) }

    /** Everything they've worked on: crew jobs first (so a director's films say so), best rated first. */
    suspend fun filmography(id: Int): List<PersonCredit> = cached("credits|$id") {
        val c = json.decodeFromJsonElement<PersonCredits>(raw("/person/$id/combined_credits"))
        (c.crew + c.cast).distinctBy { "${it.mediaType}:${it.id}" }
            .sortedWith(compareByDescending<PersonCredit> { it.voteAverage ?: 0.0 }.thenByDescending { it.popularity ?: 0.0 }.thenByDescending { it.releaseDate ?: it.firstAirDate ?: "" })
    }

    // ---- Filters ----
    suspend fun genres(type: String): List<Named> = cached("genres|$type") { json.decodeFromJsonElement<GenreList>(raw("/genre/$type/list")).genres.map { Named(it.id, it.name) } }
    suspend fun findKeywords(q: String): List<Named> = companies("/search/keyword", q)
    suspend fun findStudios(q: String): List<Named> = companies("/search/company", q)
    suspend fun findPeople(q: String): List<Named> = companies("/search/person", q)
    private suspend fun companies(path: String, q: String) =
        json.decodeFromJsonElement<CompanyList>(raw(path, mapOf("query" to q))).results.map { Named(it.id, it.name, image = it.logoPath ?: it.profilePath) }

    suspend fun languages(): List<Named> = cached("languages") {
        json.decodeFromJsonElement<List<LanguageRow>>(raw("/configuration/languages")).filter { it.name.isNotEmpty() }.sortedBy { it.name }.mapIndexed { i, l -> Named(i, l.name, l.code) }
    }
    suspend fun regions(): List<Named> = cached("regions") {
        json.decodeFromJsonElement<RegionList>(raw("/watch/providers/regions")).results.sortedBy { it.name }.mapIndexed { i, r -> Named(i, r.name, r.code) }
    }

    /** US certificates, lowest first ("G" ... "NC-17"). */
    suspend fun movieCertificates(): List<String> = cached("certs") {
        val us = raw("/certification/movie/list").jsonObject["certifications"]?.jsonObject?.get("US")?.jsonArray ?: JsonArray(emptyList())
        us.map { it.jsonObject }.sortedBy { it["order"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0 }.mapNotNull { it["certification"]?.jsonPrimitive?.contentOrNull }
    }

    /** Streaming services in a region. `type` null merges movies and shows. */
    suspend fun providers(type: String?, region: String): List<Named> {
        if (type == null) return (providers("movie", region) + providers("tv", region)).distinctBy { it.id }
        return cached("providers|$type|$region") {
            json.decodeFromJsonElement<ProviderList>(raw("/watch/providers/$type", mapOf("watch_region" to region))).results.map { Named(it.id, it.name, image = it.logoPath) }
        }
    }

    /** Studios and their logos, looked up once and kept on the device. */
    suspend fun studios(): List<Named> {
        app.disk.read<List<Genre>>("studios")?.takeIf { it.size == STUDIOS.size }?.let { saved ->
            // `name` holds "Name|/logo.png" to keep this one small file simple.
            return saved.map { Named(it.id, it.name.substringBefore('|'), image = it.name.substringAfter('|', "").ifEmpty { null }) }
        }
        val list = coroutineScope {
            STUDIOS.map { (id, name) -> async { runCatching { json.decodeFromJsonElement<Company>(raw("/company/$id")) }.getOrNull().let { Named(id, name, image = it?.logoPath) } } }.map { it.await() }
        }
        if (list.any { it.image != null }) app.disk.write("studios") { list.map { Genre(it.id, "${it.name}|${it.image ?: ""}") } }
        return list
    }

    /** The TMDB number of a show known by its TheTVDB one, as Sonarr keeps them. */
    suspend fun fromTvdb(tvdb: Int): Int? = raw("/find/$tvdb", mapOf("external_source" to "tvdb_id")).list("tv_results").firstOrNull()?.int("id")
}
