package com.untangle.feature.login.data.remote.dto

import kotlinx.serialization.Serializable

// Response fields are all nullable (defensive) — unwrapped to non-null only at the ACL boundary
// (SessionManager.persist guards the tokens).

@Serializable
internal data class LoginRequestDto(
    val provider: String,
    val idToken: String,
    val deviceInfo: String? = null,
)

@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

/** login/refresh 200 응답. On refresh the backend ROTATES both tokens — both are replaced when persisting. */
@Serializable
internal data class TokenResponseDto(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSeconds: Long? = null,
)

/** RFC7807 problem body (surfaced as a fallback message). */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)
