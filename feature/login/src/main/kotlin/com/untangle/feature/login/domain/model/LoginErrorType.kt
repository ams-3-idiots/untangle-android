package com.untangle.feature.login.domain.model

import com.untangle.core.network.error.HttpErrorType

/**
 * Feature-owned error keys for the auth endpoints — the `HttpErrorType` implementation this
 * slice matches server error bodies against (via
 * [com.untangle.core.network.error.matchErrorTypeOrNull]). There is no shared error enum in
 * core:network; only the seam is shared (convention key `api.<feature>.<reason>`).
 *
 * - [INVALID_ID_TOKEN] : 401 — the Google idToken failed backend verification.
 * - [VALIDATION]       : 422 — the login request body failed validation.
 */
internal enum class LoginErrorType(
    override val type: String,
    override val errorMsg: String,
    override val isHandledOnDomain: Boolean,
) : HttpErrorType {
    INVALID_ID_TOKEN("api.auth.invalid_id_token", "Google idToken verification failed", true),
    VALIDATION("api.auth.validation", "Login request validation failed", true),
}
