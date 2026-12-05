package com.orchel.core.platform

/** A resolved IP address: `java.net.InetAddress` on the JVM target; four or sixteen bytes on iOS. */
expect sealed class IpAddress

/** The address's bytes in network order: 4 for IPv4, 16 for IPv6. */
internal expect fun IpAddress.addressBytes(): ByteArray
