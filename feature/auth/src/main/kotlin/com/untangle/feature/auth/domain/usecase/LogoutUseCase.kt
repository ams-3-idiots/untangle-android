package com.untangle.feature.auth.domain.usecase

import com.untangle.feature.auth.domain.repository.AuthRepository
import javax.inject.Inject

/**
 * Clears the session (best-effort remote revoke + always clears local) → the gate returns to login.
 *
 * The capability is fully wired; the manual-logout UI is intentionally NOT hooked into
 * feature:todo yet (that module is under concurrent redesign — its settings menu predates this).
 * The forced-logout path (refresh reuse/failure) does not go through here — the session manager
 * clears directly. So this UseCase may currently be unreferenced by UI.
 */
internal class LogoutUseCase @Inject constructor(
    private val repository: AuthRepository,
) {
    suspend operator fun invoke() = repository.logout()
}
