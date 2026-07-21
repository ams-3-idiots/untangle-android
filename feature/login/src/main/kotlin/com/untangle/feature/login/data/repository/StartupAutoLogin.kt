package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * Cold-start auto-login seam — **debug convenience only**.
 *
 * [SessionManager] consults this once per process when the persisted session is empty, *before*
 * flipping the gate to the login screen. Returning a token response means "a session was obtained
 * without the user signing in"; returning `null` means "carry on to the normal login screen".
 *
 * The binding is split by build type (core:analytics `@Binds` precedent):
 * - **release** — always `null`. The real Google sign-in is the only way in.
 * - **debug** — `DebugStartupAutoLogin`, which calls `POST auth/test-login` with `BuildConfig.TEST_KEY`
 *   when `BuildConfig.AUTH_BYPASS` is on (both fields are debug-only, see `build.gradle.kts`).
 *
 * The seam deliberately **returns** the tokens instead of storing them: [SessionManager] stays the
 * single point of token mutation (and the only thing that touches the store / DataStore).
 */
internal fun interface StartupAutoLogin {

    /** Attempts a session without user interaction. `null` = not available / not enabled / failed. */
    suspend fun attempt(): TokenResponseDto?
}
