package com.orchel.core.account

/** The sign-in service's routes, as a device uses them. */
interface AccountRoutes {
    val origin: AccountOrigin

    suspend fun methods(): AccountAnswer<AccountMethods>
    suspend fun requestCode(email: String): AccountAnswer<Unit>
    suspend fun verifyCode(email: String, code: String): AccountAnswer<SignedIn>
    suspend fun challenge(): AccountAnswer<AccountChallenge>
    suspend fun google(idToken: String, nonce: String): AccountAnswer<SignedIn>
    suspend fun apple(idToken: String, nonce: String, authorizationCode: String): AccountAnswer<SignedIn>
    suspend fun guest(): AccountAnswer<SignedIn>
    suspend fun renew(token: DeviceToken): AccountAnswer<IssuedCredential>
    suspend fun signOut(token: DeviceToken, everywhere: Boolean): AccountAnswer<Unit>

    /** True when it is gone now, false when the service finishes it later: signed out either way. */
    suspend fun delete(token: DeviceToken): AccountAnswer<Boolean>
}
