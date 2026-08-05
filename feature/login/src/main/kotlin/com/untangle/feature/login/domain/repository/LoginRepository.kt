package com.untangle.feature.login.domain.repository

import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.flow.Flow

/** 모든 [Result.failure]는 `LoginFailure`다 — 사용자 메시지와 계측 `reason`을 함께 담는다. */
internal interface LoginRepository {

    val loginState: Flow<LoginState>

    suspend fun loginWithGoogle(idToken: String): Result<Unit>

    val isDevLoginAvailable: Boolean

    suspend fun devLogin(): Result<Unit>

    suspend fun logout()
}
