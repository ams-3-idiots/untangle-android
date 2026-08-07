package com.untangle.core.auth.impl.remote

import kotlinx.serialization.Serializable

@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

/**
 * 방어적으로 전부 nullable이다 — 서버가 한쪽만 보내면 "토큰이 갱신됐다"고 착각한 채 빈 문자열을
 * 커밋하게 되고, 그 뒤 모든 요청이 401을 받는다. `userId`는 이 응답에 없다(로그인 응답에만 있어
 * 저장된 값을 승계한다).
 */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
)
