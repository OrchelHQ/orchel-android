package com.orchel.core.account

import platform.Foundation.NSURLComponents

internal actual fun parseHttpOrigin(text: String): ParsedOrigin? {
    val components = NSURLComponents(string = text.trim())
    val scheme = components.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = components.host?.removePrefix("[")?.removeSuffix("]")?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    val port = components.port?.intValue ?: if (scheme == "https") 443 else 80
    if (port !in 1..65535) return null
    val path = components.percentEncodedPath ?: ""
    val bare = (path.isEmpty() || path == "/") && components.query == null && components.fragment == null &&
        components.user == null && components.password == null
    return ParsedOrigin(scheme, host, port, bare)
}
