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

    /** 실패의 단일 처리 지점 — 계측과 사용자 안내가 한쪽만 빠질 수 없게 함께 나간다. */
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

/** 데이터 레이어가 붙인 분류만 신뢰한다 — 그 밖의 예외에는 분류가 존재하지 않는다. */
private fun Throwable.reason(): LoginFailureReason =
    (this as? LoginFailure)?.reason ?: LoginFailureReason.UNKNOWN

private const val EVENT_LOGIN_FAILED = "login_failed"
private const val PARAM_REASON = "reason"
