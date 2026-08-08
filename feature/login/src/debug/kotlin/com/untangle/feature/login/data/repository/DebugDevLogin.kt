package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.auth.AuthTokens
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.service.DebugTestLoginService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 가용성은 **테스트 키 존재**만 본다 — 키를 넣어 둔 개발 기기에서만 버튼이 보인다.
 */
@Singleton
internal class DebugDevLogin @Inject constructor(
    private val service: DebugTestLoginService,
) : DevLogin {

    override val isAvailable: Boolean get() = BuildConfig.TEST_KEY.isNotBlank()

    override suspend fun attempt(): AuthTokens? {
        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "dev login: TEST_KEY is empty — set it in local.properties")
            return null
        }
        return service.acquireTestSession(testKey, label = "dev login")
    }
}
