package com.jaso1000.walkerlab.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }

/**
 * Services' answers are kept as they came rather than turned into classes: Sonarr, Radarr and Lidarr
 * expect a whole title back when one thing about it changes, and every version adds fields. These read
 * one field each, and a missing or odd one is just null.
 */
typealias J = JsonObject

fun JsonElement?.at(k: String): JsonElement? = (this as? JsonObject)?.get(k)?.takeIf { it !is JsonNull }
fun JsonElement?.str(k: String): String? = (at(k) as? JsonPrimitive)?.contentOrNull
fun JsonElement?.dbl(k: String): Double? = str(k)?.toDoubleOrNull()
fun JsonElement?.long(k: String): Long? = str(k)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
fun JsonElement?.int(k: String): Int? = long(k)?.toInt()
fun JsonElement?.yes(k: String): Boolean = str(k).let { it == "true" || it == "1" }
fun JsonElement?.objects(): List<J> = (this as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
fun JsonElement?.list(k: String): List<J> = at(k).objects()
fun JsonElement?.strs(k: String): List<String> = (at(k) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
fun JsonElement?.ints(k: String): List<Int> = strs(k).mapNotNull { it.toDoubleOrNull()?.toInt() }

fun toJson(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to toJson(x) })
    is Iterable<*> -> JsonArray(v.map(::toJson))
    else -> error("Can't put ${v::class} in JSON")
}
fun obj(vararg p: Pair<String, Any?>): J = JsonObject(p.associate { (k, v) -> k to toJson(v) })
/** Like [obj], but leaves out what's null (a WalkerLab server reads a null as a value). */
fun some(vararg p: Pair<String, Any?>): J = obj(*p.filter { it.second != null }.toTypedArray())
fun J.with(vararg p: Pair<String, Any?>): J = JsonObject(this + p.associate { (k, v) -> k to toJson(v) })
fun parse(text: String): JsonElement? = runCatching { json.parseToJsonElement(text) }.getOrNull()
