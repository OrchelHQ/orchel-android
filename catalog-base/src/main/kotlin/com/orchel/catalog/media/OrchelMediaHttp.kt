package com.orchel.catalog.media

import com.orchel.core.media.MediaPolicy
import com.orchel.core.media.MediaProblem
import com.orchel.core.media.MediaRef
import com.orchel.core.media.MediaSource
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer

/** What a media request fetches, which decides the response types and size it may have. */
enum class MediaKind(val maxBytes: Long, private val types: List<String>) {
    /** Raster images only: no SVG or other document format, which could reference further resources. */
    IMAGE(8L * 1024 * 1024, listOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/avif", "image/heic", "image/heif", "image/bmp")),
    /** Video and audio files, read in ranges by the player. */
    STREAM(64L * 1024 * 1024, listOf("video/", "audio/")),
    ;

    fun admits(contentType: String?): Boolean {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return types.any { if (it.endsWith("/")) type.startsWith(it) else type == it }
    }
}

/**
 * A media request the rule refused, at request time. Value-free: [problem] is an approved code,
 * never the URL, and the message names only the code.
 */
class MediaRefusedException(val problem: String) : IOException("media refused: $problem")

/**
 * The media rule enforced again at request time (catalog-base-components, decision 4), whatever the
 * validator already checked: every request, and every redirect, must be an https URL the [policy]
 * admits as an origin; the request carries no cookie, authorization, referrer, origin or language
 * and a fixed generic user agent; a redirect is followed only to an admitted URL, at most
 * [MAX_REDIRECTS] times, by this interceptor (the client follows none itself); the response must be
 * 2xx, of a type [kind] admits, and no longer than [MediaKind.maxBytes], counted as it streams.
 */
class MediaPolicyInterceptor(private val policy: MediaPolicy, private val kind: MediaKind) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = sanitized(chain.request())
        repeat(MAX_REDIRECTS + 1) {
            val response = chain.proceed(request)
            if (!response.isRedirect) return checked(response)
            val location = response.header("Location")
            response.close()
            val next = location?.let { request.url.resolve(it) } ?: throw MediaRefusedException("REDIRECT")
            admit(next.toString())
            request = sanitized(request.newBuilder().url(next).build())
        }
        throw MediaRefusedException("REDIRECT_LIMIT")
    }

    private fun admit(url: String) {
        val problem = policy.problem(url, setOf(MediaSource.ORIGIN))
        if (problem != null) throw MediaRefusedException(problem.name)
        if (policy.admit(url, setOf(MediaSource.ORIGIN)) !is MediaRef.Remote) throw MediaRefusedException(MediaProblem.ORIGIN.name)
    }

    private fun sanitized(request: Request): Request {
        admit(request.url.toString())
        if (request.method != "GET" && request.method != "HEAD") throw MediaRefusedException("METHOD")
        val builder = request.newBuilder()
        for (name in STRIPPED) builder.removeHeader(name)
        return builder.header("User-Agent", USER_AGENT).build()
    }

    private fun checked(response: Response): Response {
        if (!response.isSuccessful) return response
        val body = response.body
        val refusal = when {
            !kind.admits(response.header("Content-Type")) -> "CONTENT_TYPE"
            body.contentLength() > kind.maxBytes -> "SIZE"
            else -> null
        }
        if (refusal != null) {
            response.close()
            throw MediaRefusedException(refusal)
        }
        val bounded = object : ForwardingSource(body.source()) {
            private var read = 0L
            override fun read(sink: Buffer, byteCount: Long): Long {
                val n = super.read(sink, byteCount)
                if (n > 0) read += n
                if (read > kind.maxBytes) throw MediaRefusedException("SIZE")
                return n
            }
        }.buffer()
        return response.newBuilder().body(bounded.asResponseBody(body.contentType(), body.contentLength())).build()
    }

    companion object {
        const val MAX_REDIRECTS = 3
        const val USER_AGENT = "OrchelMedia/1"
        private val STRIPPED = listOf("Cookie", "Cookie2", "Authorization", "Proxy-Authorization", "Referer", "Origin", "Accept-Language", "User-Agent")
    }
}

/**
 * Name resolution for media: only public addresses (no loopback, private, link-local, CGNAT,
 * unique-local or multicast range), so an allowlisted name that resolves inside the person's
 * network is never reached ([MediaProblem.PRIVATE_ADDRESS]).
 */
class PublicOnlyDns(private val upstream: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = upstream.lookup(hostname).filter(MediaPolicy::isPublicAddress)
        if (addresses.isEmpty()) throw UnknownHostException(MediaProblem.PRIVATE_ADDRESS.name)
        return addresses
    }
}

/**
 * The one OkHttp client for media (catalog-base-components): Coil gets [images] and Media3 gets
 * [streams], two views of one client sharing its connection pool, each with the
 * [MediaPolicyInterceptor] for its [MediaKind]. No cookie jar, no cache, no redirects of its own,
 * public addresses only, and bounded timeouts. It is never the transport's client: media requests
 * carry no session.
 */
class OrchelMediaHttp(
    val policy: MediaPolicy = MediaPolicy.DEFAULT,
    dns: Dns = PublicOnlyDns(),
    /** Test seam: an application interceptor after the policy's, in place of the network. */
    network: Interceptor? = null,
) {
    private val network: Interceptor? = network

    private val base: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .dns(dns)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun forKind(kind: MediaKind): OkHttpClient = base.newBuilder().apply {
        addInterceptor(MediaPolicyInterceptor(policy, kind))
        if (network != null) addInterceptor(network)
        if (kind == MediaKind.STREAM) callTimeout(0, TimeUnit.SECONDS)
    }.build()

    val images: OkHttpClient by lazy { forKind(MediaKind.IMAGE) }
    val streams: OkHttpClient by lazy { forKind(MediaKind.STREAM) }
}
