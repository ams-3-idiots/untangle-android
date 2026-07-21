package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.network.checkResponse
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import com.untangle.feature.login.data.remote.service.DebugTestLoginRequestDto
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
 * login screen. Failures are logged, not silently swallowed.
 */
@Singleton
internal class DebugStartupAutoLogin @Inject constructor(
    private val api: DebugTestLoginApi,
) : StartupAutoLogin {

    override suspend fun attempt(): TokenResponseDto? {
        if (!BuildConfig.AUTH_BYPASS) return null

        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(TAG, "auth bypass on but TEST_KEY is empty — set it in local.properties")
            return null
        }

        return runCatching {
            checkResponse(
                api.testLogin(
                    DebugTestLoginRequestDto(
                        testKey = testKey,
                        deviceInfo = "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}",
                    ),
                ),
            )
        }.fold(
            onSuccess = { dto ->
                Log.i(TAG, "auth bypass: test-login session acquired")
                dto
            },
            onFailure = { e ->
                // Message may carry request/response detail — log the type only.
                Log.w(TAG, "auth bypass: test-login failed (${e.javaClass.simpleName}) → login screen")
                null
            },
        )
    }

    private companion object {
        const val TAG = "UntangleAuth"
    }
}
