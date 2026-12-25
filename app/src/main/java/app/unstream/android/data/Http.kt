package app.unstream.android.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/** Provider failure with a simple English message. UI localizes by kind. */
class ProviderException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

const val BROWSER_UA =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0 Safari/537.36"

data class HttpResult(val code: Int, val body: String) {
    val isSuccessful: Boolean get() = code in 200..299
}

/**
 * One shared OkHttp client for every provider. Calls are cancellable: when
 * the coroutine is cancelled the OkHttp call is cancelled with it, which is
 * what makes the search fan-out timeouts real.
 */
class HttpClient(private val proxy: java.net.Proxy? = null) {
    val okHttp: OkHttpClient = baseBuilder().build()

    /**
     * Fallback client resolving through DNS over HTTPS. On networks where
     * provider hostnames are poisoned or filtered at the DNS layer, the
     * system resolver returns wrong addresses and every provider fails at
     * once even though the connection itself works. Retrying the same
     * request with DoH resolution fixes that class of failure. Only used
     * after a primary failure, so normal searches pay nothing for it.
     */
    private val dohClient: OkHttpClient by lazy {
        val bootstrap = baseBuilder().build()
        val doh = DnsOverHttps.Builder()
            .client(bootstrap)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrlOrNull()!!)
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1"),
            )
            .build()
        baseBuilder().dns(doh).build()
    }

    private fun baseBuilder(): OkHttpClient.Builder = OkHttpClient.Builder()
        .apply { if (proxy != null) proxy(proxy) }
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)

    suspend fun get(
        url: HttpUrl,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Long = 15,
    ): HttpResult {
        // Retry policy matters on a VPN with fake-IP DNS (198.18.x.x
        // answers, exactly what a real connection test showed): the
        // tunnel routes those fake addresses, so resolving real
        // addresses through DoH bypasses the tunnel and the retry
        // hangs or dies on a filtered direct route, turning one
        // transient socket failure into a dead provider. So: DNS
        // failures retry through DoH, every other network failure
        // retries once through the same primary route.
        try {
            return execute(okHttp, url, headers, timeoutSec)
        } catch (e: java.net.UnknownHostException) {
            delay(300)
            return execute(dohClient, url, headers, timeoutSec)
        } catch (e: IOException) {
            delay(400)
            return execute(okHttp, url, headers, timeoutSec)
        }
    }

    private suspend fun execute(
        client: OkHttpClient,
        url: HttpUrl,
        headers: Map<String, String>,
        timeoutSec: Long,
    ): HttpResult {
        val request = Request.Builder().url(url).apply {
            // Browser identity on every request. Several catalog CDNs
            // throttle or reject the default okhttp user agent, and a
            // missing Accept header gets HTML error pages from some APIs.
            header("User-Agent", BROWSER_UA)
            header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            header("Accept-Language", "en-US,en;q=0.9")
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        val call = client.newCall(request)
        call.timeout().timeout(timeoutSec, TimeUnit.SECONDS)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val body = response.body?.let { readCapped(it, MAX_BODY_BYTES) }
                            ?.toString(Charsets.UTF_8).orEmpty()
                        if (cont.isActive) cont.resume(HttpResult(response.code, body))
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } finally {
                        response.close()
                    }
                }
            })
        }
    }

    /**
     * POST a JSON body. Uses the same DNS-over-HTTPS fallback as [get], so
     * services behind a filtered resolver stay reachable. Headers override
     * the defaults, which lets the recognition client present its own
     * Android client identity.
     */
    suspend fun postJson(
        url: HttpUrl,
        body: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Long = 35,
    ): HttpResult {
        fun buildRequest(): Request = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .apply {
                headers.forEach { (k, v) -> header(k, v) }
                if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
                    header("Accept", "application/json")
                }
            }
            .build()
        try {
            return executePost(okHttp, buildRequest(), timeoutSec)
        } catch (e: java.net.UnknownHostException) {
            delay(200)
            return executePost(dohClient, buildRequest(), timeoutSec)
        } catch (e: IOException) {
            return executePost(dohClient, buildRequest(), timeoutSec)
        }
    }

    private suspend fun executePost(
        client: OkHttpClient,
        request: Request,
        timeoutSec: Long,
    ): HttpResult {
        val call = client.newCall(request)
        call.timeout().timeout(timeoutSec, TimeUnit.SECONDS)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val body = response.body?.let { readCapped(it, MAX_BODY_BYTES) }
                            ?.toString(Charsets.UTF_8).orEmpty()
                        if (cont.isActive) cont.resume(HttpResult(response.code, body))
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } finally {
                        response.close()
                    }
                }
            })
        }
    }

    /** Raw single attempt for diagnostics: no retry, exact error kept. */
    suspend fun probe(url: String, timeoutSec: Long = 8): HttpResult {
        val parsed = url.toHttpUrlOrNull() ?: throw ProviderException("other: bad URL")
        return execute(okHttp, parsed, emptyMap(), timeoutSec)
    }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Long = 15,
    ): HttpResult {
        val parsed = url.toHttpUrlOrNull() ?: throw ProviderException("other: bad URL")
        return get(parsed, headers, timeoutSec)
    }

    /** GET expecting JSON. [provider] names the service in error messages. */
    suspend fun getJson(
        url: HttpUrl,
        provider: String,
        headers: Map<String, String> = emptyMap(),
        timeoutSec: Long = 15,
    ): JSONObject {
        val result = try {
            get(url, headers, timeoutSec)
        } catch (e: IOException) {
            throw ProviderException("network: could not reach $provider: ${e.message}", e)
        }
        if (!result.isSuccessful) {
            throw ProviderException("other: $provider returned HTTP ${result.code}")
        }
        return try {
            JSONObject(result.body)
        } catch (e: Exception) {
            throw ProviderException("other: $provider returned an unreadable response", e)
        }
    }

    suspend fun getBytes(url: String, timeoutSec: Long = 10): ByteArray? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        val request = Request.Builder().url(parsed)
            .header("User-Agent", BROWSER_UA).build()
        val call = okHttp.newCall(request)
        call.timeout().timeout(timeoutSec, TimeUnit.SECONDS)
        return try {
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val bytes = if (response.isSuccessful) {
                                response.body?.let { readCapped(it, MAX_BYTES) }
                            } else {
                                null
                            }
                            if (cont.isActive) cont.resume(bytes)
                        } catch (e: Exception) {
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            response.close()
                        }
                    }
                })
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Stream a body with a hard cap. Provider pages and covers are small;
     * an unbounded read lets one bad response eat the heap on a 4 GB phone.
     * Throws IOException past the cap so callers treat it as a failure.
     */
    private fun readCapped(body: okhttp3.ResponseBody, cap: Int): ByteArray {
        val source = body.source()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = source.read(buffer)
            if (read == -1) break
            if (out.size() + read > cap) {
                throw IOException("response larger than $cap bytes")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private companion object {
        // Spotify embed and SoundCloud bundles are the big ones.
        const val MAX_BODY_BYTES = 8 * 1024 * 1024
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}

fun httpUrl(base: String, params: Map<String, String> = emptyMap()): HttpUrl {
    val builder = (base.toHttpUrlOrNull() ?: throw ProviderException("other: bad URL $base"))
        .newBuilder()
    params.forEach { (k, v) ->
        builder.removeAllQueryParameters(k)
        builder.addQueryParameter(k, v)
    }
    return builder.build()
}

// Small org.json accessors. Missing, JSON null and blank all read as null.

fun JSONObject.s(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).trim().ifEmpty { null }
}

fun JSONObject.i(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val v = optInt(key, Int.MIN_VALUE)
    return if (v == Int.MIN_VALUE) null else v
}

fun JSONObject.l(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    val v = optLong(key, Long.MIN_VALUE)
    return if (v == Long.MIN_VALUE) null else v
}

fun JSONObject.d(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val v = optDouble(key, Double.NaN)
    return if (v.isNaN()) null else v
}

fun JSONObject.obj(key: String): JSONObject? =
    if (has(key) && !isNull(key)) optJSONObject(key) else null

fun JSONObject.arr(key: String): JSONArray? =
    if (has(key) && !isNull(key)) optJSONArray(key) else null

fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONObject.yearOf(key: String): String? =
    s(key)?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }
