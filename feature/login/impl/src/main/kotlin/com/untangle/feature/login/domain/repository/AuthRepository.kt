package com.untangle.feature.login.domain.repository

/**
 * 세션 시작 **행위**만 남는다 — 인증 상태·로그아웃은 이 계약이 아니다: 상태는 `:core:auth`의
 * `TokenManager.authState`가, 세션을 비우는 일은 설정 화면이 소유한다.
 *
 * 실패는 번역하지 않고 그대로 던진다 — 계측 `reason`과 문구는 ViewModel이 고른다.
 */
internal interface AuthRepository {

    suspend fun startGuestSession()

    /** prod flavor에서는 항상 `false`. */
    val isDevSessionAvailable: Boolean

    /** `false`면 개발 계정 seam이 세션을 돌려주지 못했다. */
    suspend fun startDevSession(): Boolean
}
