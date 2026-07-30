package com.untangle.feature.login.data.remote.dto

import kotlinx.serialization.Serializable

// Response fields are all nullable (defensive) — unwrapped to non-null only at the ACL boundary
// (SessionManager.persist guards the tokens).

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
 * login/refresh/test-login 200 응답. On refresh the backend ROTATES both tokens — both are
 * replaced when persisting.
 *
 * 서버는 스키마를 둘로 나눠 두었지만(`LoginResponse` = `TokenResponse` + `userId`) 클라이언트는
 * 하나로 받는다: 세 엔드포인트가 [SessionManager.persist]라는 같은 커밋 지점을 지나므로 타입을
 * 쪼개면 토큰 가드가 두 벌이 된다. [userId]의 nullable은 방어적 관례가 아니라 **계약**이다 —
 * `auth/login`만 채우고 `refresh`·debug `test-login`은 필드 자체를 보내지 않는다.
 */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSeconds: Long? = null,
    val userId: String? = null,
)

/** RFC7807 problem body (surfaced as a fallback message). */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)
