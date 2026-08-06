package com.untangle.feature.login.data.repository

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.core.network.error.matchErrorTypeOrNull
import com.untangle.feature.login.R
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

internal class LoginRepositoryImpl @Inject constructor(
    private val sessionManager: SessionManager,
) : LoginRepository {

    override val loginState: Flow<LoginState> get() = sessionManager.loginState

    override suspend fun loginWithGoogle(idToken: String): Result<Unit> =
        runCatchingCancellable { sessionManager.login(idToken) }.mapErrorToFailure()

    override val isDevLoginAvailable: Boolean get() = sessionManager.isDevLoginAvailable

    override suspend fun devLogin(): Result<Unit> =
        runCatchingCancellable { sessionManager.devLogin() }.fold(
            onSuccess = { acquired ->
                if (acquired) {
                    Result.success(Unit)
                } else {
                    Result.failure(
                        LoginFailure(
                            LoginFailureReason.DEV_UNAVAILABLE,
                            uiText(R.string.login_error_dev_unavailable),
                        ),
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

    private fun Throwable.toFailure(): LoginFailure = when (this) {
        is HttpResponseException -> when {
            matchErrorTypeOrNull<LoginErrorType>() == LoginErrorType.INVALID_ID_TOKEN ||
                rawCode == 401 -> LoginFailure(
                LoginFailureReason.INVALID_TOKEN,
                uiText(R.string.login_error_invalid_token),
            )

            matchErrorTypeOrNull<LoginErrorType>() == LoginErrorType.VALIDATION ||
                rawCode == 422 -> LoginFailure(
                LoginFailureReason.VALIDATION,
                uiText(R.string.login_error_validation),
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
