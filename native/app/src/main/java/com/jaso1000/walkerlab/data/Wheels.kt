package com.jaso1000.walkerlab.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.time.Instant
import kotlin.random.Random

/** Something on a wheel. `id` is unique within one, e.g. "movie-603". */
@Serializable
data class WheelItem(val id: String, val mediaType: String, val libraryId: Int? = null, val tmdbId: Int? = null, val title: String = "", val posterUrl: String? = null)

/** One from the library, or from TMDB. */
fun wheelItem(type: String, libraryId: Int, title: String, poster: String?, tmdbId: Int? = null) = WheelItem("$type-$libraryId", type, libraryId, tmdbId, title, poster)
fun wheelItem(t: TmdbItem) = t.typeOr("movie").let { WheelItem("$it-tmdb-${t.id}", it, null, t.id, t.label, Img.poster(t.posterPath)) }

/** A named set of titles to pick from at random. Shared ones can be seen and changed by every other profile and user. */
@Serializable
data class Wheel(
    val id: String, val name: String, val items: List<WheelItem> = emptyList(), val removeAfterSpin: Boolean = false, val shared: Boolean = false,
    val createdAt: String = Instant.now().toString(), val updatedAt: String = createdAt,
)

fun newWheelId() = "w" + System.currentTimeMillis().toString(36) + Random.nextLong(1_000_000_000L).toString(36)

/** The profile's wheels, kept on this device or on the server. */
class Wheels(private val app: AppState) {
    suspend fun all(): List<Wheel> = app.loadWheels().objects().mapNotNull { runCatching { json.decodeFromJsonElement<Wheel>(it) }.getOrNull() }
    suspend fun save(w: Wheel) = app.saveWheel(json.encodeToJsonElement(w.copy(updatedAt = Instant.now().toString())) as J)
    suspend fun delete(id: String) = app.saveWheel(obj("id" to id), delete = true)
    /** Takes titles off the saved wheel, from its latest copy (someone else may have changed a shared one). */
    suspend fun remove(id: String, items: Set<String>) { all().find { it.id == id }?.let { w -> save(w.copy(items = w.items.filterNot { it.id in items })) } }
}

// ---- The spin ----
// A strip of the wheel's posters, over and over, slides under a pointer and slows to a stop on a title
// picked beforehand. 45% of the time (3 titles or more) it's one of four near misses.
const val SPIN_MS = 5200
private const val MAX_LAPS = 16
private const val MIN_LAPS = 6
fun lapsFor(n: Int) = (MAX_LAPS * 30 / n.coerceAtLeast(1)).coerceIn(MIN_LAPS, MAX_LAPS)

enum class SpinEase { Out, InOut, InOutQuad }

/** One move of the strip: to the tile `to`, counted over all laps. */
data class SpinMove(val to: Int, val ms: Int, val ease: SpinEase)

fun planSpin(count: Int, target: Int, r: Random = Random): List<SpinMove> {
    val laps = lapsFor(count)
    val end = (laps - 3 - r.nextInt(2)) * count + target
    fun move(to: Int, share: Double, ease: SpinEase) = SpinMove(to.coerceIn(0, laps * count - 1), (SPIN_MS * share).toInt(), ease)
    return when (if (count >= 3 && r.nextDouble() < 0.45) 1 + r.nextInt(4) else 0) {
        // Brakes hard at a wrong one, then carries on.
        1 -> { val share = 0.55 + r.nextDouble() * 0.15; listOf(move(end - (2 + r.nextInt(3)), share, SpinEase.Out), move(end, 1 - share, SpinEase.InOut)) }
        // Two wrong ones.
        2 -> listOf(move(end - (7 + r.nextInt(3)), 0.42, SpinEase.Out), move(end - (2 + r.nextInt(3)), 0.33, SpinEase.InOut), move(end, 0.25, SpinEase.InOut))
        // Rolls past, then back.
        3 -> listOf(move(end + 1 + r.nextInt(2), 0.85, SpinEase.Out), move(end, 0.15, SpinEase.InOutQuad))
        // Almost stops one short, then creeps on.
        4 -> listOf(move(end - 1, 0.82, SpinEase.Out), move(end, 0.18, SpinEase.InOut))
        else -> listOf(move(end, 1.0, SpinEase.Out))
    }
}
