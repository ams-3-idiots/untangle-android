package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/**
 * Manual dev sign-in (**debug convenience only**): obtains a real session without going through the
 * Google flow. [isAvailable] tells the login screen whether to offer the entry point at all — it is
 * always `false` in release, where no dev code path exists.
 *
 * On failure the returned [Result] carries a user-facing Korean message (translated once in the
 * repository), surfaced as a snackbar exactly like the Google path.
 */
internal class DevLoginUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    /** Whether this build has the dev shortcut wired (debug + `TEST_KEY` present). */
    val isAvailable: Boolean get() = repository.isDevLoginAvailable

    suspend operator fun invoke(): Result<Unit> = repository.devLogin()
}
