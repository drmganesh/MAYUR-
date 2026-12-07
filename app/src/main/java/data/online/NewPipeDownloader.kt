package data.online

import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Structured transport exception thrown for empty or fatal HTTP 5xx server responses
 * so upper layers can classify temporary server failures and apply bounded retry/backoff.
 */
class HttpTransportException(
    val statusCode: Int,
    val statusMessage: String,
    val requestHost: String,
    message: String = "HTTP $statusCode $statusMessage from $requestHost"
) : IOException(message)

/**
 * Ephemeral, thread-safe in-memory [CookieJar] preserving session, consent (SOCS/CONSENT),
 * and visitor cookies across NewPipe Innertube and media CDN requests without disk persistence.
 */
internal class SessionCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host
        val now = System.currentTimeMillis()
        synchronized(store) {
            val current = store.getOrPut(host) { mutableListOf() }
            current.removeAll { it.expiresAt < now }
            for (incoming in cookies) {
                current.removeAll { it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path }
                if (incoming.expiresAt >= now && incoming.value.isNotEmpty()) {
                    current.add(incoming)
                }
            }
            if (current.size > 64) {
                val excess = current.size - 64
                repeat(excess) { current.removeAt(0) }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        synchronized(store) {
            val matched = mutableListOf<Cookie>()
            val it = store.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                entry.value.removeAll { c -> c.expiresAt < now }
                if (entry.value.isEmpty()) {
                    it.remove()
                    continue
                }
                for (cookie in entry.value) {
                    if (cookie.matches(url)) {
                        matched.add(cookie)
                    }
                }
            }
            return matched
        }
    }
}

/**
 * OkHttp-backed [Downloader] for NewPipeExtractor.
 * Handles headers, Content-Type preservation, transparent gzip compression, localization,
 * session cookies, redirects, charset decoding, timeouts, HTTP status validation, and rate-limit detection.
 */
class NewPipeDownloader(
    val okHttpClient: OkHttpClient = createDefaultClient()
) : Downloader() {

    /**
     * Dedicated streaming client derived from [okHttpClient] so it reuses the exact same
     * [ConnectionPool], [Dispatcher], and [CookieJar] (warm DNS/TLS/HTTP2 sockets) while
     * disabling whole-call timeout (`callTimeout = 0`) so long progressive audio streams
     * are never abruptly aborted mid-track.
     */
    val mediaStreamingClient: OkHttpClient by lazy {
        createMediaStreamingClient(okHttpClient)
    }

    companion object {
        private const val TAG = "NewPipeDownloader"

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        fun createDefaultClient(): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 12
            }
            return OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .cookieJar(SessionCookieJar())
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .addNetworkInterceptor(
                    util.SecureUrlValidator.createSafeRedirectGuardInterceptor(
                        allowHttp = false,
                        allowPrivateHosts = false
                    )
                )
                .build()
        }

        fun createMediaStreamingClient(baseClient: OkHttpClient = createDefaultClient()): OkHttpClient {
            return baseClient.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                // Critical for progressive/range audio streaming: never cap total open stream duration
                .callTimeout(0, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        if (data.network.InternetActivityProtectionController.shouldBlockBackgroundNetwork()) {
            throw util.InternetActivityBlockedException()
        }
        val httpMethod = request.httpMethod()
        val url = request.url()
        val parsedUrl = util.SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = url,
            allowHttp = false,
            allowPrivateHosts = false
        ) ?: throw IOException("Blocked unsafe or unsupported NewPipe request URL")

        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val explicitContentType = headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
            ?.firstOrNull()
            ?.toMediaTypeOrNull()

        val requestBody: RequestBody? = when {
            dataToSend != null -> dataToSend.toRequestBody(explicitContentType)
            httpMethod.equals("POST", ignoreCase = true) ||
                httpMethod.equals("PUT", ignoreCase = true) ||
                httpMethod.equals("PATCH", ignoreCase = true) -> {
                ByteArray(0).toRequestBody(explicitContentType)
            }
            else -> null
        }

        val okBuilder = okhttp3.Request.Builder()
            .url(parsedUrl)
            .method(httpMethod, requestBody)

        var hasUserAgent = false
        var hasAcceptLanguage = false
        for ((headerName, headerValues) in headers) {
            // Let OkHttp's BridgeInterceptor manage Accept-Encoding so gzip decompression stays transparent
            if (headerName.equals("Accept-Encoding", ignoreCase = true)) {
                continue
            }
            if (headerName.equals("User-Agent", ignoreCase = true)) {
                hasUserAgent = true
            }
            if (headerName.equals("Accept-Language", ignoreCase = true)) {
                hasAcceptLanguage = true
            }
            for (value in headerValues) {
                okBuilder.addHeader(headerName, value)
            }
        }
        if (!hasUserAgent) {
            okBuilder.header("User-Agent", DEFAULT_USER_AGENT)
        }
        if (!hasAcceptLanguage) {
            val loc = request.localization()
                ?: runCatching { org.schabi.newpipe.extractor.NewPipe.getPreferredLocalization() }.getOrNull()
            val langHeader = if (loc != null && loc.languageCode.isNotBlank()) {
                if (!loc.countryCode.isNullOrBlank()) {
                    "${loc.languageCode}-${loc.countryCode}"
                } else {
                    loc.languageCode
                }
            } else {
                "${domain.online.OnlineRegionCatalog.DEFAULT_LANGUAGE_CODE}-${domain.online.OnlineRegionCatalog.DEFAULT_COUNTRY_CODE}"
            }
            okBuilder.header("Accept-Language", langHeader)
        }

        val hostForLog = parsedUrl.host.ifBlank { "unknown-host" }

        okHttpClient.newCall(okBuilder.build()).execute().use { okResponse ->
            val code = okResponse.code
            val statusMessage = okResponse.message
            if (code == 429) {
                Log.w(TAG, "HTTP 429 rate-limit/captcha from host=$hostForLog method=$httpMethod")
                throw ReCaptchaException("HTTP 429 rate-limit / challenge requested", url)
            }

            val bodyString = try {
                util.SecureUrlValidator.readBoundedString(
                    body = okResponse.body,
                    maxBytes = util.SecureUrlValidator.MAX_NEWPIPE_RESPONSE_BYTES
                )
            } catch (ioe: IOException) {
                Log.e(
                    TAG,
                    "Failed reading HTTP response body (code=$code, host=$hostForLog): ${util.SecureUrlValidator.redactSensitiveForLogs(ioe.message)}"
                )
                throw ioe
            }

            if (code >= 400) {
                Log.w(TAG, "HTTP error status=$code message=$statusMessage host=$hostForLog bodyLen=${bodyString.length}")
            }

            // Empty HTTP 5xx server failure cannot be parsed by extractors and should trigger transient retry
            if (code in 500..599 && bodyString.isBlank()) {
                throw HttpTransportException(
                    statusCode = code,
                    statusMessage = statusMessage,
                    requestHost = hostForLog
                )
            }

            val latestUrl = okResponse.request.url.toString()
            return Response(
                code,
                statusMessage,
                okResponse.headers.toMultimap(),
                bodyString,
                latestUrl
            )
        }
    }
}
