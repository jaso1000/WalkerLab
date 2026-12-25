package com.jaso1000.walkerlab.data

import androidx.compose.ui.graphics.Color
import com.jaso1000.walkerlab.ui.C
import com.jaso1000.walkerlab.ui.Ion

/** Everything the app can connect to, and what its settings page needs to know. */
data class ServiceMeta(
    val name: String, val label: String, val icon: String, val tint: Color, val description: String,
    /** Its usual port; none for the ones with a fixed address on the internet. */
    val port: Int? = null,
    val section: String? = null, val signup: String? = null,
    /** Signs in with a username and password; its API key is only for a reverse proxy in front. */
    val credentials: Boolean = false,
    /** Often has a certificate of its own, which can be trusted by its fingerprint. */
    val ownCert: Boolean = false,
)

val SERVICES = listOf(
    ServiceMeta("sonarr", "Sonarr", Ion.tvOutline, C.sonarr, "Sonarr manages your TV library. It monitors your shows, grabs new episodes as they’re released, and keeps the files organised.", 8989, "tvShows"),
    ServiceMeta("radarr", "Radarr", Ion.filmOutline, C.accent, "Radarr does for movies what Sonarr does for TV. It monitors your collection and grabs new releases as they become available.", 7878, "movies"),
    ServiceMeta("lidarr", "Lidarr", Ion.musicalNotesOutline, C.lidarr, "Lidarr does for music what Sonarr does for TV. It monitors your artists and grabs new albums as they become available.", 8686, "music"),
    ServiceMeta("sabnzbd", "SABnzbd", Ion.downloadOutline, C.sabnzbd, "SABnzbd is the Usenet download client that fetches files once Sonarr or Radarr queue something. Downloads shows its queue and history.", 8080, "downloads"),
    ServiceMeta("nzbget", "NZBGet", Ion.cloudDownloadOutline, C.nzbget, "NZBGet is a Usenet download client, an alternative to SABnzbd. Most home labs only run one of them, but both can be on at once.", 6789, "nzbget", credentials = true),
    ServiceMeta("qbittorrent", "qBittorrent", Ion.swapVerticalOutline, C.qbittorrent, "qBittorrent handles torrent downloads. Torrents mirrors its list, so you can pause, resume or remove them and see what’s seeding.", 8080, "torrents", credentials = true),
    ServiceMeta("transmission", "Transmission", Ion.repeatOutline, C.transmission, "Transmission is a torrent client, an alternative to qBittorrent. Most home labs only run one of them, but both can be on at once.", 9091, "transmission", credentials = true),
    ServiceMeta("overseerr", "Seer", Ion.listOutline, C.overseerr, "Overseerr (shown here as “Seer”) lets people request movies and shows, and sends the approved ones straight to Sonarr and Radarr.", 5055, "requests"),
    ServiceMeta("tmdb", "TMDB (Discover)", Ion.compassOutline, C.green, "The Movie Database (TMDB) powers Discover: search, trending, popular and upcoming titles, posters, cast and crew, and adding to your library.", section = "discover", signup = "https://www.themoviedb.org/settings/api"),
    ServiceMeta("omdb", "OMDb (Rotten Tomatoes)", Ion.starOutline, C.danger, "OMDb supplies the IMDb, Rotten Tomatoes and Metacritic ratings on movie and TV pages.", signup = "https://www.omdbapi.com/apikey.aspx"),
    ServiceMeta("lastfm", "Last.fm (Music Discover)", Ion.musicalNotesOutline, C.lastfm, "Last.fm powers the Music tab in Discover: top artists, genres, artist bios and similar artists. Artwork comes from Apple’s catalogue, with no set-up needed.", signup = "https://www.last.fm/api/account/create"),
    ServiceMeta("tautulli", "Tautulli", Ion.statsChartOutline, C.tautulli, "Tautulli tracks everything watched on your Plex server. See who’s streaming right now, browse the history, and check trends over time.", 8181, "stats"),
    ServiceMeta("portainer", "Containers", Ion.cubeOutline, C.portainer, "Portainer manages the Docker containers and stacks on your server. Containers mirrors it, so you can check, start, stop or recreate them.", 9000, "containers", ownCert = true),
    ServiceMeta("infinidysk", "InfiniDysk", Ion.infiniteOutline, C.infinidysk, "InfiniDysk streams Usenet releases on demand instead of downloading them. Radarr and Sonarr send it titles tagged “stream”. Use its admin API key (from InfiniDysk’s own settings), not the SABnzbd-style key Radarr and Sonarr use. Off until you turn it on.", 3000, "infinidysk"),
)
private val BY_NAME = SERVICES.associateBy { it.name }
fun serviceMeta(name: String) = BY_NAME.getValue(name)

/** A section of the app: its usual name, icon and colour. Ids are the ones profiles are saved with. */
data class SectionMeta(val id: String, val name: String, val icon: String, val tint: Color)

val SECTIONS = listOf(
    SectionMeta("discover", "Discover", Ion.compass, C.green),
    SectionMeta("tvShows", "TV Shows", Ion.tv, C.sonarr),
    SectionMeta("movies", "Movies", Ion.film, C.accent),
    SectionMeta("music", "Music", Ion.musicalNotes, C.lidarr),
    SectionMeta("downloads", "Downloads", Ion.download, C.sabnzbd),
    SectionMeta("nzbget", "Downloads", Ion.cloudDownload, C.nzbget),
    SectionMeta("torrents", "Torrents", Ion.swapVertical, C.qbittorrent),
    SectionMeta("transmission", "Torrents", Ion.repeat, C.transmission),
    SectionMeta("spin", "Spin", Ion.shuffle, C.spin),
    SectionMeta("requests", "Requests", Ion.list, C.overseerr),
    SectionMeta("stats", "Stats", Ion.statsChart, C.tautulli),
    SectionMeta("containers", "Containers", Ion.cube, C.portainer),
    SectionMeta("infinidysk", "InfiniDysk", Ion.infinite, C.infinidysk),
)
val SETTINGS = SectionMeta("settings", "Settings", Ion.settingsOutline, C.textSecondary)
fun sectionMeta(id: String) = SECTIONS.find { it.id == id } ?: SETTINGS
val DEFAULT_ORDER = SECTIONS.map { it.id }
const val DEFAULT_STARTUP = "tvShows"
/** How many sections the phone's bar has room for beside More. */
const val PRIMARY = 4
