package com.untangle.feature.login.presentation.login

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.ProviderCredential

/**
 * Credential Manager Google sign-in — returns the backend-exchange [ProviderCredential];
 * [activity] must be an Activity [Context] (the system UI needs one). Throws on cancellation /
 * no credential / unexpected credential type. `setFilterByAuthorizedAccounts(false)`: 이 앱에
 * 미승인된 계정도 보여야 첫 로그인이 가능하다. [serverClientId] = OAuth **Web Client ID** —
 * NOT the Android client id(백엔드가 검증 가능한 audience는 Web 클라이언트뿐).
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
            // 프로필 전체 이름 우선 — 이름 필드는 "김영희"를 기대하지 "영희"가 아니다.
            displayName = google.displayName ?: google.givenName,
        )
    }

    throw IllegalStateException("예상치 못한 자격 증명 형식이에요 (${credential.type}).")
}

/**
 * 서버에 닿기 전에 끝난 실패의 분류 — 데이터 레이어의 번역 지점이 미치지 않는 유일한 경로라
 * 여기서 [LoginFailureReason]을 붙인다. 취소(시도 후 이탈)와 계정 부재(사용자 상태)를 나머지
 * 설정성 실패와 갈라야 실패율이 오독되지 않는다.
 */
internal fun Throwable.toGoogleSignInReason(): LoginFailureReason = when (this) {
    is GetCredentialCancellationException -> LoginFailureReason.CANCELLED
    is NoCredentialException -> LoginFailureReason.NO_ACCOUNT
    else -> LoginFailureReason.CREDENTIAL
}
