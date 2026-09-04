package com.untangle.core.auth

/**
 * 발급처(익명 발급·실 로그인·갱신·debug 지름길)와 무관한 토큰 한 벌. 토큰을 만들어 오는 쪽은 자기
 * wire DTO를 이 타입으로 옮겨 [TokenManager.persist]에 넘기고, 그 뒤로는 이 모듈만 토큰을 만진다.
 *
 * @property userId 계측 신원. 서버는 발급·갱신 응답에 늘 싣지만, 빠뜨린 응답이 와도 저장된 값을
 *   지우지 않으려고 nullable이다 — `null`은 "없다"가 아니라 "모른다"이고 [TokenManager.persist]가
 *   그때 저장된 값을 승계시킨다.
 */
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
)
