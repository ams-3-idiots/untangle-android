package com.untangle.feature.login.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * Wire DTOs for the auth endpoints. Following api-dto-code-gen, response fields are **all
 * nullable** (defensive against a backend that omits/renames fields) and unwrapped to non-null
 * only at the ACL boundary (SessionManager.persist guards the tokens). Request DTOs are exact.
 */

/** `POST api/v1/auth/login` body — `{provider, idToken, deviceInfo?}`. */
@Serializable
internal data class LoginRequestDto(
    val provider: String,
    val idToken: String,
    val deviceInfo: String? = null,
)

/** `POST api/v1/auth/refresh` / `logout` body — `{refreshToken}`. */
@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

/**
 * 200 response for login/refresh — `{accessToken, refreshToken, expiresInSeconds}`.
 * On refresh the backend ROTATES both tokens, so both are replaced when persisting.
 */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSeconds: Long? = null,
)

/** RFC7807 problem body — `{type, title, status, detail}` (surfaced as a fallback message). */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)
