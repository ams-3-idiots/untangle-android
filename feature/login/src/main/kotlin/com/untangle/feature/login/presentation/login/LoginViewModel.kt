package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.login.R
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.usecase.DevLoginUseCase
import com.untangle.feature.login.domain.usecase.LoginWithGoogleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Login MVI ViewModel. Success flips the global auth state (the gate swaps — nothing else needed
 * here); failure surfaces the repository's user-facing message as a snackbar. Dev availability is
 * a build fact, not an event, so it seeds the initial state.
 */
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
                        .onFailure { reportFailure(it) }
                }
            }

            LoginContract.Intent.DevSignIn -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    devLogin()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure { reportFailure(it) }
                }
            }

            is LoginContract.Intent.SignInFailed ->
                reportFailure(intent.reason, intent.message ?: uiText(R.string.login_error_google_cancelled))
        }
    }

    /**
     * 데이터 레이어가 붙인 분류·문구만 신뢰한다 — repository가 모든 실패를 [LoginFailure]로 번역하므로
     * 일반 문구로 떨어지는 경로는 현재 없고, 그 계약이 깨졌을 때의 방어값이다.
     */
    private fun reportFailure(error: Throwable) {
        val failure = error as? LoginFailure
        reportFailure(
            reason = failure?.reason ?: LoginFailureReason.UNKNOWN,
            message = failure?.userMessage ?: uiText(R.string.login_error_generic),
        )
    }

    /** 실패의 단일 처리 지점 — 계측과 사용자 안내가 한쪽만 빠질 수 없게 함께 나간다. */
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
