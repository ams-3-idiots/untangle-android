package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * Cold-start auto-login seam — **debug convenience only**. [SessionManager] consults it once per
 * process when the persisted session is empty, *before* flipping the gate to the login screen.
 * It **returns** the tokens instead of storing them: [SessionManager] stays the single point of
 * token mutation. Build-type split binding(release=null) — 정본: feature/login/CLAUDE.md.
 */
internal fun interface StartupAutoLogin {

    /** `null` = not available / not enabled / failed → the normal login screen. */
    suspend fun attempt(): TokenResponseDto?
}
