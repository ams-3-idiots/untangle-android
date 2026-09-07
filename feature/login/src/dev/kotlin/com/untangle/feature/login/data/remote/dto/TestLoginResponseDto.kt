package com.untangle.feature.login.data.remote.dto

import com.untangle.core.auth.AuthTokens
import kotlinx.serialization.Serializable

/** `:core:auth`의 갱신 응답 DTO는 `internal`이라 이 피처에서 보이지 않는다 — 같은 모양을 여기 둔다. */
@Serializable
internal data class TestLoginResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: String? = null,
)

/**
 * 방어적 DTO를 `:core:auth`가 받는 타입으로 좁히는 지점. 한쪽만 온 응답을 커밋하면 게이트는
 * 인증됐다고 판단하는데 모든 요청이 401을 받으므로, 여기서 실패로 만들어 로그인 화면에 남긴다.
 */
internal fun TestLoginResponseDto.toAuthTokens(): AuthTokens {
    val access = accessToken
    val refresh = refreshToken
    check(!access.isNullOrBlank() && !refresh.isNullOrBlank()) { "empty token" }
    return AuthTokens(accessToken = access, refreshToken = refresh, userId = userId)
}
