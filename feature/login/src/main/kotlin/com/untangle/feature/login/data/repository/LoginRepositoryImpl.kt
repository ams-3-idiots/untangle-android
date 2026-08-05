package com.untangle.feature.login.data.repository

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.core.network.error.matchErrorTypeOrNull
import com.untangle.feature.login.data.remote.dto.ProblemDto
import com.untangle.feature.login.domain.model.LoginErrorType
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.domain.repository.LoginRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject

/**
 * The slice's **single error-translation point**: every failure becomes a [LoginFailure] carrying
 * both the user-facing Korean message and the analytics `reason` before it leaves the data layer —
 * transport DTOs/exceptions never leak past here.
 */
internal class LoginRepositoryImpl @Inject constructor(
    private val sessionManager: SessionManager,
) : LoginRepository {

    override val loginState: Flow<LoginState> get() = sessionManager.loginState

    override suspend fun loginWithGoogle(idToken: String): Result<Unit> =
        runCatchingCancellable { sessionManager.login(idToken) }.mapErrorToFailure()

    override val isDevLoginAvailable: Boolean get() = sessionManager.isDevLoginAvailable

    /**
     * The dev seam degrades to `false` instead of throwing → dev-facing message; anything that
     * *does* throw (e.g. an empty token response) goes through the same [toFailure] as login.
     */
    override suspend fun devLogin(): Result<Unit> =
        runCatchingCancellable { sessionManager.devLogin() }.fold(
            onSuccess = { acquired ->
                if (acquired) {
                    Result.success(Unit)
                } else {
                    Result.failure(
                        LoginFailure(LoginFailureReason.DEV_UNAVAILABLE, DEV_LOGIN_MESSAGE),
                    )
                }
            },
            onFailure = { Result.failure(it.toFailure()) },
        )

    override suspend fun logout() = sessionManager.logout()

    private fun Result<Unit>.mapErrorToFailure(): Result<Unit> = fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { Result.failure(it.toFailure()) },
    )

    // 3분기: HTTP/오프라인/기타. RFC7807 detail은 최후 폴백(영문일 수 있음) — 매핑된 한국어 카피 우선.
    private fun Throwable.toFailure(): LoginFailure = when (this) {
        is HttpResponseException -> when {
            matchErrorTypeOrNull<LoginErrorType>() == LoginErrorType.INVALID_ID_TOKEN ||
                rawCode == 401 -> LoginFailure(
                LoginFailureReason.INVALID_TOKEN,
                "구글 계정 확인에 실패했어요. 다시 시도해주세요.",
            )

            matchErrorTypeOrNull<LoginErrorType>() == LoginErrorType.VALIDATION ||
                rawCode == 422 -> LoginFailure(
                LoginFailureReason.VALIDATION,
                "로그인 요청이 올바르지 않아요. 다시 시도해주세요.",
            )

            isCommonErrorHandling() -> LoginFailure(
                LoginFailureReason.SERVER,
                "일시적인 서버 문제로 로그인하지 못했어요. 잠시 후 다시 시도해주세요.",
            )

            else -> LoginFailure(
                LoginFailureReason.UNKNOWN,
                problemDetailOrNull() ?: GENERIC_MESSAGE,
            )
        }

        is IOException -> LoginFailure(LoginFailureReason.OFFLINE, "네트워크 연결을 확인해주세요.")

        else -> LoginFailure(LoginFailureReason.UNKNOWN, GENERIC_MESSAGE)
    }

    /** Best-effort parse of the RFC7807 `detail` from the raw error body (`cause?.message`). */
    private fun HttpResponseException.problemDetailOrNull(): String? =
        cause?.message?.let { body ->
            runCatching { PROBLEM_JSON.decodeFromString<ProblemDto>(body).detail }.getOrNull()
        }?.takeIf { it.isNotBlank() }

    private companion object {
        const val GENERIC_MESSAGE = "로그인에 실패했어요. 잠시 후 다시 시도해주세요."
        const val DEV_LOGIN_MESSAGE = "개발 계정으로 로그인하지 못했어요. TEST_KEY와 서버 상태를 확인해주세요."
        val PROBLEM_JSON = Json { ignoreUnknownKeys = true }
    }
}
