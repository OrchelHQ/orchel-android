package com.orchel.core.account

import com.orchel.core.transport.FailureCode

/** The long-lived token of one sign-in on this device (backend-sign-in): kept only by [AccountKeeping], sent only to the account routes. */
class DeviceToken(val value: String) {
    init {
        require(PATTERN.matches(value)) { "not a device token" }
    }

    override fun equals(other: Any?): Boolean = other is DeviceToken && other.value == value
    override fun hashCode(): Int = value.hashCode()
    override fun toString(): String = "DeviceToken(redacted)"

    companion object {
        /** What the sign-in service takes as one; nothing here could leave its header. */
        val PATTERN = Regex("^[A-Za-z0-9%._~+/=-]{20,512}$")
    }
}

/** The fifteen-minute credential loads and actions carry. In memory only. */
class Credential(val value: String) {
    init {
        require(PATTERN.matches(value)) { "not a credential" }
    }

    override fun toString(): String = "Credential(redacted)"

    companion object {
        val PATTERN = Regex("^[A-Za-z0-9%._~+/=-]{16,2048}$")
    }
}

/** A credential with who it speaks for; [expiresInSeconds] as the service granted it. */
class IssuedCredential(val credential: Credential, val expiresInSeconds: Int, val subject: String) {
    override fun toString(): String = "IssuedCredential(redacted)"
}

/** What a sign-in answers: the device token, its first credential and whose they are. */
class SignedIn(val deviceToken: DeviceToken, val issued: IssuedCredential, val guest: Boolean) {
    override fun toString(): String = "SignedIn(redacted)"
}

/** The methods an app offers. */
data class AccountMethods(val methods: List<String>, val guest: Boolean)

/** A one-use nonce for a provider's sign-in. */
class AccountChallenge(val nonce: String, val expiresInSeconds: Int) {
    override fun toString(): String = "AccountChallenge(redacted)"
}

/**
 * Why an account request did not go through: the sign-in service's own codes, and the device's.
 * Value-free and closed, so one may be shown, bound and counted.
 */
enum class AccountCode {
    SESSION_REQUIRED,
    CODE_INVALID,
    TOKEN_INVALID,
    METHOD_OFF,
    EMAIL_CODE_REQUIRED,
    TOO_MANY,
    MAIL_CAP,
    MAIL_UNAVAILABLE,
    FRESH_SIGN_IN_REQUIRED,
    REQUEST_INVALID,
    ACCOUNT_DELETING,
    /** The app's address has no sign-in. */
    SIGN_IN_OFF,
    /** The service answered something this build does not know. */
    SERVICE_FAILED,
    /** Nothing answered: whether it happened is not known. */
    NETWORK,
    /** The device has no provider sign-in to show, or it failed. */
    PROVIDER_UNAVAILABLE,
    /** The person closed the provider's sheet. */
    PROVIDER_CANCELLED,
}

sealed interface AccountAnswer<out T> {
    class Ok<T>(val value: T) : AccountAnswer<T>

    /** [status] is the service's, or null when nothing answered; [retryAfterSeconds] how long it said to wait. */
    data class Refused(val code: AccountCode, val status: Int? = null, val retryAfterSeconds: Int? = null) : AccountAnswer<Nothing>
}

/** Who is signed in on this device. */
sealed interface AccountState {
    /** What the device keeps has not been read yet. */
    data object Unknown : AccountState
    data object SignedOut : AccountState

    /** [subject] is the account's opaque id. [number] tells two sign-ins apart, of one account too. */
    data class Present(val subject: String, val guest: Boolean, val number: Int) : AccountState {
        override fun toString(): String = "Present(guest=$guest, number=$number)"
    }
}

/** What a trust-zone request is told when it asks for a credential. */
sealed interface Access {
    class Granted(val credential: Credential) : Access {
        override fun toString(): String = "Granted(redacted)"
    }

    /** Nobody, or somebody else, is signed in. */
    data object SignedOut : Access

    /** The credential could not be renewed just now; the sign-in stands. */
    data class Unavailable(val code: FailureCode) : Access
}

/** Where a transport of an app with accounts gets the credential of every trust-zone request. */
interface AccessSource {
    val origin: AccountOrigin

    /** A credential for [subject], renewed first when it is about to expire. */
    suspend fun access(subject: String): Access

    /** Another credential for [subject] after the trust zone refused [refused]. */
    suspend fun renewed(subject: String, refused: Credential): Access
}

/**
 * The one address accounts are at. Only `https`, or with [of]'s `local` (a debug build) `http` at a
 * loopback name, so a token never crosses a network in clear.
 */
class AccountOrigin private constructor(internal val scheme: String, internal val host: String, internal val port: Int) {
    /** `scheme://host:port`, what a kept token is bound to. */
    val text: String = "$scheme://$host:$port"

    internal val loopback: Boolean get() = host in LOOPBACK

    override fun equals(other: Any?): Boolean = other is AccountOrigin && other.text == text
    override fun hashCode(): Int = text.hashCode()
    override fun toString(): String = "AccountOrigin($text)"

    companion object {
        private val LOOPBACK = setOf("localhost", "127.0.0.1", "::1")

        fun of(origin: String, local: Boolean = false): AccountOrigin {
            val url = requireNotNull(parseHttpOrigin(origin)) { "not an origin" }
            require(url.bare) { "an origin has no path, query or user" }
            require(url.scheme == "https" || (local && url.host in LOOPBACK)) { "accounts need https" }
            return AccountOrigin(url.scheme, url.host, url.port)
        }

        internal fun isLoopbackHost(host: String): Boolean = host in LOOPBACK
    }
}

/**
 * An `http` or `https` URL's scheme, host (lowercase, an IPv6 address without brackets) and port
 * (the scheme's default when none is written), and whether it is bare: path `/` or none, and no query,
 * fragment or user.
 */
internal class ParsedOrigin(val scheme: String, val host: String, val port: Int, val bare: Boolean)

/** [text] as an `http` or `https` URL, or null when it is not one: OkHttp's parser on the JVM, Foundation's on iOS. */
internal expect fun parseHttpOrigin(text: String): ParsedOrigin?
