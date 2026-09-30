package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthTokens
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.feature.login.data.remote.dto.ProblemDto
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.repository.LoginRepository
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject

/**
 * 토큰을 만지는 유일한 줄은 개발 계정 경로의 [TokenManager.persist] 호출이다 — 게스트 발급은
 * 커밋까지 `:core:auth` 안에서 끝난다. 나머지는 계측 발화와 예외를 [LoginFailure]로 옮기는 단일
 * 번역 지점이다.
 */
internal class LoginRepositoryImpl @Inject constructor(
    private val tokenManager: TokenManager,
    private val devSession: TestLogin,
    private val analytics: AnalyticsHelper,
    private val attributionTracker: AttributionTracker,
    private val sampleTaskSeeder: SampleTaskSeeder,
    private val crashReporter: CrashReporter,
) : LoginRepository {

    /**
     * 시드는 발급 **전**이다 — 토큰이 저장되는 순간 루트가 홈을 그리므로, 뒤에 넣으면 빈 홈이 먼저 보여
     * 채팅이 자동으로 열린다. 시드 실패는 발급을 막지 않는다.
     */
    override suspend fun startGuestSession(): Result<Unit> {
        runCatchingCancellable { sampleTaskSeeder.seed() }
            .onFailure { crashReporter.recordException(it) }
        return tokenManager.ensureGuestSession().fold(
            onSuccess = { issued ->
                // 저장된 세션이 있어 호출되지 않은 경우(false)까지 찍으면 로그인 수가 부풀려진다.
                if (issued) {
                    analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_GUEST))
                    attributionTracker.trackSignUp(METHOD_GUEST)
                }
                Result.success(Unit)
            },
            onFailure = { Result.failure(it.toFailure()) },
        )
    }

    override val isDevSessionAvailable: Boolean get() = devSession.isAvailable

    override suspend fun startDevSession(): Result<Unit> =
        runCatchingCancellable { devSession.attempt() }.fold(
            onSuccess = { tokens ->
                if (tokens == null) {
                    Result.failure(LoginFailure(LoginFailureReason.DEV_UNAVAILABLE))
                } else {
                    runCatchingCancellable { commit(tokens) }.fold(
                        onSuccess = { Result.success(Unit) },
                        onFailure = { Result.failure(it.toFailure()) },
                    )
                }
            },
            onFailure = { Result.failure(it.toFailure()) },
        )

    /**
     * 계측은 커밋 **뒤**에 — [TokenManager.persist]가 계측 신원을 먼저 세우므로 이 이벤트부터
     * user id가 붙는다. 401 갱신은 이 함수를 지나지 않아 로그인 수가 부풀지 않는다.
     */
    private suspend fun commit(tokens: AuthTokens) {
        tokenManager.persist(tokens)
        analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_DEV))
    }

    private fun Throwable.toFailure(): LoginFailure = when (this) {
        is HttpResponseException -> when {
            rawCode == 422 -> LoginFailure(LoginFailureReason.VALIDATION)

            // 같은 IP에서 계정 생성이 너무 잦다는 서버 신호 — isCommonErrorHandling()은
            // 401·404·5xx만 잡으므로 429는 여기서 걸러야 한다.
            rawCode == 429 -> LoginFailure(LoginFailureReason.RATE_LIMITED)

            isCommonErrorHandling() -> LoginFailure(LoginFailureReason.SERVER)

            else -> LoginFailure(LoginFailureReason.UNKNOWN, problemDetailOrNull())
        }

        is IOException -> LoginFailure(LoginFailureReason.OFFLINE)

        else -> LoginFailure(LoginFailureReason.UNKNOWN)
    }

    private fun HttpResponseException.problemDetailOrNull(): String? =
        cause?.message?.let { body ->
            runCatching { PROBLEM_JSON.decodeFromString<ProblemDto>(body).detail }.getOrNull()
        }?.takeIf { it.isNotBlank() }

    private companion object {
        val PROBLEM_JSON = Json { ignoreUnknownKeys = true }
    }
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"
private const val METHOD_GUEST = "guest"

/** dev flavor 전용 seam이라 스토어 빌드에서는 이 값이 발화하지 않는다. */
private const val METHOD_DEV = "dev"
