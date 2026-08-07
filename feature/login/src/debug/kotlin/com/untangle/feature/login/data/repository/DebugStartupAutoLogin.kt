package com.untangle.feature.login.data.repository

import android.util.Log
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.api.AuthTokens
import com.untangle.core.auth.api.StartupAuthBootstrap
import com.untangle.feature.login.BuildConfig
import com.untangle.feature.login.data.remote.service.DebugTestLoginService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 게이트 상태를 위조하지 않고 `TEST_KEY`로 **실 서버 세션**을 받는다 — 그래야 chat AI·신고·401
 * rotation이 프로덕션과 똑같이 동작한다. `AUTH_BYPASS`가 꺼져 있으면 즉시 `null`이라 실 Google
 * 플로우를 코드 수정 없이 테스트할 수 있다.
 */
@Singleton
internal class DebugStartupAutoLogin @Inject constructor(
    private val service: DebugTestLoginService,
    private val analytics: AnalyticsHelper,
) : StartupAuthBootstrap {

    override suspend fun attempt(): AuthTokens? {
        if (!BuildConfig.AUTH_BYPASS) return null

        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(AUTH_LOG_TAG, "auth bypass on but TEST_KEY is empty — set it in local.properties")
            return null
        }

        return service.acquireTestSession(testKey, label = "auth bypass")?.also {
            // 형제 경로와 달리 커밋 **직전**에 찍는다 — 커밋은 이 반환값을 받은 core:auth가 하고,
            // 이 seam은 debug 전용이라 release 지표에는 나타날 수 없다.
            analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_AUTO))
        }
    }
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"

/** 콜드스타트 자동 우회 — 사용자 행위가 아니다. */
private const val METHOD_AUTO = "auto"
