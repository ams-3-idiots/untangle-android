package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 가용성은 **테스트 키만** 본다 — `BuildConfig.AUTH_BYPASS`는 의도적으로 보지 않는다: 버튼 자체가
 * opt-in이라 자동 콜드스타트 우회는 꺼둔 채로 dev 진입점만 한 탭 거리에 둘 수 있다.
 */
@Singleton
internal class DebugDevLogin @Inject constructor(
    private val api: DebugTestLoginApi,
) : DevLogin {

    override val isAvailable: Boolean get() = BuildConfig.TEST_KEY.isNotBlank()

    override suspend fun attempt(): TokenResponseDto? {
        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "dev login: TEST_KEY is empty — set it in local.properties")
            return null
        }
        return api.acquireTestSession(testKey, label = "dev login")
    }
}
