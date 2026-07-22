package com.untangle.feature.login.domain.repository

import com.untangle.feature.login.domain.model.LoginState
import kotlinx.coroutines.flow.Flow

/**
 * The auth slice's domain contract. The implementation ([data/repository]) owns all token
 * lifecycle (login → persist, logout → clear, forced-logout on refresh failure) and confines
 * DTO/transport concerns; UseCases depend only on this interface.
 */
internal interface LoginRepository {

    /** The gate signal: Loading → Authenticated/Unauthenticated, flipping on login/logout. */
    val loginState: Flow<LoginState>

    /**
     * Exchanges a Google idToken for a session at the backend and persists it.
     * Returns [Result.failure] carrying a **user-facing Korean message** (the single
     * error-translation point) — the ViewModel reads `exceptionOrNull()?.message`.
     */
    suspend fun loginWithGoogle(idToken: String): Result<Unit>

    /**
     * Whether this build offers the manual **dev sign-in** shortcut (debug convenience only).
     * Always `false` in release — the login screen renders its dev entry point only when true.
     */
    val isDevLoginAvailable: Boolean

    /**
     * Debug-only dev sign-in: obtains a real session without the Google flow and persists it.
     * Same contract as [loginWithGoogle] — [Result.failure] carries a **user-facing Korean message**.
     */
    suspend fun devLogin(): Result<Unit>

    /** Best-effort remote revocation, then always clears the local session (→ back to login). */
    suspend fun logout()
}
