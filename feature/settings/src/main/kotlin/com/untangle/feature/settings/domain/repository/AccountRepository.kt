package com.untangle.feature.settings.domain.repository

internal interface AccountRepository {

    /**
     * 서버 삭제가 성공했을 때만 기기 흔적을 지운다(세션 clear가 앱을 로그인 게이트로 되돌린다).
     * `false` = 실패 — 로컬 무변경이고 계정은 서버에 그대로 남아 있다.
     */
    suspend fun deleteAccount(): Boolean

    /**
     * Clears the on-device session and user prefs so the login gate takes the app back to sign-in.
     * No server call, and no failure escapes — a logout that crashes leaves the user signed in.
     */
    suspend fun logout()
}
