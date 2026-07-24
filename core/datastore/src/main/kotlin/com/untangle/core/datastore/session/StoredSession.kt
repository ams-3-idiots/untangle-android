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
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
)
