package com.jaso1000.walkerlab.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class ServiceConfig(
    val baseUrl: String = "", val apiKey: String = "", val username: String? = null, val password: String? = null, val trustedCertFingerprint: String? = null,
    /** Set when a WalkerLab server holds the real one: it never sends keys here. */
    val isConfigured: Boolean? = null, val hasApiKey: Boolean? = null, val hasPassword: Boolean? = null,
) {
    val base get() = baseUrl.trim().trimEnd('/')
}

private val JSON_TYPE = "application/json".toMediaType()

/**
 * One connected service. Without a server it's called directly, the way each likes it; signed in to a
 * WalkerLab server, everything goes through that and the keys stay there.
 */
data class Svc(val name: String, val config: ServiceConfig, val profile: String, val server: ServerSession? = null) {
    private val label get() = serviceMeta(name).label

    suspend fun get(path: String, vararg params: Pair<String, Any?>) = call(path, params = params.text())
    suspend fun post(path: String, body: JsonElement? = null, vararg params: Pair<String, Any?>) = call(path, "POST", params.text(), body)
    suspend fun put(path: String, body: JsonElement) = call(path, "PUT", body = body)
    suspend fun delete(path: String, body: JsonElement? = null, vararg params: Pair<String, Any?>) = call(path, "DELETE", params.text(), body)
    private fun Array<out Pair<String, Any?>>.text() = filter { it.second != null }.associate { it.first to it.second.toString() }

    suspend fun call(path: String, method: String = "GET", params: Map<String, String> = emptyMap(), body: JsonElement? = null, form: Map<String, String>? = null): JsonElement {
        if (server != null) return server.raw("POST", "/api/proxy/$profile/$name", some(
            "path" to path, "method" to method, "params" to params, "body" to body, "form" to form,
            "configOverride" to some("baseUrl" to config.baseUrl, "apiKey" to config.apiKey, "username" to config.username, "password" to config.password, "trustedCertFingerprint" to config.trustedCertFingerprint),
        ))
        return when (name) {
            "tmdb" -> checked(send("https://api.themoviedb.org/3$path", method, params + ("api_key" to config.apiKey), body), "status_message")
            "omdb" -> checked(send("https://www.omdbapi.com/", method, params + ("apikey" to config.apiKey)), "Error")
            "lastfm" -> checked(send("https://ws.audioscrobbler.com/2.0/", method, params + mapOf("api_key" to config.apiKey, "format" to "json"))).also { if (it.at("error") != null) throw ApiError(it.str("message") ?: "Last.fm couldn’t do that.") }
            "sabnzbd" -> checked(send(config.base + path, method, params + ("apikey" to config.apiKey))).also { r -> r.str("error")?.let { throw ApiError(it) } }
            "tautulli" -> {
                val r = checked(send(config.base + path, method, params + ("apikey" to config.apiKey))).at("response")
                if (r.str("result") != "success") throw ApiError(r.str("message") ?: "Tautulli couldn’t do that.")
                r.at("data") ?: JsonNull
            }
            "nzbget" -> {
                val auth = if (config.apiKey.isNotBlank()) "Bearer ${config.apiKey}" else Credentials.basic(config.username ?: "", config.password ?: "")
                val r = checked(send(config.base + path, method, params, body, headers = mapOf("Authorization" to auth)))
                r.at("error")?.let { throw ApiError(it.str("message") ?: "NZBGet couldn’t do that.") }
                r.at("result") ?: JsonNull
            }
            "qbittorrent" -> qbittorrent(path, method, params, form)
            "transmission" -> transmission(path, body)
            else -> checked(send(config.base + path, method, params, body, headers = mapOf("X-Api-Key" to config.apiKey)))
        }
    }

    /** The answer as it came, for long lists that are read straight into something smaller (Sonarr, Radarr and Lidarr only). */
    suspend fun text(path: String): String {
        val a = if (server != null) server.answer("POST", "/api/proxy/$profile/$name", some("path" to path, "method" to "GET", "configOverride" to obj("baseUrl" to config.baseUrl, "apiKey" to config.apiKey)))
        else send(config.base + path, "GET", headers = mapOf("X-Api-Key" to config.apiKey))
        if (!a.ok) checked(a)
        return a.text
    }

    private suspend fun send(url: String, method: String, params: Map<String, String> = emptyMap(), body: JsonElement? = null, form: Map<String, String>? = null, headers: Map<String, String> = emptyMap()): Answer {
        val u = url.toHttpUrlOrNull() ?: throw ApiError("The address for $label doesn’t look right.")
        val full = u.newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val rb = when {
            form != null -> FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
            body != null -> body.toString().toRequestBody(JSON_TYPE)
            method == "GET" || method == "DELETE" -> null
            else -> ByteArray(0).toRequestBody(JSON_TYPE)
        }
        return Http.send(Request.Builder().url(full).method(method, rb).apply { headers.forEach { (k, v) -> header(k, v) } }.build(), Http.clientFor(name, config))
    }

    /** The answer, or what went wrong in the service's own words when it has any. */
    private fun checked(a: Answer, words: String = "message"): JsonElement {
        if (!a.ok) {
            val b = a.body
            val said = b.str(words) ?: b.str("message") ?: b.str("errorMessage") ?: b.objects().firstOrNull().str("errorMessage")
            throw ApiError(
                said?.takeIf { it.isNotBlank() } ?: when (a.code) {
                    401, 403 -> "$label didn’t accept the API key or sign-in (${a.code})."
                    404 -> "$label doesn’t have that (404)."
                    else -> "$label answered ${a.code} ${a.reason}".trim()
                }, a.code,
            )
        }
        return if (a.text.isBlank()) JsonNull else a.body ?: JsonPrimitive(a.text)
    }

    private suspend fun qbittorrent(path: String, method: String, params: Map<String, String>, form: Map<String, String>?): JsonElement {
        val key = config.apiKey.trim()
        val headers = buildMap { put("Referer", config.base); if (key.isNotEmpty()) put("Authorization", "Bearer $key") }
        suspend fun go() = send(config.base + path, method, params, form = form, headers = headers)
        var r = go()
        if ((r.code == 401 || r.code == 403) && key.isEmpty() && (!config.username.isNullOrEmpty() || !config.password.isNullOrEmpty())) {
            val login = send("${config.base}/api/v2/auth/login", "POST", form = mapOf("username" to (config.username ?: ""), "password" to (config.password ?: "")), headers = headers)
            if (!login.ok || login.text.trim().let { it.isNotEmpty() && it != "Ok." }) throw ApiError("qBittorrent didn’t accept the username and password.", 401)
            r = go()
        }
        return checked(r)
    }

    private suspend fun transmission(path: String, body: JsonElement?): JsonElement {
        val headers = buildMap {
            if (!config.username.isNullOrBlank() || !config.password.isNullOrEmpty()) put("Authorization", Credentials.basic(config.username?.trim() ?: "", config.password ?: ""))
            else if (config.apiKey.isNotBlank()) put("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        suspend fun go() = send(config.base + path, "POST", body = body, headers = headers + (sessions[config.base]?.let { mapOf("X-Transmission-Session-Id" to it) } ?: emptyMap()))
        var r = go()
        if (r.code == 409) { r.headers["X-Transmission-Session-Id"]?.let { sessions[config.base] = it }; r = go() }
        val j = checked(r)
        if (j.str("result") != "success") throw ApiError(j.str("result") ?: "Transmission couldn’t do that.")
        return j.at("arguments") ?: obj()
    }

    private companion object { val sessions = ConcurrentHashMap<String, String>() }
}

/** A WalkerLab server this app is signed in to. Without a `sessionId` it needs signing in again. */
@Serializable
data class ServerSession(val url: String, val username: String = "", val sessionId: String? = null, val imageToken: String? = null) {
    suspend fun raw(method: String, path: String, body: JsonElement? = null): JsonElement = answer(method, path, body).body ?: JsonNull

    suspend fun answer(method: String, path: String, body: JsonElement? = null): Answer {
        val rb = body?.toString()?.toRequestBody(JSON_TYPE) ?: if (method == "GET" || method == "DELETE") null else ByteArray(0).toRequestBody(JSON_TYPE)
        val u = (url + path).toHttpUrlOrNull() ?: throw ApiError("The server’s address doesn’t look right.")
        val a = Http.send(Request.Builder().url(u).method(method, rb).apply { sessionId?.let { header("Authorization", "Bearer $it") } }.build())
        if (!a.ok) {
            // Only the server's own "you're signed out" carries this header; a service's refusal doesn't.
            if (a.code == 401 && a.headers["WWW-Authenticate"] != null) Server.signedOut(this)
            throw ApiError(a.body.str("error") ?: "Your WalkerLab server answered ${a.code}.", a.code)
        }
        return a
    }

    /** A picture only the server can fetch. */
    fun image(path: String, vararg params: Pair<String, String>): String? = imageToken?.let { t ->
        (url + path).toHttpUrlOrNull()?.newBuilder()?.apply { params.forEach { (k, v) -> addQueryParameter(k, v) }; addQueryParameter("token", t) }?.build()?.toString()
    }
}

/** Signing in to a WalkerLab server. */
object Server {
    /** Told when a server says a session is over. */
    var signedOut: (ServerSession) -> Unit = {}

    fun address(input: String): String {
        var url = input.trim().trimEnd('/')
        if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
            val host = url.substringBefore('/')
            val home = Regex("^(\\d+\\.){3}\\d+(:\\d+)?$").matches(host) || '.' !in host || Regex(":\\d+$").containsMatchIn(host)
            url = (if (home) "http://" else "https://") + url
        }
        return url.removeSuffix("/api")
    }

    suspend fun signIn(input: String, username: String, password: String): ServerSession {
        if (input.isBlank()) throw ApiError("Enter your server’s address.")
        val url = address(input)
        val u = "$url/api/auth/login".toHttpUrlOrNull() ?: throw ApiError("That address doesn’t look right.")
        val a = try {
            Http.send(Request.Builder().url(u).post(obj("username" to username.trim(), "password" to password).toString().toRequestBody(JSON_TYPE)).build())
        } catch (e: ApiError) { throw ApiError("Couldn’t reach $url. Check the address and that this device can reach it.") }
        when {
            a.code == 409 -> throw ApiError("This server has no account yet. Open it in a browser first to create the admin account.")
            a.code == 404 -> throw ApiError("$url doesn’t look like a WalkerLab server.")
            !a.ok -> throw ApiError(a.body.str("error") ?: "Signing in failed (${a.code}).", a.code)
        }
        val id = a.body.str("sessionId")
        val token = a.body.str("imageToken")
        if (id == null || token == null) throw ApiError("This WalkerLab server is too old for the app to connect to. Update the Docker container first.")
        return ServerSession(url, a.body.str("username") ?: username.trim(), id, token)
    }
}
