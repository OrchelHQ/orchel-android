package com.orchel.core.media

import com.orchel.core.profile.BaseProfile
import com.orchel.core.platform.IpAddress
import com.orchel.core.platform.addressBytes

/** The kinds of media source a `mediaUrl` property admits (catalog-base-components, section Media). */
enum class MediaSource(val wire: String) {
    /** `orchel-asset://<name>`: an asset compiled into the app. No network. */
    ASSET("asset"),
    /** An https URL on an exact origin of the manifest's `media.origins`. */
    ORIGIN("origin"),
    /** An https URL on an exact origin of the manifest's `media.linkOrigins`: opened by a person, never fetched (catalog-fixes). */
    LINK("link"),
    ;

    companion object {
        /** What a device may fetch: a link's origin is never among it. */
        val FETCHED: Set<MediaSource> = setOf(ASSET, ORIGIN)
    }
}

/** Why a media URL is refused; the same codes as `orchel_contracts.catalog.media_url_problem`. Never carries the URL. */
enum class MediaProblem {
    ASSET_NAME,
    SCHEME,
    LENGTH,
    QUERY,
    FRAGMENT,
    USERINFO,
    PORT,
    IP_LITERAL,
    HOST,
    PATH,
    ORIGIN,
    SOURCE,
    /** Raised by the loader only: the name resolved to a loopback, private, link-local or other non-public address. */
    PRIVATE_ADDRESS,
}

/** A media URL the policy admits: an asset by [name], or an https [url] on an allowlisted origin of its list. */
sealed interface MediaRef {
    data class Asset(val name: String) : MediaRef
    data class Remote(val url: String, val origin: String) : MediaRef
}

/**
 * The media-source rule (catalog-base-components; FR-K-05, FR-K-06), one implementation for the
 * validator, which refuses a definition before hydration, and the loader, which checks every
 * request again (the media OkHttp client in catalog-base). A media URL is either
 * `orchel-asset://<name>`, an asset compiled into the app, or an https URL on an exact origin of
 * [origins] (of [linkOrigins] for a property admitting [MediaSource.LINK]) with no query, fragment,
 * credentials, port or IP literal, and a plain path with no `..` segment. Both lists are the binary's:
 * nothing hot widens them (catalog-fixes). Mirrors `media_url_problem` in `orchel_contracts/catalog.py`
 * code for code; the loader adds [PRIVATE_ADDRESS][MediaProblem.PRIVATE_ADDRESS] for a name that
 * resolves to a non-public address.
 */
class MediaPolicy(
    val origins: List<String> = BaseProfile.Media.origins,
    val assetScheme: String = BaseProfile.Media.ASSET_SCHEME,
    val linkOrigins: List<String> = BaseProfile.Media.linkOrigins,
) {
    /** Why [url] is refused for a property admitting [sources], or null when it may load. */
    fun problem(url: String, sources: Set<MediaSource> = MediaSource.FETCHED): MediaProblem? {
        val asset = "$assetScheme://"
        if (url.startsWith(asset)) {
            if (MediaSource.ASSET !in sources) return MediaProblem.SOURCE
            return if (ASSET_NAME.matches(url.removePrefix(asset))) null else MediaProblem.ASSET_NAME
        }
        if (!url.startsWith("https://")) return MediaProblem.SCHEME
        val allowed = when {
            MediaSource.LINK in sources -> linkOrigins
            MediaSource.ORIGIN in sources -> origins
            else -> return MediaProblem.SOURCE
        }
        if (url.length > MAX_URL) return MediaProblem.LENGTH
        if ('?' in url) return MediaProblem.QUERY
        if ('#' in url) return MediaProblem.FRAGMENT
        val rest = url.removePrefix("https://")
        val slash = rest.indexOf('/')
        val authority = if (slash < 0) rest else rest.substring(0, slash)
        val path = if (slash < 0) "" else rest.substring(slash)
        if ('@' in authority) return MediaProblem.USERINFO
        if (authority.startsWith("[") || IPV4ISH.matches(authority.substringBefore(':'))) return MediaProblem.IP_LITERAL
        if (':' in authority) return MediaProblem.PORT
        if (!HOST.matches(authority)) return MediaProblem.HOST
        if (!PATH.matches(path) || ".." in path.split('/')) return MediaProblem.PATH
        if ("https://$authority" !in allowed) return MediaProblem.ORIGIN
        return null
    }

    /** [url] as an admitted reference, or null when [problem] refuses it. */
    fun admit(url: String, sources: Set<MediaSource> = MediaSource.FETCHED): MediaRef? {
        if (problem(url, sources) != null) return null
        val asset = "$assetScheme://"
        if (url.startsWith(asset)) return MediaRef.Asset(url.removePrefix(asset))
        val authority = url.removePrefix("https://").substringBefore('/')
        return MediaRef.Remote(url, "https://$authority")
    }

    companion object {
        /** The profile's lists, or what the installed catalog declares. */
        val DEFAULT: MediaPolicy get() = MediaPolicy()

        const val MAX_URL = 2048
        private val ASSET_NAME = Regex("[a-z0-9][a-z0-9_-]{0,63}")
        private val HOST = Regex("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?")
        private val PATH = Regex("(/[A-Za-z0-9._~%-]+)*/?")
        private val IPV4ISH = Regex("[0-9.]+")

        /**
         * Whether [address] is one a media request may reach: not loopback, any-local, link-local,
         * site-local (10/8, 172.16/12, 192.168/16), carrier-grade NAT (100.64/10), unique-local
         * IPv6 (fc00::/7) or multicast.
         */
        fun isPublicAddress(address: IpAddress): Boolean = isPublicAddress(address.addressBytes())

        /**
         * The same rule over an address's bytes in network order (4 for IPv4, 16 for IPv6), with
         * `java.net.InetAddress`'s meanings of loopback, any-local, link-local, site-local and multicast.
         */
        internal fun isPublicAddress(b: ByteArray): Boolean {
            fun at(i: Int) = b[i].toInt() and 0xff
            return when (b.size) {
                4 -> {
                    val first = at(0)
                    val second = at(1)
                    val loopback = first == 127
                    val anyLocal = b.all { it.toInt() == 0 }
                    val linkLocal = first == 169 && second == 254
                    val siteLocal = first == 10 || first == 172 && (second and 0xf0) == 16 || first == 192 && second == 168
                    val multicast = (first and 0xf0) == 224
                    !(loopback || anyLocal || linkLocal || siteLocal || multicast) &&
                        !(first == 0 || first == 100 && second in 64..127 || first >= 240)
                }
                16 -> {
                    val loopback = (0 until 15).all { at(it) == 0 } && at(15) == 1
                    val anyLocal = b.all { it.toInt() == 0 }
                    val linkLocal = at(0) == 0xfe && (at(1) and 0xc0) == 0x80
                    val siteLocal = at(0) == 0xfe && (at(1) and 0xc0) == 0xc0
                    val multicast = at(0) == 0xff
                    !(loopback || anyLocal || linkLocal || siteLocal || multicast) && (at(0) and 0xfe) != 0xfc
                }
                else -> false
            }
        }
    }
}
