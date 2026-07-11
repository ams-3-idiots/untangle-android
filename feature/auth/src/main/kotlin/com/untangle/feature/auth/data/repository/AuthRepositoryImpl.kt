package com.untangle.feature.auth.data.repository

import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.core.network.error.matchErrorTypeOrNull
import com.untangle.feature.auth.data.remote.dto.ProblemDto
import com.untangle.feature.auth.domain.model.AuthErrorType
import com.untangle.feature.auth.domain.model.AuthState
import com.untangle.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject

/**
 * [AuthRepository] over [SessionManager] (which owns all token lifecycle). This class is the
 * slice's **single error-translation point**: the `runCatching` around login maps every failure
 * to a user-facing Korean message before it leaves the data layer. Transport DTOs / exceptions
 * never leak past here.
 */
internal class AuthRepositoryImpl @Inject constructor(
    private val sessionManager: SessionManager,
) : AuthRepository {

    override val authState: Flow<AuthState> get() = sessionManager.authState

    override suspend fun loginWithGoogle(idToken: String): Result<Unit> =
        runCatching { sessionManager.login(idToken) }.mapErrorToUserMessage()

    override suspend fun logout() = sessionManager.logout()

    /**
     * Collapses any login failure into a [Result.failure] whose message is user-facing Korean
     * (the ViewModel reads `exceptionOrNull()?.message`). Success passes through untouched.
     */
    private fun Result<Unit>.mapErrorToUserMessage(): Result<Unit> = fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { Result.failure(Throwable(it.toUserMessage())) },
    )

    /**
     * The three failure families (TEA-250): [HttpResponseException] (server said no — classify by
     * feature error key / rawCode), [IOException] (offline/transport), else generic. RFC7807
     * `detail` is only used as a last-resort fallback (it may be English), so mapped Korean copy
     * wins for the known cases.
     */
    private fun Throwable.toUserMessage(): String = when (this) {
        is HttpResponseException -> when {
            matchErrorTypeOrNull<AuthErrorType>() == AuthErrorType.INVALID_ID_TOKEN ||
                rawCode == 401 -> "구글 계정 확인에 실패했어요. 다시 시도해주세요."

            matchErrorTypeOrNull<AuthErrorType>() == AuthErrorType.VALIDATION ||
                rawCode == 422 -> "로그인 요청이 올바르지 않아요. 다시 시도해주세요."

            isCommonErrorHandling() -> "일시적인 서버 문제로 로그인하지 못했어요. 잠시 후 다시 시도해주세요."

            else -> problemDetailOrNull() ?: GENERIC_MESSAGE
        }

        is IOException -> "네트워크 연결을 확인해주세요."

        else -> GENERIC_MESSAGE
    }

    /** Best-effort parse of the RFC7807 `detail` from the raw error body (`cause?.message`). */
    private fun HttpResponseException.problemDetailOrNull(): String? =
        cause?.message?.let { body ->
            runCatching { PROBLEM_JSON.decodeFromString<ProblemDto>(body).detail }.getOrNull()
        }?.takeIf { it.isNotBlank() }

    private companion object {
        const val GENERIC_MESSAGE = "로그인에 실패했어요. 잠시 후 다시 시도해주세요."
        val PROBLEM_JSON = Json { ignoreUnknownKeys = true }
    }
}
