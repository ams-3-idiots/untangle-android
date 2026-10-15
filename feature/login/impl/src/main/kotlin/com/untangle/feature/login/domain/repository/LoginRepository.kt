package com.untangle.feature.login.domain.repository

/**
 * 세션 시작 **행위**만 남는다 — 인증 상태·로그아웃은 이 계약이 아니다: 상태는 `:core:auth`의
 * `TokenManager.authState`가, 세션을 비우는 일은 설정 화면이 소유한다.
 *
 * 모든 [Result.failure]는 `LoginFailure`다 — 계측 `reason`과 서버 사유(`serverDetail`)를 싣고, 문구는 ViewModel이 고른다.
 */
internal interface LoginRepository {

    suspend fun startGuestSession(): Result<Unit>

    /** prod flavor에서는 항상 `false`. */
    val isDevSessionAvailable: Boolean

    suspend fun startDevSession(): Result<Unit>
}
