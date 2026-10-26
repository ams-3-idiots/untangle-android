package com.untangle.feature.login.data.repository

import com.untangle.core.auth.AuthTokens

/**
 * dev flavor 전용 개발 계정 세션 seam. 구현은 flavor 소스셋에 있어 `prod` 아티팩트에는 no-op만
 * 실린다. 토큰을 저장하지 않고 **반환**한다 — `:core:auth`의 `TokenManager`가 토큰 변이의 유일한
 * 지점으로 남는다.
 */
internal interface TestLogin {

    /** prod flavor에서는 항상 `false`. */
    val isAvailable: Boolean

    /** `null`이면 테스트 키가 없다. 요청 실패는 그대로 던진다. */
    suspend fun attempt(): AuthTokens?
}
