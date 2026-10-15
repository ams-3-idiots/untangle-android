package com.untangle.feature.login.presentation.login

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.login.R
import com.untangle.feature.login.domain.model.LoginFailure
import com.untangle.feature.login.domain.model.LoginFailureReason
import com.untangle.feature.login.domain.repository.LoginRepository
import com.untangle.feature.login.domain.usecase.SeedSampleTasksUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class LoginViewModel @Inject constructor(
    private val loginRepository: LoginRepository,
    private val analytics: AnalyticsHelper,
    private val seedSampleTasks: SeedSampleTasksUseCase,
    private val crashReporter: CrashReporter,
) : BaseViewModel<LoginContract.State, LoginContract.Intent, LoginContract.Event, LoginContract.SideEffect>(
    LoginContract.State(devSessionAvailable = loginRepository.isDevSessionAvailable),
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
                    // 세션 저장 성공 뒤 완료를 알리므로 설명용 할 일은 발급 전에 심는다. 실패해도 발급은 진행한다.
                    runCatchingCancellable { seedSampleTasks() }.onFailure(crashReporter::recordException)
                    loginRepository.startGuestSession()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onSuccess { setSideEffect(LoginContract.SideEffect.LoginCompleted) }
                        .onFailure { reportFailure(it) }
                }
            }

            LoginContract.Intent.StartAsDev -> {
                if (currentState.isLoading) return
                dispatch(LoginContract.Event.LoginStarted)
                viewModelScope.launch {
                    loginRepository.startDevSession()
                        .also { dispatch(LoginContract.Event.LoginFinished) }
                        .onSuccess { setSideEffect(LoginContract.SideEffect.LoginCompleted) }
                        .onFailure { reportFailure(it) }
                }
            }
        }
    }

    /** 계측과 스낵바가 한쪽만 빠질 수 없도록 실패 경로는 이 함수 하나를 지난다. */
    private fun reportFailure(error: Throwable) {
        val failure = error as? LoginFailure
        val reason = failure?.reason ?: LoginFailureReason.UNKNOWN
        analytics.logEvent(EVENT_LOGIN_FAILED, mapOf(PARAM_REASON to reason.wire))
        setSideEffect(
            LoginContract.SideEffect.ShowMessage(
                failure?.serverDetail?.let(UiText::Raw) ?: reason.message(),
            ),
        )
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
