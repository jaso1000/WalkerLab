package com.jaso1000.walkerlab.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** Which services to look at for news, how often, and in which profile. */
@Serializable
data class CheckPrefs(val profileId: String = "default", val intervalMinutes: Int = 30, val services: Map<String, Boolean> = emptyMap()) { val on get() = services.values.any { it } }

val CHECKED = listOf("sonarr", "radarr", "lidarr", "overseerr")
private const val PREFS = "walkerlab_notification_polling_prefs"
private const val SEEN = "walkerlab_notification_last_seen"
var AppState.checks: CheckPrefs?
    get() = store.read(PREFS)
    set(v) { if (v != null) store.write(PREFS, v) }

/** Something to say: a headline and what it's about. */
data class News(val title: String, val body: String)

/** Looks for what's new since last time. The first look at a service only notes where it's up to. */
suspend fun AppState.news(): List<News> {
    val p = checks ?: return emptyList()
    if (signedOut) return emptyList()
    val all = mutableListOf<News>()
    for (name in CHECKED.filter { p.services[it] == true }) try {
        val s = serviceIn(p.profileId, name) ?: continue
        val seen = store.read<Map<String, Int>>(SEEN).orEmpty()
        val last = seen[name]
        val found: List<Pair<Int, News>> = if (name == "overseerr") Requests(s).list("pending").list("results").map { r -> (r.int("id") ?: 0) to News("New Request", "${if (r.str("type") == "movie") "Movie" else "TV"} request from ${r.at("requestedBy").str("displayName") ?: "someone"}") }
        else {
            val k = Kind.entries.first { it.service == name }
            Arr(k, s).history(25).filter { it.str("eventType") in if (k == Kind.MUSIC) setOf("trackFileImported", "downloadImported") else setOf("downloadFolderImported") }.map { r ->
                val body = when (k) {
                    Kind.TV -> listOfNotNull(r.at("series").str("title"), r.at("episode")?.let { "S%02dE%02d".format(it.int("seasonNumber") ?: 0, it.int("episodeNumber") ?: 0) }, r.at("episode").str("title"))
                    Kind.MOVIE -> listOfNotNull(r.at("movie").str("title"))
                    Kind.MUSIC -> listOfNotNull(r.at("artist").str("artistName"), r.at("album").str("title"))
                }.joinToString(" - ").ifEmpty { r.str("sourceTitle") ?: "" }
                (r.int("id") ?: 0) to News(when (k) { Kind.TV -> "New Episode Downloaded"; Kind.MOVIE -> "New Movie Downloaded"; Kind.MUSIC -> "New Album Downloaded" }, body)
            }
        }
        // An album is one piece of news, however many tracks it came as.
        if (last != null) all += found.filter { it.first > last }.map { it.second }.distinct()
        val newest = maxOf(found.maxOfOrNull { it.first } ?: 0, last ?: 0)
        if (newest != last) store.write(SEEN, store.read<Map<String, Int>>(SEEN).orEmpty() + (name to newest))
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("WalkerLab", "Couldn't check $name", e) }
    return all
}
/** Several at once are said in one go. */
fun List<News>.summary(): News? = when (size) { 0 -> null; 1 -> first(); else -> News("WalkerLab", "$size new items - " + take(3).joinToString(", ") { it.body } + if (size > 3) "…" else "") }
