package com.orchel.core.platform

/**
 * ECDSA P-256 with SHA-256 over [message], with a DER (X9.62) [signature], against a
 * SubjectPublicKeyInfo DER [spki]. False for any key, signature or encoding the platform refuses.
 */
internal expect fun verifyEcdsaP256Sha256(spki: ByteArray, message: ByteArray, signature: ByteArray): Boolean

/** SHA-256 of [bytes]. */
internal expect fun sha256(bytes: ByteArray): ByteArray

/** Fills [bytes] from the platform's cryptographic random source. */
internal expect fun fillSecureRandom(bytes: ByteArray)
