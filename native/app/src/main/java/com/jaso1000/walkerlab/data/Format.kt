package com.jaso1000.walkerlab.data

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private fun f(d: Double, places: Int) = String.format(Locale.ENGLISH, "%.${places}f", d)

fun bytes(b: Long?): String {
    val n = (b ?: 0).toDouble()
    return when {
        n >= 1e12 * 1.0995 -> f(n / (1L shl 40).toDouble(), 2) + " TB"
        n >= 1L shl 30 -> f(n / (1L shl 30), 1) + " GB"
        n >= 1L shl 20 -> f(n / (1L shl 20), 0) + " MB"
        n > 0 -> f(n / 1024, 0) + " KB"
        else -> "0 MB"
    }
}
fun speed(perSecond: Long): String = if (perSecond <= 0) "0 KB/s" else if (perSecond < 1L shl 20) "${perSecond / 1024} KB/s" else f(perSecond / 1048576.0, 1) + " MB/s"
fun bitrate(kbps: Long): String = if (kbps >= 1_000_000) f(kbps / 1e6, 1) + " Gbit" else f(kbps / 1000.0, 1) + " Mbit"
/** "2d 3h", "1h 20m", "45s". */
fun lasting(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s"
    seconds < 3600 -> "${seconds / 60}m"
    seconds < 86400 -> "${seconds / 3600}h ${seconds % 3600 / 60}m"
    else -> "${seconds / 86400}d ${seconds % 86400 / 3600}h"
}

/** A moment, however a service writes it. A day on its own is that day here. */
fun moment(s: String?): ZonedDateTime? = s?.takeIf { it.length >= 10 && !it.startsWith("0001") }?.let { t ->
    runCatching { OffsetDateTime.parse(t).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull() ?: runCatching { LocalDate.parse(t.take(10)).atStartOfDay(ZoneId.systemDefault()) }.getOrNull()
}
fun moment(seconds: Long): ZonedDateTime = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault())
private fun of(p: String) = DateTimeFormatter.ofPattern(p, Locale.ENGLISH)

fun ZonedDateTime.day(): String = format(of("d MMM yyyy"))
fun ZonedDateTime.month(): String = format(of("MMMM yyyy"))
fun ZonedDateTime.time(): String = format(of("h:mm a")).lowercase()
fun ZonedDateTime.ago(): String {
    val m = ChronoUnit.MINUTES.between(this, ZonedDateTime.now())
    return when {
        m < 1 -> "Just now"
        m < 60 -> "${m}m ago"
        m < 60 * 24 -> "${m / 60}h ago"
        m < 60 * 24 * 7 -> "${m / 60 / 24}d ago"
        else -> day()
    }
}
/** "Today", "Tomorrow" or "in 5 days", up to two months off. */
fun countdown(s: String?): String? = when (val n = moment(s)?.let { ChronoUnit.DAYS.between(LocalDate.now(), it.toLocalDate()) }) {
    0L -> "Today"; 1L -> "Tomorrow"; in 2L..60L -> "in $n days"; else -> null
}
/** A day as a heading: "Today", "Tomorrow", "Friday 26 December". */
fun ZonedDateTime.heading(): String = when (ChronoUnit.DAYS.between(LocalDate.now(), toLocalDate())) { 0L -> "Today"; 1L -> "Tomorrow"; else -> format(of("EEEE d MMMM")) }

fun sentence(s: String?): String = s.orEmpty().replace('_', ' ').replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase().replaceFirstChar { it.uppercase() }
fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (abs(n) == 1) one else many}"

/** What a history entry is called. */
fun happened(event: String?): String = when {
    event == null -> ""
    event == "grabbed" -> "Grabbed"
    event == "downloadFolderImported" || event == "downloadImported" -> "Imported"
    event == "trackFileImported" -> "Track imported"
    event.endsWith("FileDeleted") -> "File deleted"
    event.endsWith("FileRenamed") -> "Renamed"
    event.endsWith("FileRetagged") -> "Retagged"
    event.endsWith("FolderImported") -> "Imported"
    event == "downloadFailed" -> "Download failed"
    else -> sentence(event)
}
