package com.jaso1000.walkerlab.data

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiError(message: String, val status: Int = 0) : Exception(message)

/** An answer, read in full. */
class Answer(val code: Int, val text: String, val headers: okhttp3.Headers, val reason: String) {
    val ok get() = code in 200..299
    val body: JsonElement? get() = parse(text)
}

/** One OkHttp client for services and pictures. */
object Http {
    /** Plex's own catalogue, which says what a title's page there is called. */
    suspend fun plex(title: String, movie: Boolean): kotlinx.serialization.json.JsonElement {
        val u = "https://discover.provider.plex.tv/library/search".toHttpUrl().newBuilder().addQueryParameter("query", title).addQueryParameter("limit", "15")
            .addQueryParameter("searchTypes", if (movie) "movies" else "tv").addQueryParameter("searchProviders", "discover").build()
        return send(Request.Builder().url(u).header("Accept", "application/json").build()).let { a -> a.body?.takeIf { a.ok } ?: throw ApiError("Plex answered ${a.code}.") }
    }
    /** A public address that needs no key. */
    suspend fun json(url: String, vararg params: Pair<String, String>): kotlinx.serialization.json.JsonElement {
        val u = url.toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val a = send(Request.Builder().url(u).build())
        return a.body?.takeIf { a.ok } ?: throw ApiError("${u.host} answered ${a.code}.", a.code)
    }

    lateinit var client: OkHttpClient
    /** qBittorrent signs in with a cookie; nothing else should be sent any. */
    private val cookies by lazy {
        client.newBuilder().cache(null).cookieJar(object : CookieJar {
            private val jar = ConcurrentHashMap<String, List<Cookie>>()
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { jar["${url.host}:${url.port}"] = cookies }
            override fun loadForRequest(url: HttpUrl) = jar["${url.host}:${url.port}"].orEmpty()
        }).build()
    }
    private val pinned = ConcurrentHashMap<String, OkHttpClient>()

    fun init(ctx: Context) {
        client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(150, TimeUnit.SECONDS) // a search of every indexer is slow
            .cache(okhttp3.Cache(File(ctx.cacheDir, "http"), 50L * 1024 * 1024)).build()
    }

    fun clientFor(service: String, c: ServiceConfig): OkHttpClient {
        val pin = c.trustedCertFingerprint
        return when {
            service == "qbittorrent" -> cookies
            !pin.isNullOrBlank() && c.baseUrl.startsWith("https://", true) -> pinned.getOrPut(pin) { trusting(pin) }
            else -> client
        }
    }

    suspend fun send(r: Request, with: OkHttpClient = client): Answer = suspendCancellableCoroutine { k ->
        val call = with.newCall(r)
        k.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (!k.isCancelled) k.resumeWithException(ApiError(plainly(e, r.url))) }
            override fun onResponse(call: Call, response: Response) {
                val a = try { response.use { Answer(it.code, it.body?.string().orEmpty(), it.headers, it.message) } } catch (e: IOException) { if (!k.isCancelled) k.resumeWithException(ApiError(plainly(e, r.url))); return }
                if (!k.isCancelled) k.resume(a)
            }
        })
    }

    private fun plainly(e: IOException, u: HttpUrl) = when (e) {
        is java.net.UnknownHostException -> "Couldn’t find ${u.host}."
        is java.net.SocketTimeoutException -> "${u.host} took too long to answer."
        is javax.net.ssl.SSLException -> "Couldn’t make a secure connection to ${u.host}. ${e.message ?: ""}".trim()
        is java.net.ConnectException -> "Couldn’t reach ${u.host}:${u.port}."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "Couldn’t reach ${u.host}."
    }

    // ---- A certificate the device doesn't know (Portainer's own, usually), trusted by its fingerprint ----
    fun fingerprint(c: X509Certificate) = MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString(":") { "%02X".format(it) }
    private fun same(a: String, b: String) = a.filter { it.isLetterOrDigit() }.equals(b.filter { it.isLetterOrDigit() }, true)

    private val system: X509TrustManager by lazy {
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private fun trusting(pin: String): OkHttpClient {
        val tm = @SuppressLint("CustomX509TrustManager") object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = system.checkClientTrusted(chain, type)
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
                if (same(fingerprint(chain[0]), pin)) return
                try { system.checkServerTrusted(chain, type) } catch (e: CertificateException) { throw CertificateException("Its certificate isn’t the one you trusted.") }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
        }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        return client.newBuilder().cache(null).sslSocketFactory(ssl.socketFactory, tm).hostnameVerifier { host, s ->
            HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s) || runCatching { same(fingerprint(s.peerCertificates[0] as X509Certificate), pin) }.getOrDefault(false)
        }.build()
    }

    /** The certificate an address shows, whoever signed it, to put in front of the person before trusting it. */
    suspend fun certificate(address: String): X509Certificate = withContext(Dispatchers.IO) {
        val u = address.toHttpUrlOrNull() ?: throw ApiError("That address doesn’t look right.")
        var seen: Array<X509Certificate>? = null
        // Only looks: nothing is sent over this connection, and it's closed straight after.
        val look = @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager") object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) { seen = chain }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        try {
            java.net.Socket().use { raw ->
                raw.connect(java.net.InetSocketAddress(u.host, u.port), 10_000)
                raw.soTimeout = 10_000
                (SSLContext.getInstance("TLS").apply { init(null, arrayOf(look), null) }.socketFactory.createSocket(raw, u.host, u.port, true) as SSLSocket).use { it.startHandshake() }
            }
        } catch (e: IOException) { if (seen == null) throw ApiError(plainly(e, u)) }
        seen?.firstOrNull() ?: throw ApiError("${u.host} didn’t show a certificate.")
    }
}
