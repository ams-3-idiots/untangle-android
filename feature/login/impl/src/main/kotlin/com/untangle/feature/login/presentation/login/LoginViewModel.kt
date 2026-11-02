package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.feature.login.R
import com.untangle.feature.login.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
internal class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<LoginContract.State, LoginContract.Intent, LoginContract.Event, LoginContract.SideEffect>(
    LoginContract.State(devSessionAvailable = authRepository.isDevSessionAvailable),
) {

    private var lastViewedPage: Int? = null

    override fun handleIntent(intent: LoginContract.Intent) {
        when (intent) {
            LoginContract.Intent.NextTapped ->
                if (!currentState.isLoading && !currentState.isLastPage) {
                    dispatch(LoginContract.Event.PageChanged(currentState.page + 1))
                }

            // 장 정착 계측은 이 한 곳에서만 보낸다 — NextTapped도 정착 후 여기로 돌아온다.
            // 직전에 보낸 장과 같으면 건너뛴다: 제자리로 되돌아온 스와이프나 화면 재생성도 정착으로 보고된다.
            is LoginContract.Intent.PageSettled -> if (!currentState.isLoading) {
                val page = intent.page.coerceIn(0, LoginContract.LAST_PAGE)
                dispatch(LoginContract.Event.PageChanged(page))
                if (page != lastViewedPage) {
                    lastViewedPage = page
                    analytics.logEvent("intro_page_viewed", mapOf("page" to (page + 1).toString()))
                }
            }

            LoginContract.Intent.TermsTapped ->
                analytics.logEvent("login_link_tapped", mapOf("which" to "terms"))

            LoginContract.Intent.PrivacyTapped ->
                analytics.logEvent("login_link_tapped", mapOf("which" to "privacy"))

            LoginContract.Intent.StartAsGuest -> {
                if (currentState.isLoading) return
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    val result = runCatchingCancellable { authRepository.startGuestSession() }
                    dispatch(LoginContract.Event.LoginFinished)
                    result.fold(
                        onSuccess = { setSideEffect(LoginContract.SideEffect.LoginCompleted) },
                        onFailure = { reportFailure(it.toReason()) },
                    )
                }
            }

            LoginContract.Intent.StartAsDev -> {
                if (currentState.isLoading) return
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    val result = runCatchingCancellable { authRepository.startDevSession() }
                    dispatch(LoginContract.Event.LoginFinished)
                    result.fold(
                        onSuccess = { started ->
                            if (started) setSideEffect(LoginContract.SideEffect.LoginCompleted)
                            else reportFailure(LoginFailureReason.DEV_UNAVAILABLE)
                        },
                        onFailure = { reportFailure(it.toReason()) },
                    )
                }
            }
        }
    }

    /** 계측과 스낵바가 한쪽만 빠질 수 없도록 실패 경로는 이 함수 하나를 지난다. */
    private fun reportFailure(reason: LoginFailureReason) {
        analytics.logEvent(EVENT_LOGIN_FAILED, mapOf(PARAM_REASON to reason.wire))
        setSideEffect(LoginContract.SideEffect.ShowMessage(reason.message()))
    }

    private fun Throwable.toReason(): LoginFailureReason = when (this) {
        is HttpResponseException -> when {
            rawCode == 422 -> LoginFailureReason.VALIDATION
            // 같은 IP에서 계정 생성이 너무 잦다는 서버 신호 — isCommonErrorHandling()은
            // 401·404·5xx만 잡으므로 429는 여기서 걸러야 한다.
            rawCode == 429 -> LoginFailureReason.RATE_LIMITED
            isCommonErrorHandling() -> LoginFailureReason.SERVER
            else -> LoginFailureReason.UNKNOWN
        }

        is IOException -> LoginFailureReason.OFFLINE
        else -> LoginFailureReason.UNKNOWN
    }

    private fun LoginFailureReason.message(): UiText = uiText(
        when (this) {
            LoginFailureReason.VALIDATION -> R.string.login_error_validation
            LoginFailureReason.SERVER -> R.string.login_error_server
            LoginFailureReason.OFFLINE -> R.string.login_error_offline
            LoginFailureReason.RATE_LIMITED -> R.string.login_error_rate_limited
            LoginFailureReason.DEV_UNAVAILABLE -> R.string.login_error_dev_unavailable
            LoginFailureReason.UNKNOWN -> R.string.login_error_generic
        },
    )

    override fun reduce(
        state: LoginContract.State,
        event: LoginContract.Event,
    ): LoginContract.State = when (event) {
        is LoginContract.Event.PageChanged -> state.copy(page = event.page)
        LoginContract.Event.LoginStarted -> state.copy(isLoading = true)
        LoginContract.Event.LoginFinished -> state.copy(isLoading = false)
    }
}

private const val EVENT_LOGIN_FAILED = "login_failed"
private const val PARAM_REASON = "reason"

/**
 * `login_failed`의 `reason` 분류 체계는 심볼 이름이 아니라 [wire] 문자열이다 — 이 값을 바꾸면
 * 지표 시계열이 갈린다.
 */
internal enum class LoginFailureReason(val wire: String) {
    VALIDATION("validation"),

    SERVER("server"),

    OFFLINE("offline"),

    RATE_LIMITED("rate_limited"),

    /** dev flavor 전용 — 개발 계정 seam이 세션을 돌려주지 못했다. */
    DEV_UNAVAILABLE("dev_unavailable"),

    UNKNOWN("unknown"),
}
