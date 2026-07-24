package com.untangle.feature.login.domain.repository

import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.flow.Flow

/** Auth domain contract. Every [Result.failure]는 사용자용 한국어 메시지를 담는다(번역은 impl 단일 지점). */
internal interface LoginRepository {

    val loginState: Flow<LoginState>

    suspend fun loginWithGoogle(idToken: String): Result<Unit>

    /** Always `false` in release — the login screen renders its dev entry point only when true. */
    val isDevLoginAvailable: Boolean

    suspend fun devLogin(): Result<Unit>

    /** Best-effort remote revocation, then always clears the local session (→ back to login). */
    suspend fun logout()
}
