package com.jaso1000.walkerlab.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

fun day(offset: Long): String = LocalDate.now().plusDays(offset).toString()
fun parseDay(d: String?): LocalDate? = d?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
/** Whole days since a date (negative = in the future). */
fun daysAgo(d: String?): Long? = parseDay(d)?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }

/** "Today" / "Tomorrow" / "Fri 26 Dec". */
fun releaseLabel(date: String?): String? {
    val d = parseDay(date) ?: return null
    return when (ChronoUnit.DAYS.between(LocalDate.now(), d)) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year || d.isBefore(LocalDate.now().plusDays(120))) "EEE d MMM" else "d MMM yyyy", Locale.ENGLISH))
    }
}

/** "Today", "Yesterday", "5 days ago", or "12 Dec". */
fun releasedLabel(date: String): String = when (val n = daysAgo(date) ?: return "") {
    in Long.MIN_VALUE..0L -> "Today"
    1L -> "Yesterday"
    in 2L..13L -> "$n days ago"
    else -> parseDay(date)!!.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
}

fun longDate(date: String?): String? = parseDay(date)?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))

data class SortChoice(val key: String, val dir: String, val label: String) {
    fun param(type: String): String = when (key) {
        "date" -> if (type == "movie") "primary_release_date" else "first_air_date"
        "rating" -> "vote_average"
        "title" -> if (type == "movie") "original_title" else "original_name"
        else -> "popularity"
    } + ".$dir"
}

val SORTS = listOf(
    SortChoice("popularity", "desc", "Most popular"),
    SortChoice("popularity", "asc", "Least popular"),
    SortChoice("date", "desc", "Newest first"),
    SortChoice("date", "asc", "Oldest first"),
    SortChoice("rating", "desc", "Highest rated"),
    SortChoice("rating", "asc", "Lowest rated"),
    SortChoice("title", "asc", "Title A–Z"),
    SortChoice("title", "desc", "Title Z–A"),
)

/** Everything a See all page (or a person's films) can be filtered by. */
data class Filters(
    val sort: SortChoice = SORTS[0],
    val movieGenres: List<Named> = emptyList(),
    val tvGenres: List<Named> = emptyList(),
    val actors: List<Named> = emptyList(),
    val keywords: List<Named> = emptyList(),
    val excludeKeywords: List<Named> = emptyList(),
    val studio: Named? = null,
    val language: Named? = null,
    val runtimeMin: Int? = null,
    val runtimeMax: Int? = null,
    val ratingMin: Double? = null,
    val ratingMax: Double? = null,
    val votesMin: Int? = null,
    val votesMax: Int? = null,
    val providers: List<Named> = emptyList(),
    val region: Named? = null,
    val certMin: String? = null,
    val certMax: String? = null,
    val dateFrom: String? = null,
    val dateTo: String? = null,
) {
    /** How many real filters are on (sort isn't one). */
    val count: Int
        get() = listOf(
            movieGenres.isNotEmpty() || tvGenres.isNotEmpty(), actors.isNotEmpty(), keywords.isNotEmpty(), excludeKeywords.isNotEmpty(), studio != null, language != null,
            runtimeMin != null || runtimeMax != null, ratingMin != null || ratingMax != null, votesMin != null || votesMax != null, providers.isNotEmpty(),
            certMin != null || certMax != null, dateFrom != null || dateTo != null,
        ).count { it }

    fun params(type: String, defaultRegion: String): Map<String, String> = buildMap {
        put("sort_by", sort.param(type))
        val genres = if (type == "movie") movieGenres else tvGenres
        if (genres.isNotEmpty()) put("with_genres", genres.joinToString("|") { "${it.id}" })
        if (actors.isNotEmpty()) put("with_cast", actors.joinToString("|") { "${it.id}" })
        if (keywords.isNotEmpty()) put("with_keywords", keywords.joinToString("|") { "${it.id}" })
        if (excludeKeywords.isNotEmpty()) put("without_keywords", excludeKeywords.joinToString(",") { "${it.id}" })
        if (type == "movie") studio?.let { put("with_companies", "${it.id}") }
        language?.let { put("with_original_language", it.code) }
        runtimeMin?.let { put("with_runtime.gte", "$it") }
        runtimeMax?.let { put("with_runtime.lte", "$it") }
        ratingMin?.let { put("vote_average.gte", "$it") }
        ratingMax?.let { put("vote_average.lte", "$it") }
        // A rating filter without a vote count is all one-vote 10s.
        (votesMin ?: if (ratingMin != null || sort.key == "rating") 50 else null)?.let { put("vote_count.gte", "$it") }
        votesMax?.let { put("vote_count.lte", "$it") }
        if (providers.isNotEmpty()) {
            put("with_watch_providers", providers.joinToString("|") { "${it.id}" })
            put("watch_region", region?.code ?: defaultRegion)
        }
        if (type == "movie" && (certMin != null || certMax != null)) {
            put("certification_country", "US")
            if (certMin != null && certMin == certMax) put("certification", certMin)
            else {
                certMin?.let { put("certification.gte", it) }
                certMax?.let { put("certification.lte", it) }
            }
        }
        val d = if (type == "movie") "primary_release_date" else "first_air_date"
        dateFrom?.let { put("$d.gte", it) }
        dateTo?.let { put("$d.lte", it) }
    }
}

val CATEGORY_LABELS = mapOf("trending" to "Trending", "popular" to "Popular", "upcoming" to "Upcoming", "recent" to "Recently Released")

/** The ways a movie comes out, by TMDB's numbers for them. */
val RELEASES = linkedMapOf("2|3" to "In Theaters", "4" to "Digital", "5" to "Disc")

private fun upcoming(type: String) = if (type == "movie") mapOf("primary_release_date.gte" to day(0), "sort_by" to "popularity.desc", "region" to "US")
else mapOf("first_air_date.gte" to day(0), "sort_by" to "popularity.desc")

/** A page of a category as it comes, before any filter. */
suspend fun Tmdb.category(category: String, media: String, page: Int, releases: Set<String> = RELEASES.keys): Paged = coroutineScope {
    suspend fun one(type: String) = when (category) {
        "trending" -> page("/trending/$type/week", type = type, page = page)
        "popular" -> page("/$type/popular", type = type, page = page)
        "recent" -> discover("movie", mapOf("sort_by" to "primary_release_date.desc", "release_date.lte" to day(0), "region" to "US", "with_release_type" to RELEASES.keys.filter { it in releases }.joinToString("|")), page)
        else -> discover(type, upcoming(type), page)
    }
    when {
        media != "all" -> one(media)
        category == "trending" -> page("/trending/all/week", page = page)
        category == "recent" -> one("movie")
        else -> {
            val m = async { one("movie") }
            val t = async { one("tv") }
            Paged(interleave(m.await().items, t.await().items), maxOf(m.await().totalPages, t.await().totalPages))
        }
    }
}

/** A page of filtered results (movies and shows mixed when `media` is "all"). */
suspend fun Tmdb.filtered(f: Filters, media: String, region: String, page: Int): Paged = coroutineScope {
    suspend fun one(type: String): Paged {
        // A genre only one side has, or a studio, leaves the other side out.
        val otherGenres = if (type == "movie") f.tvGenres.isNotEmpty() && f.movieGenres.isEmpty() else f.movieGenres.isNotEmpty() && f.tvGenres.isEmpty()
        if (media == "all" && (otherGenres || (type == "tv" && (f.studio != null || f.certMin != null || f.certMax != null)))) return Paged(emptyList(), 0)
        return discover(type, f.params(type, region), page)
    }
    if (media != "all") one(media)
    else {
        val m = async { one("movie") }
        val t = async { one("tv") }
        Paged(interleave(m.await().items, t.await().items), maxOf(m.await().totalPages, t.await().totalPages))
    }
}
