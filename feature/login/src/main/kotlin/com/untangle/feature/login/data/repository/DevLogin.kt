package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * Manual dev sign-in seam ("개발 계정으로 로그인" 버튼) — **debug convenience only**. The manual
 * twin of [StartupAutoLogin], deliberately **independent of the automatic bypass**
 * (`BuildConfig.AUTH_BYPASS`): the button itself is the opt-in, so the real Google flow can stay
 * the cold-start default. It **returns** the tokens instead of storing them — [SessionManager]
 * stays the single point of token mutation. Build-type split binding — 정본: feature/login/CLAUDE.md.
 */
internal interface DevLogin {

    /** The login screen renders the dev button only when true. Always `false` in release. */
    val isAvailable: Boolean

    /** `null` = unavailable / failed (never throws). */
    suspend fun attempt(): TokenResponseDto?
}
