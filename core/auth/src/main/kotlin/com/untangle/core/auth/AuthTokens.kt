package com.untangle.core.auth

/**
 * 발급처(익명 발급·실 로그인·갱신·debug 지름길)와 무관한 토큰 한 벌. 토큰을 만들어 오는 쪽은 자기
 * wire DTO를 이 타입으로 옮겨 [TokenManager.persist]에 넘기고, 그 뒤로는 이 모듈만 토큰을 만진다.
 *
 * @property userId 계측 신원. **익명 발급(`auth/guest`) 응답만 내려준다** — 갱신 응답엔 없어
 *   nullable이고, 그 경로는 `null`을 넘겨 저장된 값을 승계시킨다(덮어쓰지 않는다).
 * @property sessionInstanceId 비민감 로컬 세션 식별자. 발급처는 모르며 [TokenManager]가 처음 커밋할
 *   때 만들고 토큰 갱신과 콜드스타트에서는 보존한다.
 */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
    val sessionInstanceId: String? = null,
)
