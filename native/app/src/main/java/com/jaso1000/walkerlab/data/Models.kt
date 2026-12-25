package com.jaso1000.walkerlab.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// ---- TMDB ----

@Serializable
data class TmdbItem(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val popularity: Double? = null,
    val overview: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
) {
    val label get() = title ?: name ?: ""
    val date get() = releaseDate ?: firstAirDate
    fun typeOr(fallback: String) = mediaType ?: if (title != null) "movie" else if (name != null) "tv" else fallback
}

@Serializable
data class TmdbPage(val results: List<TmdbItem> = emptyList(), @SerialName("total_pages") val totalPages: Int = 1)

/** One page of a list, and how many there are. */
data class Paged(val items: List<TmdbItem>, val totalPages: Int)

@Serializable
data class Genre(val id: Int, val name: String)

@Serializable
data class SeasonSummary(
    @SerialName("season_number") val number: Int,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val name: String? = null,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class EpisodeRef(
    @SerialName("season_number") val season: Int,
    @SerialName("episode_number") val episode: Int,
    @SerialName("air_date") val airDate: String? = null,
    val name: String? = null,
)

@Serializable
data class ExternalIds(@SerialName("imdb_id") val imdbId: String? = null, @SerialName("tvdb_id") val tvdbId: Int? = null)

@Serializable
data class Detail(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val seasons: List<SeasonSummary> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("external_ids") val externalIds: ExternalIds? = null,
    @SerialName("last_episode_to_air") val lastEpisode: EpisodeRef? = null,
    val images: Images? = null,
    val status: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("production_companies") val companies: List<Genre> = emptyList(),
    @SerialName("production_countries") val countries: List<Country> = emptyList(),
    val networks: List<Genre> = emptyList(),
    @SerialName("last_air_date") val lastAirDate: String? = null,
    @SerialName("release_dates") val releaseDates: ReleaseDates? = null,
    @SerialName("content_ratings") val contentRatings: ContentRatings? = null,
    val credits: Credits? = null,
    @SerialName("aggregate_credits") val aggregateCredits: Credits? = null,
    val keywords: Keywords? = null,
    @SerialName("watch/providers") val watchProviders: WatchProviders? = null,
) {
    val label get() = title ?: name ?: ""
    val year get() = (releaseDate ?: firstAirDate)?.take(4)
}

@Serializable
data class Images(val logos: List<ImageRef> = emptyList(), val posters: List<ImageRef> = emptyList(), val profiles: List<ImageRef> = emptyList(), val backdrops: List<ImageRef> = emptyList())

@Serializable
data class ImageRef(@SerialName("file_path") val path: String, @SerialName("iso_639_1") val lang: String? = null)

@Serializable
data class Episode(
    val id: Int,
    val name: String = "",
    val overview: String? = null,
    @SerialName("episode_number") val episode: Int,
    @SerialName("season_number") val season: Int,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val crew: List<Credit> = emptyList(),
    @SerialName("guest_stars") val guests: List<Credit> = emptyList(),
)

@Serializable
data class SeasonDetail(val episodes: List<Episode> = emptyList())

@Serializable
data class Country(@SerialName("iso_3166_1") val code: String = "", val name: String = "")

@Serializable
data class ReleaseDate(val type: Int = 0, @SerialName("release_date") val date: String = "", @SerialName("certification") val certificate: String? = null)

/** Shows: one content rating a country. */
@Serializable
data class CountryRating(@SerialName("iso_3166_1") val country: String, val rating: String? = null)

@Serializable
data class ContentRatings(val results: List<CountryRating> = emptyList())

@Serializable
data class CountryDates(@SerialName("iso_3166_1") val country: String, @SerialName("release_dates") val dates: List<ReleaseDate> = emptyList())

@Serializable
data class ReleaseDates(val results: List<CountryDates> = emptyList())

@Serializable
data class Role(val character: String? = null, val job: String? = null)

/** A cast or crew member; TV's aggregate credits put the parts in `roles`/`jobs`. */
@Serializable
data class Credit(
    val id: Int,
    val name: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val character: String? = null,
    val job: String? = null,
    val roles: List<Role> = emptyList(),
    val jobs: List<Role> = emptyList(),
) {
    val part get() = character ?: roles.firstOrNull()?.character
    val allJobs get() = listOfNotNull(job) + jobs.mapNotNull { it.job }
}

@Serializable
data class Credits(val cast: List<Credit> = emptyList(), val crew: List<Credit> = emptyList())

/** Movies list keywords under `keywords`, shows under `results`. */
@Serializable
data class Keywords(val keywords: List<Genre> = emptyList(), val results: List<Genre> = emptyList())

@Serializable
data class Provider(
    @SerialName("provider_id") val id: Int,
    @SerialName("provider_name") val name: String = "",
    @SerialName("logo_path") val logoPath: String? = null,
)

@Serializable
data class RegionProviders(val flatrate: List<Provider> = emptyList(), val free: List<Provider> = emptyList(), val ads: List<Provider> = emptyList())

@Serializable
data class WatchProviders(val results: Map<String, RegionProviders> = emptyMap())

@Serializable
data class Person(
    val id: Int,
    val name: String = "",
    val biography: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val department: String? = null,
)

@Serializable
data class PersonCredit(
    val id: Int,
    @SerialName("media_type") val mediaType: String = "movie",
    val title: String? = null,
    val name: String? = null,
    val character: String? = null,
    val job: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val popularity: Double? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
)

/** Something you can pick in a filter: a genre, person, keyword, studio, language, region... */
data class Named(val id: Int, val name: String, val code: String = "", val image: String? = null)
