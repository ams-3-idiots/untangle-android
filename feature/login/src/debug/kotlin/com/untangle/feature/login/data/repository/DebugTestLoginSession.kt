package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import com.untangle.feature.login.data.remote.service.DebugTestLoginRequestDto

/** Log tag shared by the debug sign-in shortcuts. */
internal const val AUTH_LOG_TAG = "UntangleAuth"

/**
 * Shared body of the two debug sign-in shortcuts — [DebugStartupAutoLogin] (automatic cold-start
 * bypass) and [DebugDevLogin] (manual "개발 계정으로 로그인" button). Trades `TEST_KEY` for a **real**
 * server-issued session via `POST auth/test-login`, so authenticated features (chat AI, report, the
 * 401 → refresh rotation path) behave exactly as in production.
 *
 * Never throws: any failure (offline, server down, bad/missing key) degrades to `null` so the caller
 * can fall back to the normal login screen. Failures are logged, not silently swallowed.
 * [label] only distinguishes the two entry points in logcat.
 */
internal suspend fun DebugTestLoginApi.acquireTestSession(
    testKey: String,
    label: String,
): TokenResponseDto? = runCatching {
    checkResponse(
        testLogin(
            DebugTestLoginRequestDto(
                testKey = testKey,
                deviceInfo = "Android ${android.os.Build.VERSION.RELEASE} / ${android.os.Build.MODEL}",
            ),
        ),
    )
}.fold(
    onSuccess = { dto ->
        Log.i(AUTH_LOG_TAG, "$label: test-login session acquired")
        dto
    },
    onFailure = { e ->
        // Message may carry request/response detail — log the type only.
        Log.w(AUTH_LOG_TAG, "$label: test-login failed (${e.javaClass.simpleName}) → login screen")
        null
    },
)
