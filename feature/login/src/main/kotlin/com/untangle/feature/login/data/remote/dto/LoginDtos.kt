package com.untangle.feature.login.data.remote.dto

import com.untangle.core.auth.AuthTokens
import kotlinx.serialization.Serializable

@Serializable
internal data class LoginRequestDto(
    val provider: String,
    val idToken: String,
    val deviceInfo: String? = null,
)

/**
 * `auth/login`과 dev flavor의 `auth/test-login`이 같은 모양을 돌려준다. [userId]는 **로그인 응답에만**
 * 있고 갱신 응답엔 없다 — 그래서 계측 신원의 출처는 이 응답 하나뿐이다.
 */
@Serializable
internal data class LoginResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: String? = null,
)

/** RFC7807 problem body. */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)

/**
 * 방어적 DTO를 `:core:auth`가 받는 타입으로 좁히는 지점. 한쪽만 온 응답을 커밋하면 게이트는
 * 인증됐다고 판단하는데 모든 요청이 401을 받으므로, 여기서 실패로 만들어 로그인 화면에 남긴다.
 */
internal fun LoginResponseDto.toAuthTokens(): AuthTokens {
    val access = accessToken
    val refresh = refreshToken
    check(!access.isNullOrBlank() && !refresh.isNullOrBlank()) { "empty token" }
    return AuthTokens(accessToken = access, refreshToken = refresh, userId = userId)
}
