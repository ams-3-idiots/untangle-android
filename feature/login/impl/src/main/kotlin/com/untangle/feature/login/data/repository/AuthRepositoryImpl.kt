package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthTokens
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.login.domain.repository.AuthRepository
import com.untangle.feature.login.domain.usecase.SeedSampleTasksUseCase
import javax.inject.Inject

/**
 * 토큰을 만지는 유일한 줄은 개발 계정 경로의 [TokenManager.persist] 호출이다 — 게스트 발급은
 * 커밋까지 `:core:auth` 안에서 끝난다.
 */
internal class AuthRepositoryImpl @Inject constructor(
    private val tokenManager: TokenManager,
    private val devSession: TestLogin,
    private val analytics: AnalyticsHelper,
    private val attributionTracker: AttributionTracker,
    private val seedSampleTasks: SeedSampleTasksUseCase,
    private val crashReporter: CrashReporter,
) : AuthRepository {

    override suspend fun startGuestSession() {
        val issued = tokenManager.ensureGuestSession {
            runCatchingCancellable { seedSampleTasks() }.onFailure(crashReporter::recordException)
        }.getOrThrow()
        // 저장된 세션이 있어 호출되지 않은 경우(false)까지 찍으면 로그인 수가 부풀려진다.
        if (issued) {
            analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_GUEST))
            attributionTracker.trackSignUp(METHOD_GUEST)
        }
    }

    override val isDevSessionAvailable: Boolean get() = devSession.isAvailable

    override suspend fun startDevSession(): Boolean {
        val tokens = devSession.attempt() ?: return false
        commit(tokens)
        return true
    }

    /**
     * 계측은 커밋 **뒤**에 — [TokenManager.persist]가 계측 신원을 먼저 세우므로 이 이벤트부터
     * user id가 붙는다. 401 갱신은 이 함수를 지나지 않아 로그인 수가 부풀지 않는다.
     */
    private suspend fun commit(tokens: AuthTokens) {
        tokenManager.persist(tokens)
        analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_DEV))
    }
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"
private const val METHOD_GUEST = "guest"

/** dev flavor 전용 seam이라 스토어 빌드에서는 이 값이 발화하지 않는다. */
private const val METHOD_DEV = "dev"
