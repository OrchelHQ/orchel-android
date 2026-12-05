package com.orchel.core.account

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal actual fun parseHttpOrigin(text: String): ParsedOrigin? {
    val url = text.toHttpUrlOrNull() ?: return null
    val bare = url.encodedPath == "/" && url.query == null && url.fragment == null && url.username.isEmpty() && url.password.isEmpty()
    return ParsedOrigin(url.scheme, url.host, url.port, bare)
}

/** The origin as OkHttp's URL, path `/`. */
internal val AccountOrigin.url: HttpUrl get() = HttpUrl.Builder().scheme(scheme).host(host).port(port).build()

internal fun AccountOrigin.sameAs(other: HttpUrl): Boolean = scheme == other.scheme && host == other.host && port == other.port

internal fun AccountOrigin.Companion.isLoopback(url: HttpUrl): Boolean = isLoopbackHost(url.host)
