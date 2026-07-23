package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/** Manual dev sign-in (debug convenience only) — same contract as the Google path. */
internal class DevLoginUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    /** Always `false` in release (debug + `TEST_KEY` present). */
    val isAvailable: Boolean get() = repository.isDevLoginAvailable

    suspend operator fun invoke(): Result<Unit> = repository.devLogin()
}
