package com.untangle.core.datastore.session

/**
 * @property userId 계측 신원의 정본. **`auth/login`만 내려준다** — `refresh`·debug `test-login`
 *   응답엔 없어 nullable이고, 그 경로들은 기존 값을 승계한다.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String? = null,
)
