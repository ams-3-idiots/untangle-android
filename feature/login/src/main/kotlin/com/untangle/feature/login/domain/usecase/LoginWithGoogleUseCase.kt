package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/**
 * Exchanges a Google idToken (obtained via Credential Manager) for a backend session.
 * On failure the returned [Result] carries a user-facing Korean message
 * (translated once in the repository).
 */
internal class LoginWithGoogleUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    suspend operator fun invoke(idToken: String): Result<Unit> = repository.loginWithGoogle(idToken)
}
