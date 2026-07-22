package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * Manual dev sign-in seam — **debug convenience only**.
 *
 * The login screen offers a "개발 계정으로 로그인" entry point below the Google CTA when
 * [isAvailable] is true; tapping it asks for a session through [attempt]. This is the **manual**
 * twin of [StartupAutoLogin] and is deliberately **independent of the automatic bypass**
 * (`BuildConfig.AUTH_BYPASS`): the button itself is the opt-in, so a developer can keep the real
 * Google flow as the cold-start default and still drop into a dev session on demand.
 *
 * The binding is split by build type (same precedent as [StartupAutoLogin]):
 * - **release** — [isAvailable] is `false` and [attempt] returns `null`, so the entry point is never
 *   rendered and no dev code path exists in the artifact.
 * - **debug** — `DebugDevLogin`, which calls `POST auth/test-login` with `BuildConfig.TEST_KEY`
 *   (a debug-only field, see `build.gradle.kts`) and yields a **real** server-issued session.
 *
 * Like [StartupAutoLogin] this seam deliberately **returns** the tokens instead of storing them:
 * [SessionManager] stays the single point of token mutation (and the only thing that touches the
 * store / DataStore).
 */
internal interface DevLogin {

    /**
     * Whether this build can offer the dev entry point at all — the login screen renders its button
     * only when this is true. Always `false` in release.
     */
    val isAvailable: Boolean

    /** Attempts a session on demand. `null` = unavailable / failed (never throws). */
    suspend fun attempt(): TokenResponseDto?
}
