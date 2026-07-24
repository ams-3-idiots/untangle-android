package com.untangle.feature.login.presentation.login

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Credential Manager Google sign-in — returns the raw **Google idToken** for the backend exchange;
 * [activity] must be an Activity [Context] (the system UI needs one). Throws on cancellation /
 * no credential / unexpected credential type. `setFilterByAuthorizedAccounts(false)`: 이 앱에
 * 미승인된 계정도 보여야 첫 로그인이 가능하다. [serverClientId] = OAuth **Web Client ID** —
 * NOT the Android client id(백엔드가 검증 가능한 audience는 Web 클라이언트뿐).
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
