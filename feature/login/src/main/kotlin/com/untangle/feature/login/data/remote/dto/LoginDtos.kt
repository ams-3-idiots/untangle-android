package com.untangle.feature.login.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class LoginRequestDto(
    val provider: String,
    val idToken: String,
    val deviceInfo: String? = null,
)

@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

/**
 * login·refresh·test-login 200 응답을 한 타입으로 받는다 — 서버 스키마는 둘로 나뉘어 있지만
 * (`LoginResponse` = `TokenResponse` + `userId`) 셋이 같은 커밋 지점을 지나므로 쪼개면 토큰 가드가
 * 두 벌이 된다. [userId]의 nullable은 **계약**이다 — `auth/login`만 채우고 `refresh`·`test-login`은
 * 필드 자체를 보내지 않는다.
 */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSeconds: Long? = null,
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
