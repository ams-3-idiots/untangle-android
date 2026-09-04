package com.untangle.core.datastore.user

/**
 * @property userId 계측 신원의 정본. `auth/guest`·`auth/login`·`auth/refresh`가 모두 내려주고,
 *   dev flavor의 `test-login`만 주지 않아 nullable이다 — 그 경로는 기존 값을 승계한다.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
)
