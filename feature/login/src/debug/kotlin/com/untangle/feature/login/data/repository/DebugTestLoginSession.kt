package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.auth.api.AuthTokens
import com.untangle.core.common.device.DEVICE_INFO
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.toAuthTokens
import com.untangle.feature.login.data.remote.service.DebugTestLoginRequestDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginService

internal const val AUTH_LOG_TAG = "UntangleAuth"

/** 실패는 `null`로 degrade하고 취소만 전파한다. [label]은 logcat에서 두 진입점을 가르는 용도뿐. */
internal suspend fun DebugTestLoginService.acquireTestSession(
    testKey: String,
    label: String,
): AuthTokens? = runCatchingCancellable {
    checkResponse(
        testLogin(
            DebugTestLoginRequestDto(
                testKey = testKey,
                deviceInfo = DEVICE_INFO,
            ),
        ),
    ).toAuthTokens()
}.fold(
    onSuccess = { tokens ->
        Log.i(AUTH_LOG_TAG, "$label: test-login session acquired")
        tokens
    },
    onFailure = { e ->
        // 메시지에 요청·응답 내용이 실릴 수 있어 타입만 남긴다.
        Log.w(AUTH_LOG_TAG, "$label: test-login failed (${e.javaClass.simpleName}) → login screen")
        null
    },
)
