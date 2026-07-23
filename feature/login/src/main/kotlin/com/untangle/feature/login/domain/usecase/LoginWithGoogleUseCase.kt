package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/** Exchanges a Google idToken for a backend session. */
internal class LoginWithGoogleUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    suspend operator fun invoke(idToken: String): Result<Unit> = repository.loginWithGoogle(idToken)
}
