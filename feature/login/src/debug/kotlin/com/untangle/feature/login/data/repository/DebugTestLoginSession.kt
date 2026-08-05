package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import com.untangle.feature.login.data.remote.service.DebugTestLoginRequestDto

internal const val AUTH_LOG_TAG = "UntangleAuth"

/**
 * Shared body of [DebugStartupAutoLogin] and [DebugDevLogin]. Failures degrade to `null` (logged);
 * only cancellation propagates. [label] only distinguishes the two entry points in logcat.
 */
internal suspend fun DebugTestLoginApi.acquireTestSession(
    testKey: String,
    label: String,
): TokenResponseDto? = runCatchingCancellable {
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
