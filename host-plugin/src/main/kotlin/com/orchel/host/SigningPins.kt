package com.orchel.host

import groovy.json.JsonException
import groovy.json.JsonSlurper
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/**
 * What a release build asks of the project's pins (`signing/keys.json`, registry-signing-keys): the file
 * is there, it is a pins document that names at least one key, each by the id of its public key, and
 * none of them is the development key. The development key's private half is published with Orchel, so
 * anyone can sign with it: a build that ships never trusts it. The SDK holds a debug build to none of
 * this, and holds a release build to it again when the app starts.
 */
internal object SigningPins {
    /** The development key's id: the SDK's `BaseProfile.Signing.KEY_ID`. */
    const val DEVELOPMENT_KEY_ID = "35612788a74f82eecdea260978ff4c70"

    private const val FORMAT = 1
    private const val ALGORITHM = "ecdsa-p256-sha256"

    /**
     * Why a release build cannot carry [file] as its pins, as a sentence naming the file and what to do;
     * null when it can. [file] is where the pins are looked for, whether or not anything is there.
     */
    fun problem(file: File?): String? {
        if (file == null || !file.isFile) {
            val where = file?.path ?: "signing/keys.json"
            return "No signing pins: $where is missing. A release build trusts only its project's own release signing keys, " +
                "never the development key. Build from a commit that has the file (the Studio commits it as " +
                "\"Orchel: release signing keys\"; a project run on your own computer lists the public half of the key " +
                "its Registry signs with), or point orchelHost.signingPins at it."
        }
        val document = try {
            JsonSlurper().parse(file) as? Map<*, *>
        } catch (_: JsonException) {
            null
        }
        val keys = (document?.get("keys") as? List<*>)?.map { it as? Map<*, *> }
        if (document == null || keys == null || (document["format"] as? Number)?.toInt() != FORMAT || document["algorithm"] != ALGORITHM) {
            return "Not signing pins: $file is not a signing/keys.json of format $FORMAT and $ALGORITHM."
        }
        if (keys.isEmpty()) return "Signing pins that name no key: $file. A release build needs at least one of the project's release signing keys."
        for ((at, key) in keys.withIndex()) {
            val named = key?.get("keyId") as? String
            val public = key?.get("publicKey") as? String
            val own = public?.let(::keyId)
            if (named == null || own == null) return "Not signing pins: $file keys[$at] has no keyId and base64 publicKey."
            if (named == DEVELOPMENT_KEY_ID || own == DEVELOPMENT_KEY_ID) {
                return "Signing pins that list the development key: $file keys[$at] is key $DEVELOPMENT_KEY_ID, which anyone can sign with. " +
                    "A release build never trusts it: remove that key from the file and sign the project's releases with a key of its own."
            }
            if (named != own) return "Not signing pins: $file keys[$at] names $named, which is not the id of its public key."
        }
        return null
    }

    /** A key's id: the lowercase hex of the first 16 bytes of the SHA-256 of its SubjectPublicKeyInfo DER; null when [publicKey] is not base64. */
    fun keyId(publicKey: String): String? {
        val der = try {
            Base64.getDecoder().decode(publicKey)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return MessageDigest.getInstance("SHA-256").digest(der).copyOf(16).joinToString("") { "%02x".format(it) }
    }
}
