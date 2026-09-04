package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.login.R
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.usecase.LoginWithGoogleUseCase
import com.untangle.feature.login.domain.usecase.StartGuestSessionUseCase
import com.untangle.feature.login.domain.usecase.TestLoginUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class LoginViewModel @Inject constructor(
    private val loginWithGoogle: LoginWithGoogleUseCase,
    private val testLogin: TestLoginUseCase,
    private val startGuestSession: StartGuestSessionUseCase,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<LoginContract.State, LoginContract.Intent, LoginContract.Event, LoginContract.SideEffect>(
    LoginContract.State(testLoginAvailable = testLogin.isAvailable),
) {

    override fun handleIntent(intent: LoginContract.Intent) {
        when (intent) {
            is LoginContract.Intent.SubmitCredential -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    loginWithGoogle(intent.credential)
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure { reportFailure(it) }
                }
            }

            LoginContract.Intent.TestSignIn -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    testLogin()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure { reportFailure(it) }
                }
            }

            LoginContract.Intent.StartAsGuest -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    startGuestSession()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure { reportFailure(it) }
                }
            }

            is LoginContract.Intent.SignInFailed ->
                reportFailure(intent.reason, intent.message ?: uiText(R.string.login_error_google_cancelled))
        }
    }

    private fun reportFailure(error: Throwable) {
        val failure = error as? LoginFailure
        reportFailure(
            reason = failure?.reason ?: LoginFailureReason.UNKNOWN,
            message = failure?.userMessage ?: uiText(R.string.login_error_generic),
        )
    }

    private fun reportFailure(reason: LoginFailureReason, message: UiText) {
        analytics.logEvent(EVENT_LOGIN_FAILED, mapOf(PARAM_REASON to reason.wire))
        setSideEffect(LoginContract.SideEffect.ShowMessage(message))
    }

    override fun reduce(
        state: LoginContract.State,
        event: LoginContract.Event,
    ): LoginContract.State = when (event) {
        LoginContract.Event.LoginStarted -> state.copy(isLoading = true)
        LoginContract.Event.LoginFinished -> state.copy(isLoading = false)
    }
}

private const val EVENT_LOGIN_FAILED = "login_failed"
private const val PARAM_REASON = "reason"
