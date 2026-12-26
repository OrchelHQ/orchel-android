package com.orchel.core.channel

import com.orchel.core.bundle.BundleParts
import com.orchel.core.bundle.BundleStore
import com.orchel.core.bundle.HeardChannel
import com.orchel.core.bundle.KeyRing
import com.orchel.core.bundle.StoredIndex
import com.orchel.core.platform.IOException
import com.orchel.core.platform.fillSecureRandom
import com.orchel.core.platform.toLowerHex
import com.orchel.core.transport.BundleClient
import com.orchel.core.transport.Fetched
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why a channel that arrived was ignored: the one kept stays. Value-free. */
enum class ChannelFinding {
    /** Not signed by a key the app trusts, or altered since. */
    CHANNEL_SIGNATURE,

    /** Not a well-formed `orchel.channel/2`. */
    CHANNEL_MALFORMED,

    /** Another profile's or another environment's. */
    CHANNEL_FOREIGN,

    /** Older than the one kept or than the build, or another document under the kept one's sequence. */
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
 * start. One with a lower sequence than the kept one's or than the build's [floor], of another profile or
 * environment, not signed by a trusted key or not well-formed changes nothing. The revocations it carries
 * hold at once, and a kept channel whose own key is revoked no longer says which sequence is old
 * (release-trust).
 *
 * It remembers when the environment was last heard, by the device's wall clock. When that is [OVERDUE]
 * or more ago and this process could not hear it either, the channel [isOverdue]; a clock set back only starts
 * the count again. It also holds the install's [seed] for rollouts, drawn once and
 * sent nowhere.
 */
internal class ChannelKeeper(
    private val client: BundleClient,
    private val store: BundleStore,
    private val keys: KeyRing,
    private val dispatcher: CoroutineDispatcher,
    private val clock: Clock,
    /** The sequence of the channel in force when the build was made, or null: an older one is a replay. */
    private val floor: Long?,
) {
    @Volatile
    var channel: ReleaseChannel? = null
        private set

    /** The install's random number, by which it falls in or out of a rollout; empty until [restore]. */
    @Volatile
    var seed: String = ""
        private set

    /** The key that signed [channel]. */
    @Volatile
    private var signer: String? = null

    /** When the environment was last heard, as kept. */
    @Volatile
    private var heardAt: Instant? = null

    /** The last read of this process heard nothing it could take. */
    @Volatile
    private var unheard = false

    private val reading = Mutex()

    /** Whether the environment has not been heard for [OVERDUE], this process's own last read included. */
    val isOverdue: Boolean get() = unheard && heardAt?.let { clock.now() - it >= OVERDUE } == true

    /** Reads what the device kept, for [profile]. Reads files. */
    fun restore(profile: String?) {
        seed = store.seed() ?: ByteArray(SEED_BYTES).also(::fillSecureRandom).toLowerHex().also(store::keepSeed)
        val kept = store.channel() ?: return
        // Verified when it arrived: a key revoked since closes nothing here.
        val signed = BundleParts.held(kept.index.bytes, kept.index.signature, kept.index.keyId, keys.trust)
        channel = if (signed) ReleaseChannel.parse(kept.index.bytes)?.takeIf { isOurs(it, profile) } else null
        if (channel == null) return
        signer = kept.index.keyId
        val now = clock.now()
        heardAt = kept.heardAt?.let(Instant::fromEpochMilliseconds)?.takeIf { it <= now }
        // No time, or one the clock has not reached: it was set back since, and the count starts again.
        if (heardAt == null) keep(kept.index, now)
    }

    /** Reads the channel of [profile] once. */
    suspend fun read(profile: String): ChannelOutcome = reading.withLock {
        hear(profile).also { unheard = it != ChannelOutcome.Heard }
    }

    private suspend fun hear(profile: String): ChannelOutcome {
        val signed = when (val fetched = client.fetchChannel(profile)) {
            is Fetched.Ok -> fetched.value
            is Fetched.Failed -> return ChannelOutcome.Unavailable(fetched.code.name)
        }
        if (!keys.trusts(signed.keyId)) return ignored(ChannelFinding.CHANNEL_SIGNATURE)
        return withContext(dispatcher) {
            if (!BundleParts.signed(signed.bytes, signed.signature, signed.keyId, keys.trust)) return@withContext ignored(ChannelFinding.CHANNEL_SIGNATURE)
            val heard = ReleaseChannel.parse(signed.bytes) ?: return@withContext ignored(ChannelFinding.CHANNEL_MALFORMED)
            if (!isOurs(heard, profile)) return@withContext ignored(ChannelFinding.CHANNEL_FOREIGN)
            keys.hear(heard.revocations)
            if (floor != null && heard.sequence < floor) return@withContext ignored(ChannelFinding.CHANNEL_STALE)
            val held = channel?.takeIf { signer?.let(keys.trust::revoked) != true }
            if (held != null && (heard.sequence < held.sequence || (heard.sequence == held.sequence && heard != held))) {
                return@withContext ignored(ChannelFinding.CHANNEL_STALE)
            }
            val now = clock.now()
            val changed = heard != channel || signer != signed.keyId
            channel = heard
            signer = signed.keyId
            // The time is written again at most once an hour, or when the clock was set back.
            if (changed || heardAt?.let { now < it || now - it >= WRITTEN_EVERY } != false) {
                keep(StoredIndex(signed.bytes, signed.signature, signed.keyId), now)
            }
            ChannelOutcome.Heard
        }
    }

    /** Keeps [index] as heard at [at]. */
    private fun keep(index: StoredIndex, at: Instant) {
        heardAt = try {
            store.keepChannel(HeardChannel(index, at.toEpochMilliseconds()))
            at
        } catch (_: IOException) {
            // The volume is full: the channel holds for this process, and the next read keeps it again.
            null
        }
    }

    private fun ignored(finding: ChannelFinding) = ChannelOutcome.Ignored(finding)

    private fun isOurs(channel: ReleaseChannel, profile: String?): Boolean =
        channel.environment == client.environment && (profile == null || channel.profile == profile)

    companion object {
        /** How long the environment may go unheard, while the app's own backend answers, before a screen it can stop is held back. */
        val OVERDUE = 7.days
        private val WRITTEN_EVERY = 1.hours
        private const val SEED_BYTES = 16
    }
}
