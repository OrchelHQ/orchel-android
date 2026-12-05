package com.orchel.account.google

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.orchel.core.account.ProviderAnswer
import com.orchel.core.account.ProviderSignIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Google's own sheet through Credential Manager. [serverClientId] is the app's web client id, which the
 * sign-in service checks as the token's audience; [activity] is the one on screen, which the sheet
 * needs. The token is answered to the caller and kept nowhere here.
 */
class GoogleProviderSignIn(
    private val serverClientId: String,
    private val activity: () -> Activity?,
) : ProviderSignIn {
    override suspend fun idToken(nonce: String): ProviderAnswer {
        val host = activity() ?: return ProviderAnswer.Unavailable
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId).setNonce(nonce).build())
            .build()
        return try {
            val credential = withContext(Dispatchers.Main) { CredentialManager.create(host).getCredential(host, request).credential }
            if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                ProviderAnswer.Unavailable
            } else {
                ProviderAnswer.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken)
            }
        } catch (_: GetCredentialCancellationException) {
            ProviderAnswer.Cancelled
        } catch (_: GetCredentialException) {
            ProviderAnswer.Unavailable
        } catch (_: GoogleIdTokenParsingException) {
            ProviderAnswer.Unavailable
        } catch (e: CancellationException) {
            throw e
        }
    }
}
