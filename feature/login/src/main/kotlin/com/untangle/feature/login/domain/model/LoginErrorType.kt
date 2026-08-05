package com.untangle.feature.login.domain.model

import com.untangle.core.network.error.HttpErrorType

/** 키 관례는 `api.<feature>.<reason>` — core:network는 seam만 공유한다. */
internal enum class LoginErrorType(
    override val type: String,
    override val errorMsg: String,
    override val isHandledOnDomain: Boolean,
) : HttpErrorType {
    INVALID_ID_TOKEN("api.auth.invalid_id_token", "Google idToken verification failed", true),
    VALIDATION("api.auth.validation", "Login request validation failed", true),
}
