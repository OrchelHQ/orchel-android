package com.orchel.core.account

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What a device keeps of a sign-in: the token and who it is for, never a credential, an address or a code. */
class KeptAccount(val deviceToken: DeviceToken, val subject: String, val guest: Boolean) {
    /** The one line an [AccountKeeping] encrypts. */
    fun encode(): ByteArray = json.encodeToString(Line.serializer(), Line(deviceToken.value, subject, guest)).encodeToByteArray()

    override fun toString(): String = "KeptAccount(redacted)"

    @Serializable
    private class Line(@SerialName("token") val token: String, val subject: String, val guest: Boolean)

    companion object {
        private val json = Json { ignoreUnknownKeys = false }

        /** The account in [bytes], or null when they are not one. */
        fun decode(bytes: ByteArray): KeptAccount? = try {
            val line = json.decodeFromString(Line.serializer(), bytes.decodeToString())
            KeptAccount(DeviceToken(line.token), line.subject, line.guest)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/**
 * Where the device token outlives the process (backend-sign-in). An implementation encrypts it under
 * a key that cannot leave the device's secure storage, outside every backup. None of these throws:
 * what cannot be read is nobody signed in, and what cannot be written lasts as long as the process.
 * Called off the main thread, one call at a time.
 */
interface AccountKeeping {
    fun read(): KeptAccount?

    fun write(account: KeptAccount): Boolean

    fun clear()

    /** Keeps nothing: every process starts signed out. */
    object None : AccountKeeping {
        override fun read(): KeptAccount? = null
        override fun write(account: KeptAccount): Boolean = false
        override fun clear() = Unit
    }
}
