package com.untangle.feature.login.domain.model

import com.untangle.core.network.error.HttpErrorType

/** Feature-owned `HttpErrorType` keys (관례 `api.<feature>.<reason>` — core:network는 seam만 공유). */
internal enum class LoginErrorType(
    override val type: String,
    override val errorMsg: String,
    override val isHandledOnDomain: Boolean,
) : HttpErrorType {
    INVALID_ID_TOKEN("api.auth.invalid_id_token", "Google idToken verification failed", true),
    VALIDATION("api.auth.validation", "Login request validation failed", true),
}
