package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.feature.login.domain.usecase.DevLoginUseCase
import com.untangle.feature.login.domain.usecase.LoginWithGoogleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * MVI ViewModel for the login screen. On [LoginContract.Intent.SubmitIdToken] it exchanges the
 * idToken for a session; success flips the global auth state (the gate handles the swap — nothing
 * else needed here), failure surfaces the repository's user-facing message as a snackbar.
 *
 * [LoginContract.Intent.DevSignIn] (debug convenience) follows the exact same contract through
 * [DevLoginUseCase]. Its availability is a build fact, not an event, so it seeds the initial state.
 */
@HiltViewModel
internal class LoginViewModel @Inject constructor(
    private val loginWithGoogle: LoginWithGoogleUseCase,
    private val devLogin: DevLoginUseCase,
) : BaseViewModel<LoginContract.State, LoginContract.Intent, LoginContract.Event, LoginContract.SideEffect>(
    LoginContract.State(devLoginAvailable = devLogin.isAvailable),
) {

    override fun handleIntent(intent: LoginContract.Intent) {
        when (intent) {
            is LoginContract.Intent.SubmitIdToken -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    loginWithGoogle(intent.idToken)
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure {
                            setSideEffect(
                                LoginContract.SideEffect.ShowMessage(
                                    it.message ?: "로그인에 실패했어요",
                                ),
                            )
                        }
                }
            }

            LoginContract.Intent.DevSignIn -> {
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    devLogin()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onFailure {
                            setSideEffect(
                                LoginContract.SideEffect.ShowMessage(
                                    it.message ?: "개발 계정 로그인에 실패했어요",
                                ),
                            )
                        }
                }
            }

            is LoginContract.Intent.SignInFailed ->
                setSideEffect(
                    LoginContract.SideEffect.ShowMessage(
                        intent.message ?: "구글 로그인을 취소했어요",
                    ),
                )
        }
    }

    override fun reduce(
        state: LoginContract.State,
        event: LoginContract.Event,
    ): LoginContract.State = when (event) {
        LoginContract.Event.LoginStarted -> state.copy(isLoading = true)
        LoginContract.Event.LoginFinished -> state.copy(isLoading = false)
    }
}
