package com.orchel.core.account

/**
 * A provider's own sign-in sheet on this device. [nonce] comes from the sign-in service, is used once
 * and must be in the token it answers. The optional `account-google` module implements it; an app
 * without that module has none, and the provider answers [AccountCode.PROVIDER_UNAVAILABLE].
 */
fun interface ProviderSignIn {
    suspend fun idToken(nonce: String): ProviderAnswer
}

sealed interface ProviderAnswer {
    class Token(val idToken: String) : ProviderAnswer {
        override fun toString(): String = "Token(redacted)"
    }

    data object Cancelled : ProviderAnswer
    data object Unavailable : ProviderAnswer
}
