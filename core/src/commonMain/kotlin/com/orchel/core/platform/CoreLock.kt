package com.orchel.core.platform

/**
 * A reentrant lock, for the state the core guarded with `synchronized` and `@Synchronized` before it
 * was multiplatform: `ReentrantLock` on the JVM, `NSRecursiveLock` on iOS.
 */
expect class CoreLock() {
    fun lock()
    fun unlock()
}

/** Runs [block] holding the lock; non-local returns from [block] release it. */
internal inline fun <T> CoreLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
