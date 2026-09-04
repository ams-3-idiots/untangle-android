package com.untangle.core.auth.remote

import kotlinx.serialization.Serializable

@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

/** 본문 없이 불러도 되는 선택 필드 — 서버는 기기 문자열을 세션 메타로만 쓴다. */
@Serializable
internal data class GuestRequestDto(
    val deviceInfo: String? = null,
)

/**
 * 방어적으로 전부 nullable이다 — 서버가 한쪽만 보내면 "토큰이 갱신됐다"고 착각한 채 빈 문자열을
 * 커밋하게 되고, 그 뒤 모든 요청이 401을 받는다.
 *
 * `userId`도 같은 이유로 nullable이다 — 서버는 발급·갱신 응답에 늘 싣지만, 빠뜨린 응답을 그대로
 * 덮으면 계측 신원이 사라지므로 `TokenManager`가 부재를 "모른다"로 읽어 저장된 값을 승계한다.
 *
 * `expiresInSeconds`는 담지 않는다 — 이 앱은 만료를 선제적으로 계산하지 않고 401에 반응해서만
 * 갱신하므로 읽는 곳이 없다.
 */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: String? = null,
)
