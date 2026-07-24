package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug [StartupAutoLogin]: trades `TEST_KEY` for a **real** server-issued session — the reason
 * for test-login over faking a gate state: chat AI·report·401 rotation all behave as in
 * production. Gated by `BuildConfig.AUTH_BYPASS`(gitignored local.properties); flag off = `null`
 * 즉시 반환이라 실 Google 플로우가 코드 수정 없이 테스트된다. Never throws — degrades to `null`.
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
