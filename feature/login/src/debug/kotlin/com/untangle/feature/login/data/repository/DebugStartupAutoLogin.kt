package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 게이트 상태를 위조하지 않고 `TEST_KEY`로 **실 서버 세션**을 받는다 — 그래야 chat AI·신고·401
 * rotation이 프로덕션과 똑같이 동작한다. `AUTH_BYPASS`가 꺼져 있으면 즉시 `null`이라 실 Google
 * 플로우를 코드 수정 없이 테스트할 수 있다.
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
