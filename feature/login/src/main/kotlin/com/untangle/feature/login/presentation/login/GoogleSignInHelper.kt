package com.untangle.feature.login.presentation.login

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.login.R
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.ProviderCredential

/**
 * [activity]는 Activity [Context]여야 한다(시스템 UI가 요구). `setFilterByAuthorizedAccounts(false)`:
 * 이 앱에 미승인된 계정도 보여야 첫 로그인이 가능하다. [serverClientId]는 OAuth **Web Client ID**로,
 * Android client id가 아니다 — 백엔드가 검증할 수 있는 audience는 Web 클라이언트뿐.
 */
internal suspend fun requestGoogleCredential(
    activity: Context,
    serverClientId: String,
): ProviderCredential {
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
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        return ProviderCredential(
            idToken = google.idToken,
            displayName = google.displayName ?: google.givenName,
        )
    }

    throw UnexpectedCredentialException(credential.type)
}

internal class UnexpectedCredentialException(val credentialType: String) :
    IllegalStateException("Unexpected credential type: $credentialType")

/** 서버에 닿기 전에 끝난 실패라 데이터 레이어의 번역 지점을 지나지 않는다 — 분류를 여기서 붙인다. */
internal fun Throwable.toGoogleSignInReason(): LoginFailureReason = when (this) {
    is GetCredentialCancellationException -> LoginFailureReason.CANCELLED
    is NoCredentialException -> LoginFailureReason.NO_ACCOUNT
    else -> LoginFailureReason.CREDENTIAL
}

internal fun Throwable.toGoogleSignInMessage(): UiText? = when (this) {
    is UnexpectedCredentialException ->
        uiText(R.string.login_error_unexpected_credential, credentialType)

    else -> message?.let { UiText.Raw(it) }
}
