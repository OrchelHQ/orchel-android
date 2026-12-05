package com.orchel.core.bundle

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
    /** `active` or `retired` in the keys document; absent in pins. Informational only. */
    val state: String? = null,
    val createdAt: String? = null,
)

/** The [from] key's signature (base64 DER) over [BundleTrust.endorsementStatement] of the [to] key. */
@Serializable
data class KeyEndorsement(val from: String, val to: String, val signature: String)

/**
 * The keys document the Registry serves at `GET /v1/keys`, or a project's pins (`signing/keys.json`),
 * which have the same shape with no [active] and no [endorsements]. Public data only.
 */
@Serializable
data class SigningKeys(
    val format: Int,
    val algorithm: String,
    val active: String? = null,
    val keys: List<SigningKey>,
    val endorsements: List<KeyEndorsement> = emptyList(),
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
 * Which keys this app trusts to sign its bundles (registry-signing-keys): the host's pins, and the keys
 * it has learned since through endorsements. A bundle names the key that signed it by id
 * ([com.orchel.core.transport.SignedBundle.keyId]); [BundleVerifier] verifies it under that key only if
 * it is trusted. When it is not, [BundleManager] reads the Registry's keys document once and follows
 * its endorsements from a trusted key to the bundle's, at most [MAX_ENDORSEMENT_STEPS] steps, each one
 * verified under the key before it and each key's id recomputed from its public key. Keys learned
 * that way are kept beside the [BundleStore], so they survive a restart, and are re-verified from the
 * pins when read back.
 *
 * [development] trusts the development key alone, which is what an app with no pins does: local mode,
 * and every app built before this change. A host built for a hosted project passes its project's
 * `signing/keys.json` through [fromPins]; it then does not trust the development key unless its pins
 * name it, so neither a development-signed bundle nor a development-signed seed is accepted.
 *
 * Thread-safe. No Android API, so the iOS SDK can follow it as it is.
 */
class BundleTrust private constructor(pins: List<SigningKey>) {
    private val pinned: Map<String, String> = pins.associate { it.keyId to it.publicKey }
    private val lock = CoreLock()
    private val learned = LinkedHashMap<String, String>()
    private val learnedEndorsements = mutableListOf<KeyEndorsement>()

    /** Whether a bundle signed by [keyId] can be verified without reading the keys document. */
    fun trusts(keyId: String): Boolean = lock.withLock { keyId in pinned || keyId in learned }

    /** The public key (base64 SubjectPublicKeyInfo DER) of the trusted key [keyId], or null. */
    fun publicKey(keyId: String): String? = lock.withLock { pinned[keyId] ?: learned[keyId] }

    /** Every trusted key, pins first, by id. */
    internal fun keys(): Map<String, String> = lock.withLock { pinned + learned }

    /**
     * Walks [document]'s endorsements from any trusted key to [keyId], breadth first, at most
     * [MAX_ENDORSEMENT_STEPS] steps. A step counts only when the endorsement verifies under the key it
     * comes from and the key it reaches has the id it is named by. When the walk reaches [keyId], the
     * keys on its path are learned and true is returned; otherwise nothing is learned.
     */
    internal fun follow(document: SigningKeys, keyId: String): Boolean = lock.withLock {
        if (trusts(keyId)) return true
        if (document.format != SigningKeys.FORMAT || document.algorithm != BaseProfile.Signing.ALGORITHM) return false
        val published = document.keys.groupBy { it.keyId }
        val from = document.endorsements.groupBy { it.from }
        class Step(val id: String, val publicKey: String, val via: KeyEndorsement?, val parent: Step?)
        val seen = keys().keys.toMutableSet()
        var frontier = keys().map { (id, key) -> Step(id, key, null, null) }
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
                        // Learned root first, so the stored document re-walks one rotation at a time.
                        val path = generateSequence(reached) { it.parent }.filter { it.via != null }.toList().asReversed()
                        for (learnt in path) {
                            learned[learnt.id] = learnt.publicKey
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

    /** The learned keys and the endorsements that reached them, as a keys document to store. */
    internal fun learnedDocument(): String = lock.withLock {
        SigningKeys.encode(
            SigningKeys(
                format = SigningKeys.FORMAT,
                algorithm = BaseProfile.Signing.ALGORITHM,
                keys = learned.map { (id, key) -> SigningKey(id, key) },
                endorsements = learnedEndorsements.distinct(),
            ),
        )
    }

    /**
     * Learns again what [stored] (a [learnedDocument] read back) still proves from the pins: each key
     * is walked to as if fetched, so an edited file teaches nothing, and keys a new set of pins no
     * longer reaches are dropped.
     */
    internal fun restoreLearned(stored: String?): Unit = lock.withLock {
        val document = stored?.let(SigningKeys::parse) ?: return
        for (key in document.keys) follow(document, key.keyId)
    }

    companion object {
        /** The development key's id: the key local mode signs with, trusted by an app with no pins. */
        const val DEVELOPMENT_KEY_ID = BaseProfile.Signing.KEY_ID

        /** The longest chain of endorsements followed from a trusted key. */
        const val MAX_ENDORSEMENT_STEPS = 16

        private const val ENDORSEMENT_PREFIX = "orchel-key-endorsement/v1"
        private val KEY_ID = Regex("^[0-9a-f]{32}$")

        /** Trusts the development key alone: an app with no pins, as before signing keys. */
        fun development(): BundleTrust = BundleTrust(listOf(SigningKey(DEVELOPMENT_KEY_ID, BaseProfile.Signing.PUBLIC_KEY)))

        /**
         * Trusts the keys a project's pins name: the text of its `signing/keys.json`, as of the commit
         * the app is built from. Throws [IllegalArgumentException] when it is not a pins document, names
         * no key, or names a key whose id is not its public key's, so a wrong file fails at start.
         */
        fun fromPins(json: String): BundleTrust {
            val pins = requireNotNull(SigningKeys.parse(json)) { "not a signing/keys.json of format ${SigningKeys.FORMAT} and ${BaseProfile.Signing.ALGORITHM}" }
            require(pins.keys.isNotEmpty()) { "the pins name no key" }
            for (pin in pins.keys) require(keyId(pin.publicKey) == pin.keyId) { "pin ${pin.keyId} is not the id of its public key" }
            return BundleTrust(pins.keys)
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

        /** Whether [value] has a key id's form; anything else from the wire is malformed. */
        fun isKeyId(value: String): Boolean = KEY_ID.matches(value)

        /** The exact bytes a key signs to endorse [keyId] with [publicKey]: UTF-8, no trailing newline. */
        fun endorsementStatement(keyId: String, publicKey: String): ByteArray =
            "$ENDORSEMENT_PREFIX\n$keyId\n$publicKey".encodeToByteArray()

        private fun endorsementValid(fromKey: String, endorsement: KeyEndorsement, toKey: String): Boolean {
            val signature = try {
                Base64Standard.decode(endorsement.signature)
            } catch (_: IllegalArgumentException) {
                return false
            }
            return BundleVerifier.signatureValid(endorsementStatement(endorsement.to, toKey), signature, fromKey)
        }
    }
}
