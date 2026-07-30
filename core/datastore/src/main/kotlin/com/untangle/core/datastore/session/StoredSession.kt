package com.untangle.core.datastore.session

/**
 * The persisted authentication session. Only the minimal token material lives here —
 * profile/user details belong to feature:login's domain.
 *
 * @property accessToken bearer token attached to backend requests.
 * @property refreshToken token used to mint a new [accessToken] when it expires.
 * @property expiresAtEpochSec absolute expiry as epoch **seconds** (not a TTL) — computed as
 *   `now + expiresInSeconds` before persisting, so freshness is a comparison against the
 *   current time without knowing when the token was issued.
 * @property userId server-issued analytics identifier — 계측 신원의 **정본**이라 여기 저장해
 *   프로세스 재시작 후에도 같은 값을 읽는다. **`auth/login`만 내려준다** — `refresh`와 debug
 *   `test-login` 응답엔 없으므로 nullable이고, 그 경로들은 기존 값을 승계한다. 세션과 수명을
 *   같이해야 다음 사용자에게 이월되지 않는다.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String? = null,
)
