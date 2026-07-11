package com.untangle.feature.login.presentation.login

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Runs the Google sign-in flow via Credential Manager and returns the raw **Google idToken** to
 * hand to the backend (`POST api/v1/auth/login`). Suspends on the system credential UI.
 *
 * `setFilterByAuthorizedAccounts(false)` shows all Google accounts on the device (not just ones
 * already authorized for this app) so first-time sign-in works. Throws (surfaced to the ViewModel
 * as [LoginContract.Intent.SignInFailed]) on cancellation, no-credential, or an unexpected
 * credential type.
 *
 * @param activity an Activity [Context] — Credential Manager needs one to show its UI
 *   (obtain via [Context.findActivity]).
 * @param serverClientId the OAuth **Web Client ID** (res `google_web_client_id`) — NOT the Android
 *   client id.
 */
internal suspend fun requestGoogleIdToken(activity: Context, serverClientId: String): String {
    val option = GetGoogleIdOption.Builder()
        .setServerClientId(serverClientId)
        .setFilterByAuthorizedAccounts(false)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(option)
        .build()

    val result = CredentialManager.create(activity).getCredential(activity, request)
    val credential = result.credential

    if (credential is CustomCredential &&
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }

    throw IllegalStateException("예상치 못한 자격 증명 형식이에요 (${credential.type}).")
}
