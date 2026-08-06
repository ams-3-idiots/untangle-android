package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.usecase.DevLoginUseCase
import com.untangle.feature.login.domain.usecase.LoginWithGoogleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 성공에 별도 처리가 없는 이유 — 전역 인증 상태가 뒤집히면 게이트가 화면을 교체한다. */
@HiltViewModel
internal class LoginViewModel @Inject constructor(
    private val loginWithGoogle: LoginWithGoogleUseCase,
    private val devLogin: DevLoginUseCase,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<LoginContract.State, LoginContract.Intent, LoginContract.Event, LoginContract.SideEffect>(
    LoginContract.State(devLoginAvailable = devLogin.isAvailable),
) {

    override fun handleIntent(intent: LoginContract.Intent) {
        when (intent) {
            is LoginContract.Intent.SubmitCredential -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    loginWithGoogle(intent.credential)
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure { reportFailure(it.reason(), it.message ?: "로그인에 실패했어요") }
                }
            }

            LoginContract.Intent.DevSignIn -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    devLogin()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure {
                            reportFailure(it.reason(), it.message ?: "개발 계정 로그인에 실패했어요")
                        }
                }
            }

            is LoginContract.Intent.SignInFailed ->
                reportFailure(intent.reason, intent.message ?: "구글 로그인을 취소했어요")
        }
    }

    private fun reportFailure(reason: LoginFailureReason, message: String) {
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

private fun Throwable.reason(): LoginFailureReason =
    (this as? LoginFailure)?.reason ?: LoginFailureReason.UNKNOWN

private const val EVENT_LOGIN_FAILED = "login_failed"
private const val PARAM_REASON = "reason"
