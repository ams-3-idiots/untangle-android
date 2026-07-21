package com.untangle.core.datastore.session

/**
 * The persisted authentication session (Google login).
 *
 * Written to Preference DataStore by feature:login's session manager and read back
 * as the single source of truth for "am I logged in". Only the minimal token
 * material lives here — profile/user details belong to feature:login's domain.
 *
 * @property accessToken bearer token attached to backend requests.
 * @property refreshToken token used to mint a new [accessToken] when it expires.
 * @property expiresAtEpochSec absolute expiry as epoch **seconds** (not a TTL).
 *   feature:login computes it as `now + expiresInSeconds` before persisting, so the
 *   holder can decide freshness by comparing against the current time without
 *   needing to remember when the token was issued.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
)
