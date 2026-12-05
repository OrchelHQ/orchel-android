package com.orchel.core.transport

import com.orchel.core.protocol.SessionContract
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A live session as the host keeps it across process death (persistence-and-restoration, decision
 * 2): in the platform's saved state only, never on disk, never in a log. [deadlineMs] is the local
 * end of the session and [savedAtMs] the moment it was saved, both on the elapsed-realtime clock,
 * which keeps counting through sleep and restarts at a reboot.
 */
@Serializable
class SavedSession(
    val token: String,
    val subject: String,
    val ref: String,
    val contract: SessionContract,
    val expiresInSeconds: Int? = null,
    val deadlineMs: Long,
    val savedAtMs: Long,
) {
    /** The session again, unless its deadline has passed at [nowMs] or the clock went back (a reboot). */
    fun live(nowMs: Long): Session? {
        if (nowMs < savedAtMs || nowMs >= deadlineMs) return null
        return Session(token = token, subject = subject, expiresInSeconds = expiresInSeconds, ref = ref, contract = contract)
    }

    fun encode(): String = json.encodeToString(serializer(), this)

    override fun toString(): String = "SavedSession(subject=$subject, ref=$ref)"

    companion object {
        private val json = Json { ignoreUnknownKeys = false }

        fun of(session: Session, deadlineMs: Long, nowMs: Long): SavedSession =
            SavedSession(session.token, session.subject, session.ref, session.contract, session.expiresInSeconds, deadlineMs, nowMs)

        /** The saved session in [text], or null when it is not one. */
        fun decode(text: String): SavedSession? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}
