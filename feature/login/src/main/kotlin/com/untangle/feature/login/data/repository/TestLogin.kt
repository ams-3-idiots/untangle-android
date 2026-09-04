package com.untangle.feature.login.data.repository

import com.untangle.core.auth.AuthTokens

/**
 * dev flavor 전용 수동 로그인 seam — 개발 편의의 유일한 진입점이다(콜드스타트 자동 우회는 은퇴).
 * 버튼이 opt-in이라 콜드스타트는 언제나 실 Google 플로우를 탄다. 토큰을 저장하지 않고
 * **반환**한다 — `:core:auth`의 `TokenManager`가 토큰 변이의 유일한 지점으로 남는다.
 */
internal interface TestLogin {

    /** prod flavor에서는 항상 `false`. */
    val isAvailable: Boolean

    /** `null` = 사용 불가·실패. 취소만 전파한다. */
    suspend fun attempt(): AuthTokens?
}
