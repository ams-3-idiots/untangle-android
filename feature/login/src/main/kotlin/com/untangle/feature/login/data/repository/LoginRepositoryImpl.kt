package com.untangle.feature.login.data.repository

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.TokenManager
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
 * 토큰을 만지지 않는다 — 발급도 커밋도 `:core:auth` 안에서 끝난다. 여기 남는 것은 계측 발화와
 * 예외를 사용자 문구로 옮기는 단일 번역 지점이다.
 */
internal class LoginRepositoryImpl @Inject constructor(
    private val tokenManager: TokenManager,
    private val analytics: AnalyticsHelper,
) : LoginRepository {

    override suspend fun startGuestSession(): Result<Unit> =
        tokenManager.ensureGuestSession().fold(
            onSuccess = { issued ->
                // 저장된 세션이 있어 호출되지 않은 경우(false)까지 찍으면 로그인 수가 부풀려진다.
                if (issued) {
                    analytics.logEvent(EVENT_LOGIN_COMPLETED, mapOf(PARAM_METHOD to METHOD_GUEST))
                }
                Result.success(Unit)
            },
            onFailure = { Result.failure(it.toFailure()) },
        )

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
