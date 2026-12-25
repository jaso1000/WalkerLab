package com.jaso1000.walkerlab

import com.jaso1000.walkerlab.data.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CinemaTest {
    private val today = LocalDate.of(2026, 12, 23)
    private fun of(vararg d: Triple<String, Int, String>) = ReleaseDates(d.groupBy { it.first }.map { (c, l) -> CountryDates(c, l.map { ReleaseDate(it.second, it.third + "T00:00:00.000Z") }) })
    private fun says(d: ReleaseDates?, streaming: Boolean = false) = says(Detail(1, releaseDates = d), true, streaming)
    private fun says(d: Detail, movie: Boolean, streaming: Boolean = false) = cinemaNotice(d, movie, "AU", streaming, today)?.let { "${it.title}: ${it.detail}" }

    @Test fun notices() {
        assertEquals("Only in theaters: No digital release date yet", says(of(Triple("US", 3, "2026-12-18"))))
        assertEquals("Only in theaters: Digital from 10 Mar 2027", says(of(Triple("US", 3, "2026-12-18"), Triple("US", 4, "2027-03-10"))))
        assertEquals("Not out yet: In Theaters 14 Jan 2027", says(of(Triple("US", 3, "2027-01-08"), Triple("AU", 3, "2027-01-14"))))
        assertEquals("Not out yet: Digital from 5 Jan 2027", says(of(Triple("US", 4, "2027-01-05"))))
    }

    @Test fun notMadeYet() {
        assertEquals("Not out yet: No release date yet", says(Detail(1, status = "In Production"), true))
        assertEquals("Not out yet: Due 1 May 2027", says(Detail(1, status = "Planned", releaseDate = "2027-05-01"), true))
        assertEquals("Not out yet: Starts 9 Jan 2027", says(Detail(1, firstAirDate = "2027-01-09"), false))
        assertEquals("Not out yet: No start date yet", says(Detail(1, status = "Planned", firstAirDate = ""), false))
        assertEquals("on now", null, says(Detail(1, status = "Returning Series", firstAirDate = "2026-12-01"), false))
        assertEquals("out, dates missing", null, says(Detail(1, status = "Released", releaseDate = "2026-12-01"), true))
    }

    @Test fun nothingToSay() {
        assertEquals(null, says(null)); assertEquals(null, says(of()))
        assertEquals("out somewhere", null, says(of(Triple("US", 3, "2026-10-01"), Triple("GB", 4, "2026-12-23"))))
        assertEquals("old, date missing", null, says(of(Triple("US", 3, "2020-10-01"))))
        assertEquals("on a streaming service", null, says(of(Triple("US", 3, "2026-12-01")), streaming = true))
        assertEquals("festival only", null, says(of(Triple("US", 1, "2026-12-01"))))
    }

    @Test fun ratings() {
        fun film(vararg r: Pair<String, List<String?>>) = Detail(1, title = "x", releaseDates = ReleaseDates(r.map { (c, l) -> CountryDates(c, l.map { ReleaseDate(3, "2024-01-01", it) }) }))
        assertEquals("M", contentRating(film("US" to listOf("PG-13"), "AU" to listOf("", null, "M")), "AU"))
        assertEquals("PG-13", contentRating(film("US" to listOf("NR", " PG-13 "), "AU" to listOf("")), "AU"))
        assertEquals(null, contentRating(film("US" to listOf("NR"), "DE" to listOf("16")), "AU"))
        val show = Detail(2, name = "y", contentRatings = ContentRatings(listOf(CountryRating("US", "TV-MA"), CountryRating("AU", "MA 15+"))))
        assertEquals("MA 15+", contentRating(show, "AU")); assertEquals("TV-MA", contentRating(show, "NZ")); assertEquals(null, contentRating(Detail(3), "AU"))
    }
}
