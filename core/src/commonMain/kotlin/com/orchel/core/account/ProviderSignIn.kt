package com.orchel.core.account

/**
 * A provider's own sign-in sheet on this device: Google's on Android (the optional `account-google`
 * module) and Apple's on iOS (the SDK's `OrchelAccountApple` library). [signIn]'s nonce comes from the
 * sign-in service, is used once and must be in the token the sheet answers. A device with no sheet for a
 * provider has none of these for it, and that provider answers [AccountCode.PROVIDER_UNAVAILABLE].
 */
fun interface ProviderSignIn {
    suspend fun signIn(nonce: String): ProviderAnswer
}

/** What came of a provider's sheet. */
sealed interface ProviderAnswer {
    /**
     * The person signed in: the provider's [idToken], and the one-use [authorizationCode] of a provider
     * whose service is given one (Apple's, which it exchanges to be able to revoke the sign-in later).
     * Both go to the sign-in service alone and are kept nowhere on the device.
     */
    class Token(val idToken: String, val authorizationCode: String? = null) : ProviderAnswer {
        override fun toString(): String = "Token(redacted)"
    }

    /** The person closed the sheet. */
    data object Cancelled : ProviderAnswer

    /** The sheet could not be shown, or it failed. */
    data object Unavailable : ProviderAnswer
}
