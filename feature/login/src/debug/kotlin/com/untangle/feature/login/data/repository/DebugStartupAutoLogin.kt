package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug [StartupAutoLogin]: trades `BuildConfig.TEST_KEY` for a real session via
 * `POST auth/test-login`, so a debug build opens straight into the app.
 *
 * Because the session is **real** (server-issued access/refresh tokens), authenticated features
 * keep working — chat AI, report, and the 401 → refresh rotation path all behave as in production.
 * That is the reason for using test-login rather than faking an authenticated gate state.
 *
 * Gated by `BuildConfig.AUTH_BYPASS` (`AUTH_BYPASS=true` in the gitignored root local.properties);
 * with the flag off this returns `null` immediately and debug behaves exactly like release, so the
 * real Google sign-in flow stays testable without touching code.
 *
 * Never throws: any failure (offline, server down, bad/missing key) degrades to `null` → the normal
 * login screen. Failures are logged, not silently swallowed. The request itself lives in the shared
 * [acquireTestSession] helper, which the manual [DebugDevLogin] entry point reuses.
 */
@Singleton
internal class DebugStartupAutoLogin @Inject constructor(
    private val api: DebugTestLoginApi,
) : StartupAutoLogin {

    override suspend fun attempt(): TokenResponseDto? {
        if (!BuildConfig.AUTH_BYPASS) return null

        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "auth bypass on but TEST_KEY is empty — set it in local.properties")
            return null
        }

        return api.acquireTestSession(testKey, label = "auth bypass")
    }
}
