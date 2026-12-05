package com.orchel.core.platform

/** A failed read or write of the device's storage: `java.io.IOException` on the JVM target. */
expect open class IOException : Exception {
    constructor()
    constructor(message: String?)
}
