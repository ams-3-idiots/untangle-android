package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthTokens
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.feature.login.R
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
 * 커밋까지 `:core:auth` 안에서 끝난다. 나머지는 계측 발화와 예외를 사용자 문구로 옮기는 단일
 * 번역 지점이다.
 */
internal class LoginRepositoryImpl @Inject constructor(
    private val tokenManager: TokenManager,
    private val devSession: TestLogin,
    private val analytics: AnalyticsHelper,
    private val attributionTracker: AttributionTracker,
) : LoginRepository {

    override suspend fun startGuestSession(): Result<Unit> =
        tokenManager.ensureGuestSession().fold(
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

    override val isDevSessionAvailable: Boolean get() = devSession.isAvailable

    override suspend fun startDevSession(): Result<Unit> =
        runCatchingCancellable { devSession.attempt() }.fold(
            onSuccess = { tokens ->
                if (tokens == null) {
                    Result.failure(
                        LoginFailure(
                            LoginFailureReason.DEV_UNAVAILABLE,
                            uiText(R.string.login_error_dev_unavailable),
                        ),
                    )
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
            rawCode == 422 -> LoginFailure(
                LoginFailureReason.VALIDATION,
                uiText(R.string.login_error_validation),
            )

            // 같은 IP에서 계정 생성이 너무 잦다는 서버 신호 — isCommonErrorHandling()은
            // 401·404·5xx만 잡으므로 429는 여기서 걸러야 한다.
            rawCode == 429 -> LoginFailure(
                LoginFailureReason.RATE_LIMITED,
                uiText(R.string.login_error_rate_limited),
            )

            isCommonErrorHandling() -> LoginFailure(
                LoginFailureReason.SERVER,
                uiText(R.string.login_error_server),
            )

            else -> LoginFailure(
                LoginFailureReason.UNKNOWN,
                problemDetailOrNull() ?: uiText(R.string.login_error_generic),
            )
        }

        is IOException -> LoginFailure(
            LoginFailureReason.OFFLINE,
            uiText(R.string.login_error_offline),
        )

        else -> LoginFailure(LoginFailureReason.UNKNOWN, uiText(R.string.login_error_generic))
    }

    private fun HttpResponseException.problemDetailOrNull(): UiText.Raw? =
        cause?.message?.let { body ->
            runCatching { PROBLEM_JSON.decodeFromString<ProblemDto>(body).detail }.getOrNull()
        }?.takeIf { it.isNotBlank() }?.let { UiText.Raw(it) }

    private companion object {
        val PROBLEM_JSON = Json { ignoreUnknownKeys = true }
    }
}

private const val EVENT_LOGIN_COMPLETED = "login_completed"
private const val PARAM_METHOD = "method"
private const val METHOD_GUEST = "guest"

/** dev flavor 전용 seam이라 스토어 빌드에서는 이 값이 발화하지 않는다. */
private const val METHOD_DEV = "dev"
