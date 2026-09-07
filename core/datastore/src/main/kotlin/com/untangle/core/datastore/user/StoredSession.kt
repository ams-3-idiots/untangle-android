package com.untangle.core.datastore.user

/**
 * @property userId 계측 신원의 정본. **익명 발급 응답만 내려준다** — 갱신 응답엔 없어 nullable이고,
 *   그 경로는 기존 값을 승계한다.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
)
