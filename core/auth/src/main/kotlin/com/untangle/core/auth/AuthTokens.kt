package com.untangle.core.auth

/**
 * 발급처(익명 발급·실 로그인·갱신·debug 지름길)와 무관한 토큰 한 벌. 토큰을 만들어 오는 쪽은 자기
 * wire DTO를 이 타입으로 옮겨 [TokenManager.persist]에 넘기고, 그 뒤로는 이 모듈만 토큰을 만진다.
 *
 * @property userId 계측 신원. **익명 발급(`auth/guest`)만 내려준다** — 갱신·로그인 교환·`test-login`
 *   응답엔 없어 nullable이고, 그 경로들은 `null`을 넘겨 저장된 값을 승계시킨다(덮어쓰지 않는다).
 */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
)
