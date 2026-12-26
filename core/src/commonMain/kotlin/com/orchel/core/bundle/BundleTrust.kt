package com.orchel.core.bundle

import com.orchel.core.channel.ReleaseChannel
import com.orchel.core.profile.BaseProfile
import com.orchel.core.platform.Base64Standard
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.sha256
import com.orchel.core.platform.toLowerHex
import com.orchel.core.platform.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One public signing key, as the keys document and a project's pins name it (registry-signing-keys). */
@Serializable
data class SigningKey(
    /** The key's id: [BundleTrust.keyId] of [publicKey]. */
    val keyId: String,
    /** SubjectPublicKeyInfo DER, base64. */
    val publicKey: String,
    /** `active`, `retired` or `revoked` in the keys document; absent in pins. Informational only: a revocation counts by its signature. */
    val state: String? = null,
    val createdAt: String? = null,
)

/** The [from] key's signature (base64 DER) over [BundleTrust.endorsementStatement] of the [to] key. */
@Serializable
data class KeyEndorsement(val from: String, val to: String, val signature: String)

/** The [by] key's signature (base64 DER) over [BundleTrust.revocationStatement] of [key]: that one is not to be trusted any more (release-trust). */
@Serializable
data class KeyRevocation(val by: String, val key: String, val signature: String)

/**
 * What the pins of a store build say about the build itself (release-trust): the [environment] it was
 * made for, the [readKey] it shows the Registry there, and the [channelFloor], the sequence of the
 * channel in force when it was built, below which no channel is believed.
 */
@Serializable
data class PinnedBuild(val environment: String, val readKey: String? = null, val channelFloor: Long? = null)

/**
 * The keys document the Registry serves at `GET /v1/keys`, or a project's pins (`signing/keys.json`),
 * which have the same shape with no [active], no [endorsements] and no [revocations], and in a store
 * build what it was [build] for.
 */
@Serializable
data class SigningKeys(
    val format: Int,
    val algorithm: String,
    val active: String? = null,
    val keys: List<SigningKey>,
    val endorsements: List<KeyEndorsement> = emptyList(),
    val revocations: List<KeyRevocation> = emptyList(),
    val build: PinnedBuild? = null,
) {
    companion object {
        const val FORMAT = 1

        // Unknown fields are ignored so a later document still reads on an installed binary; nothing in
        // it is trusted until its endorsement verifies and its key id is recomputed from its key.
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        /** The document in [text], or null when it is not one of format [FORMAT] and the one algorithm. */
        fun parse(text: String): SigningKeys? = try {
            json.decodeFromString(serializer(), text).takeIf { it.format == FORMAT && it.algorithm == BaseProfile.Signing.ALGORITHM }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        internal fun encode(document: SigningKeys): String = json.encodeToString(serializer(), document)
    }
}

/**
 * Which keys this app trusts to sign its releases and channels (registry-signing-keys, release-trust):
 * one chain, oldest first, of the host's pins and the keys learned since through endorsements. A signed
 * document names its key by id ([com.orchel.core.transport.SignedBundle.keyId]) and is verified under
 * that key only if it is trusted. When it is not, [KeyRing] reads the Registry's keys document once and
 * follows its endorsements from the newest key of the chain, and from no other, to the one named, at
 * most [MAX_ENDORSEMENT_STEPS] steps, each verified under the key before it and each key's id recomputed
 * from its public key. So a key that was replaced endorses nothing more on a phone that knows its successor.
 *
 * A key is revoked by a signature of a key later in the chain ([revoke]), which the channel and the keys
 * document carry; nothing un-revokes it. What arrives signed by a revoked key is refused. What the
 * phone already holds, or the app carries, was verified when it arrived and still opens
 * ([heldKey]), so a revocation closes no app; the manager takes the signed document again under
 * another key at its next read.
 *
 * Learned keys and revocations are kept beside the [BundleStore], so they survive a restart, and are
 * verified again from the pins when read back.
 *
 * A host passes its project's `signing/keys.json` through [fromPins]: the app then trusts those keys and
 * what they endorse, and nothing the development key signs. [development] trusts the development key
 * alone. Its private half is published with Orchel, so anyone can sign with it: it is for a debug build
 * of a project with no pins and for tests, and no caller gets it by default. A build that ships never
 * trusts it: Android's shell (`bundleTrust`, `bundleManager`) and the iOS shell refuse it outside a
 * debug build, and the host plugin and the iOS build script fail a release build whose pins are missing
 * or list it.
 *
 * Thread-safe. No Android API, so the iOS SDK can follow it as it is.
 */
class BundleTrust private constructor(
    pins: List<SigningKey>,
    /** What the pins say of the build that carries them; null for a build made without inputs. */
    val build: PinnedBuild? = null,
) {
    private val lock = CoreLock()

    /** Every key of the chain by id, oldest first: the pins in their order, then those learned. */
    private val chain = LinkedHashMap<String, String>().apply { pins.forEach { put(it.keyId, it.publicKey) } }
    private val pinned: Set<String> = chain.keys.toSet()
    private val learnedEndorsements = mutableListOf<KeyEndorsement>()
    private val revocations = LinkedHashMap<String, KeyRevocation>()

    /** Whether what arrives signed by [keyId] can be verified without reading the keys document: a key of the chain, not revoked. */
    fun trusts(keyId: String): Boolean = lock.withLock { keyId in chain && keyId !in revocations }

    /** Whether [keyId] is a key of the chain that a later one revoked. */
    fun revoked(keyId: String): Boolean = lock.withLock { keyId in revocations }

    /** Whether any key of the chain is revoked. */
    internal val anyRevoked: Boolean get() = lock.withLock { revocations.isNotEmpty() }

    /** The public key (base64 SubjectPublicKeyInfo DER) of the trusted key [keyId], or null. */
    fun publicKey(keyId: String): String? = lock.withLock { chain[keyId].takeIf { keyId !in revocations } }

    /** The public key of [keyId], revoked since or not: for what this phone already holds, never for what arrives. */
    internal fun heldKey(keyId: String): String? = lock.withLock { chain[keyId] }

    /** Every key of the chain by id, revoked or not, oldest first: a baseline names no key, and is the store build's own. */
    internal fun keys(): Map<String, String> = lock.withLock { chain.toMap() }

    /**
     * Walks [document]'s endorsements from the newest key of the chain to [keyId], breadth first, at most
     * [MAX_ENDORSEMENT_STEPS] steps. A step counts only when the endorsement verifies under the key it
     * comes from and the key it reaches has the id it is named by. When the walk reaches [keyId], the
     * keys on its path are learned and true is returned; otherwise nothing is learned.
     */
    internal fun follow(document: SigningKeys, keyId: String): Boolean = lock.withLock {
        if (keyId in chain) return keyId !in revocations
        if (document.format != SigningKeys.FORMAT || document.algorithm != BaseProfile.Signing.ALGORITHM) return false
        val published = document.keys.groupBy { it.keyId }
        val from = document.endorsements.groupBy { it.from }
        class Step(val id: String, val publicKey: String, val via: KeyEndorsement?, val parent: Step?)
        val seen = chain.keys.toMutableSet()
        var frontier = chain.entries.last().let { (id, key) -> listOf(Step(id, key, null, null)) }
        repeat(MAX_ENDORSEMENT_STEPS) {
            val next = mutableListOf<Step>()
            for (step in frontier) {
                for (endorsement in from[step.id].orEmpty()) {
                    if (endorsement.to in seen) continue
                    val key = published[endorsement.to].orEmpty().firstOrNull {
                        keyId(it.publicKey) == endorsement.to && endorsementValid(step.publicKey, endorsement, it.publicKey)
                    } ?: continue
                    val reached = Step(endorsement.to, key.publicKey, endorsement, step)
                    seen += reached.id
                    if (reached.id == keyId) {
                        // Oldest first, so the chain keeps its order and the stored document re-walks one rotation at a time.
                        val path = generateSequence(reached) { it.parent }.filter { it.via != null }.toList().asReversed()
                        for (learnt in path) {
                            chain[learnt.id] = learnt.publicKey
                            learnedEndorsements += learnt.via!!
                        }
                        return true
                    }
                    next += reached
                }
            }
            if (next.isEmpty()) return false
            frontier = next
        }
        return false
    }

    /**
     * Takes from [said] every revocation of a key of the chain signed by a key later in it; any other
     * says nothing. The newest key is never revoked: nothing is later. True when one was new.
     */
    internal fun revoke(said: List<KeyRevocation>): Boolean = lock.withLock {
        val order = chain.keys.withIndex().associate { (position, id) -> id to position }
        var heard = false
        for (revocation in said) {
            val key = order[revocation.key] ?: continue
            val by = order[revocation.by] ?: continue
            if (by <= key || revocation.key in revocations) continue
            if (!statementSigned(chain.getValue(revocation.by), revocationStatement(revocation.key), revocation.signature)) continue
            revocations[revocation.key] = revocation
            heard = true
        }
        heard
    }

    /** The learned keys, the endorsements that reached them and the revocations heard, as a keys document to store. */
    internal fun learnedDocument(): String = lock.withLock {
        SigningKeys.encode(
            SigningKeys(
                format = SigningKeys.FORMAT,
                algorithm = BaseProfile.Signing.ALGORITHM,
                keys = chain.filterKeys { it !in pinned }.map { (id, key) -> SigningKey(id, key) },
                endorsements = learnedEndorsements.distinct(),
                revocations = revocations.values.toList(),
            ),
        )
    }

    /**
     * Learns again what [stored] (a [learnedDocument] read back) still proves from the pins: each key
     * is walked to as if fetched and each revocation verified, so an edited file teaches nothing, and
     * keys a new set of pins no longer reaches are dropped.
     */
    internal fun restoreLearned(stored: String?): Unit = lock.withLock {
        val document = stored?.let(SigningKeys::parse) ?: return
        for (key in document.keys) follow(document, key.keyId)
        revoke(document.revocations)
    }

    companion object {
        /** The development key's id: the key local mode signs with, which only a debug build with no pins trusts. */
        const val DEVELOPMENT_KEY_ID = BaseProfile.Signing.KEY_ID

        /** The longest chain of endorsements followed from a trusted key. */
        const val MAX_ENDORSEMENT_STEPS = 16

        private const val ENDORSEMENT_PREFIX = "orchel-key-endorsement/v1"
        private const val REVOCATION_PREFIX = "orchel-key-revocation/v1"
        private val KEY_ID = Regex("^[0-9a-f]{32}$")
        private val READ_KEY = Regex("^[0-9a-f]{64}$")

        /** What every P-256 SubjectPublicKeyInfo with an uncompressed point begins with; X and Y are the 64 bytes after it. */
        private val P256_HEAD = "3059301306072a8648ce3d020106082a8648ce3d03010703420004".hexToByteArray()
        private const val P256_BYTES = 91

        /**
         * Trusts the development key alone, which anyone can sign with: a debug build of a project with
         * no pins, and tests. Never the trust of a build that ships.
         */
        fun development(): BundleTrust = BundleTrust(listOf(SigningKey(DEVELOPMENT_KEY_ID, BaseProfile.Signing.PUBLIC_KEY)))

        /**
         * Trusts the keys a project's pins name: the text of its `signing/keys.json`, as of the commit
         * the app is built from, oldest key first, with what Forge added about the [build]. Throws
         * [IllegalArgumentException] when it is not a pins document, names no key, names a key whose id
         * is not its public key's or that is no P-256 key, or describes its build in another form, so a
         * wrong file fails at start.
         */
        fun fromPins(json: String): BundleTrust {
            val pins = requireNotNull(SigningKeys.parse(json)) { "not a signing/keys.json of format ${SigningKeys.FORMAT} and ${BaseProfile.Signing.ALGORITHM}" }
            require(pins.keys.isNotEmpty()) { "the pins name no key" }
            for (pin in pins.keys) require(keyId(pin.publicKey) == pin.keyId) { "pin ${pin.keyId} is not the id of its public key" }
            for (pin in pins.keys) require(isP256(pin.publicKey)) { "pin ${pin.keyId} is not a P-256 key" }
            pins.build?.let { build ->
                require(build.environment in ReleaseChannel.ENVIRONMENTS) { "the pins name no environment" }
                require(build.readKey == null || READ_KEY.matches(build.readKey)) { "the pins' read key is malformed" }
                require(build.channelFloor == null || build.channelFloor > 0) { "the pins' channel floor is malformed" }
            }
            return BundleTrust(pins.keys, pins.build)
        }

        /**
         * A key's id: the lowercase hex of the first 16 bytes of the SHA-256 of its SubjectPublicKeyInfo
         * DER ([publicKey], base64). Null when [publicKey] is not base64.
         */
        fun keyId(publicKey: String): String? {
            val der = try {
                Base64Standard.decode(publicKey)
            } catch (_: IllegalArgumentException) {
                return null
            }
            return sha256(der).copyOf(16).toLowerHex()
        }

        /**
         * Whether [publicKey] is a P-256 key as every Orchel key is written: base64 of a
         * SubjectPublicKeyInfo with an uncompressed point. Checked here, so both platforms take the same keys.
         */
        fun isP256(publicKey: String): Boolean {
            val der = try {
                Base64Standard.decode(publicKey)
            } catch (_: IllegalArgumentException) {
                return false
            }
            return der.size == P256_BYTES && der.copyOf(P256_HEAD.size).contentEquals(P256_HEAD)
        }

        /** Whether [value] has a key id's form; anything else from the wire is malformed. */
        fun isKeyId(value: String): Boolean = KEY_ID.matches(value)

        /** The exact bytes a key signs to endorse [keyId] with [publicKey]: UTF-8, no trailing newline. */
        fun endorsementStatement(keyId: String, publicKey: String): ByteArray =
            "$ENDORSEMENT_PREFIX\n$keyId\n$publicKey".encodeToByteArray()

        /** The exact bytes a later key signs to revoke [keyId]: UTF-8, no trailing newline. */
        fun revocationStatement(keyId: String): ByteArray = "$REVOCATION_PREFIX\n$keyId".encodeToByteArray()

        private fun endorsementValid(fromKey: String, endorsement: KeyEndorsement, toKey: String): Boolean =
            statementSigned(fromKey, endorsementStatement(endorsement.to, toKey), endorsement.signature)

        private fun statementSigned(publicKey: String, statement: ByteArray, signature: String): Boolean {
            val der = try {
                Base64Standard.decode(signature)
            } catch (_: IllegalArgumentException) {
                return false
            }
            return BundleVerifier.signatureValid(statement, der, publicKey)
        }
    }
}
