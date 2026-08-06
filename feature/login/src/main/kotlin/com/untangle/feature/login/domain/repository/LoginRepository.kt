package com.untangle.feature.login.domain.repository

import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.flow.Flow

/** 모든 [Result.failure]는 `LoginFailure`다 — 사용자 문구와 계측 `reason`을 함께 싣는다. */
internal interface LoginRepository {

    val loginState: Flow<LoginState>

    suspend fun loginWithGoogle(idToken: String): Result<Unit>

    /** Always `false` in release. */
    val isDevLoginAvailable: Boolean

    suspend fun devLogin(): Result<Unit>

    /** 원격 revoke는 best-effort고 로컬 세션은 어떤 경우에도 지운다. */
    suspend fun logout()
}
