package com.jaso1000.walkerlab.data

import java.time.LocalDate

/** Older than this with no digital date, TMDB is just missing one. */
private const val RECENT_DAYS = 270L

data class CinemaNotice(val title: String, val detail: String)

private val UNMADE = setOf("Rumored", "Planned", "In Production", "Post Production", "Pilot")

private fun unreleased(status: String?, date: LocalDate?, verb: String, none: String, today: LocalDate): CinemaNotice? = when {
    date != null && date > today -> CinemaNotice("Not out yet", "$verb ${longDate("$date")}")
    date == null && status in UNMADE -> CinemaNotice("Not out yet", none)
    else -> null
}

/**
 * Whether a movie or show can be got at home yet, for the notice on its page.
 */
fun cinemaNotice(d: Detail, movie: Boolean, region: String, streaming: Boolean, today: LocalDate = LocalDate.now()): CinemaNotice? {
    if (streaming) return null
    if (!movie) return if (d.lastEpisode != null) null else unreleased(d.status, parseDay(d.firstAirDate), "Starts", "No start date yet", today)
    val dates = d.releaseDates ?: ReleaseDates()
    // 2/3 in theaters, 4 digital, 5 disc, 6 on TV; the first anywhere is when copies turn up.
    fun first(types: Set<Int>, country: String? = null) =
        dates.results.filter { country == null || it.country == country }.flatMap { it.dates }.filter { it.type in types }.mapNotNull { parseDay(it.date) }.minOrNull()
    val home = first(setOf(4, 5, 6))
    if (home != null && home <= today) return null
    val theaters = first(setOf(2, 3))
    if (home == null && theaters == null) return unreleased(d.status, parseDay(d.releaseDate), "Due", "No release date yet", today)
    val digital = home?.let { "Digital from ${longDate("$it")}" }
    if (theaters != null && theaters <= today) {
        if (home == null && theaters < today.minusDays(RECENT_DAYS)) return null
        return CinemaNotice("Only in theaters", digital ?: "No digital release date yet")
    }
    val there = theaters?.let { first(setOf(2, 3), region) ?: it }
    return CinemaNotice("Not out yet", listOfNotNull(there?.let { "In Theaters ${longDate("$it")}" }, digital).joinToString(" · "))
}

/** The same for a movie in the library, from the dates Radarr has. */
fun cinemaNotice(i: LibItem, today: LocalDate = LocalDate.now()): CinemaNotice? {
    if (i.hasFile) return null
    val home = listOfNotNull(parseDay(i.digitalRelease), parseDay(i.physicalRelease)).minOrNull()
    if (home != null && home <= today) return null
    val theaters = parseDay(i.inCinemas)
    val digital = home?.let { "${if (it == parseDay(i.digitalRelease)) "Digital" else "On disc"} from ${longDate("$it")}" }
    if (theaters != null && theaters <= today) return if (home == null && (i.status != "inCinemas" || theaters < today.minusDays(RECENT_DAYS))) null else CinemaNotice("Only in theaters", digital ?: "No digital release date yet")
    if (theaters == null && home == null) return if (i.status == "announced" || i.status == "tba") CinemaNotice("Not out yet", "No release date yet") else null
    return CinemaNotice("Not out yet", listOfNotNull(theaters?.let { "In Theaters ${longDate("$it")}" }, digital).joinToString(" · "))
}

/** The next of a movie's three dates and what it is: "Digital", tomorrow. */
fun nextOut(i: LibItem, today: LocalDate = LocalDate.now()): Pair<String, String>? = listOf("In Theaters" to i.inCinemas, "Digital" to i.digitalRelease, "Disc" to i.physicalRelease)
    .mapNotNull { (n, d) -> parseDay(d)?.takeIf { it >= today }?.let { Triple(n, d!!, it) } }.minByOrNull { it.third }?.let { it.first to it.second }

private val UNRATED = Regex("NR|UR|not rated|unrated", RegexOption.IGNORE_CASE)

/** A rating worth showing, or null. */
fun rated(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() && it != "N/A" && !UNRATED.matches(it) }

/** The content rating to show (M, PG-13, TV-MA...): your region's, else the US one. */
fun contentRating(d: Detail, region: String): String? = listOf(region, "US").firstNotNullOfOrNull { c ->
    // A movie has one per release there, and some are left blank.
    val all = d.releaseDates?.results.orEmpty().filter { it.country == c }.flatMap { x -> x.dates.map { it.certificate } } + d.contentRatings?.results.orEmpty().filter { it.country == c }.map { it.rating }
    all.firstNotNullOfOrNull(::rated)
}
