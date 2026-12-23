package com.orchel.core.channel

import com.orchel.core.bundle.BundleParts
import com.orchel.core.bundle.BundleStore
import com.orchel.core.bundle.KeyRing
import com.orchel.core.bundle.StoredIndex
import com.orchel.core.platform.IOException
import com.orchel.core.platform.fillSecureRandom
import com.orchel.core.platform.toLowerHex
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.Fetched
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why a channel that arrived was ignored: the one kept stays. Value-free. */
enum class ChannelFinding {
    /** Not signed by a key the app trusts, or altered since. */
    CHANNEL_SIGNATURE,

    /** Not a well-formed `orchel.channel/1`. */
    CHANNEL_MALFORMED,

    /** Another profile's or another environment's. */
    CHANNEL_FOREIGN,

    /** Older than the one kept. */
    CHANNEL_STALE,
}

/** What one read of the channel did. */
sealed interface ChannelOutcome {
    /** The channel held is the environment's: a new one, or the same again. */
    data object Heard : ChannelOutcome
    data class Ignored(val finding: ChannelFinding) : ChannelOutcome

    /** Nothing arrived ([code] a transport failure code): what was held stays in force. */
    data class Unavailable(val code: String) : ChannelOutcome
}

/**
 * The environment's channel as this phone holds it (device-composes): read from the Registry, verified
 * as a release index is, kept beside the releases with its signature, and verified again at every
 * start. One with a lower sequence, of another profile or environment, not signed by a trusted key or
 * not well-formed changes nothing. It also holds the install's [seed] for rollouts, drawn once and
 * sent nowhere.
 */
internal class ChannelKeeper(
    private val client: BundleClient,
    private val store: BundleStore,
    private val keys: KeyRing,
    private val dispatcher: CoroutineDispatcher,
) {
    @Volatile
    var channel: ReleaseChannel? = null
        private set

    /** The install's random number, by which it falls in or out of a rollout; empty until [restore]. */
    @Volatile
    var seed: String = ""
        private set

    private val reading = Mutex()

    /** Reads what the device kept, for [profile]. Reads files. */
    fun restore(profile: String?) {
        seed = store.seed() ?: ByteArray(SEED_BYTES).also(::fillSecureRandom).toLowerHex().also(store::keepSeed)
        val kept = store.channel() ?: return
        val signed = BundleParts.signed(kept.bytes, kept.signature, kept.keyId, keys.trust)
        channel = if (signed) ReleaseChannel.parse(kept.bytes)?.takeIf { isOurs(it, profile) } else null
    }

    /** Reads the channel of [profile] once. */
    suspend fun read(profile: String): ChannelOutcome = reading.withLock {
        val signed = when (val fetched = client.fetchChannel(profile)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return ChannelOutcome.Unavailable(fetched.code.name)
        }
        if (!keys.trusts(signed.keyId)) return ignored(ChannelFinding.CHANNEL_SIGNATURE)
        withContext(dispatcher) {
            if (!BundleParts.signed(signed.bytes, signed.signature, signed.keyId, keys.trust)) return@withContext ignored(ChannelFinding.CHANNEL_SIGNATURE)
            val heard = ReleaseChannel.parse(signed.bytes) ?: return@withContext ignored(ChannelFinding.CHANNEL_MALFORMED)
            if (!isOurs(heard, profile)) return@withContext ignored(ChannelFinding.CHANNEL_FOREIGN)
            val held = channel
            if (held != null && heard.sequence < held.sequence) return@withContext ignored(ChannelFinding.CHANNEL_STALE)
            if (heard != held) {
                channel = heard
                try {
                    store.keepChannel(StoredIndex(signed.bytes, signed.signature, signed.keyId))
                } catch (_: IOException) {
                    // The volume is full: it holds for this process, and the next read keeps it again.
                }
            }
            ChannelOutcome.Heard
        }
    }

    private fun ignored(finding: ChannelFinding) = ChannelOutcome.Ignored(finding)

    private fun isOurs(channel: ReleaseChannel, profile: String?): Boolean =
        channel.environment == client.environment && (profile == null || channel.profile == profile)

    private companion object {
        const val SEED_BYTES = 16
    }
}
