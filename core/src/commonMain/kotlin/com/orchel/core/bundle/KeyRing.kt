package com.orchel.core.bundle

import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.Fetched
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * The keys this app trusts as the device has them: [trust]'s pins, those kept in the [store], and those
 * learned when a signature names one the app does not trust yet. A release index and the channel are
 * signed by the same keys and verified through this one, so a rotation reaches both.
 */
internal class KeyRing(
    private val client: BundleClient,
    private val store: BundleStore,
    val trust: BundleTrust,
    private val dispatcher: CoroutineDispatcher,
) {
    private val lock = CoreLock()

    @Volatile
    private var restored = false

    /** Learns again the keys the store kept, once, before anything is verified. Reads files. */
    fun restore() {
        if (restored) return
        lock.withLock {
            if (restored) return
            trust.restoreLearned(store.learnedKeys())
            restored = true
        }
    }

    /**
     * Whether [keyId] is trusted, reading the keys document once when it is not yet: the walk's keys
     * are kept only when it reaches [keyId].
     */
    suspend fun trusts(keyId: String): Boolean {
        withContext(dispatcher) { restore() }
        if (trust.trusts(keyId)) return true
        val document = when (val fetched = client.fetchKeys()) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return false
        }
        return withContext(dispatcher) {
            trust.follow(document, keyId).also { reached -> if (reached) store.keepLearnedKeys(trust.learnedDocument()) }
        }
    }
}
