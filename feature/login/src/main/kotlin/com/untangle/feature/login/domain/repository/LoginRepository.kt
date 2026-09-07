package com.untangle.feature.login.domain.repository

/**
 * 로그인 **행위**만 남는다 — 인증 상태·로그아웃은 이 계약이 아니다: 상태는 `:core:auth`의
 * `TokenManager.authState`가, 세션을 비우는 일은 설정 화면이 소유한다.
 *
 * 모든 [Result.failure]는 `LoginFailure`다 — 사용자 문구와 계측 `reason`을 함께 싣는다.
 */
internal interface LoginRepository {

    suspend fun loginWithGoogle(idToken: String): Result<Unit>

    /** prod flavor에서는 항상 `false`. */
    val isTestLoginAvailable: Boolean

    suspend fun testLogin(): Result<Unit>

    suspend fun startGuestSession(): Result<Unit>
}
