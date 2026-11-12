package com.untangle.feature.settings.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.AccountRepository
import com.untangle.feature.settings.domain.repository.ReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class SettingsViewModel @Inject constructor(
    private val reportRepository: ReportRepository,
    private val accountRepository: AccountRepository,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<SettingsContract.State, SettingsContract.Intent, SettingsContract.Event, SettingsContract.SideEffect>(
    SettingsContract.State(),
) {

    override fun handleIntent(intent: SettingsContract.Intent) {
        when (intent) {
            SettingsContract.Intent.Back -> {
                // 이탈은 이 스코프를 걷어내 `DELETE me` 왕복을 자른다 — 서버가 이미 처리했으면
                // 기기에만 데이터가 남는다.
                if (currentState.isDeletingAccount) return
                setSideEffect(SettingsContract.SideEffect.NavigateBack)
            }

            SettingsContract.Intent.OpenReportSheet ->
                dispatch(SettingsContract.Event.ReportSheetOpened)

            SettingsContract.Intent.CloseReportSheet ->
                dispatch(SettingsContract.Event.ReportSheetClosed)

            is SettingsContract.Intent.SubmitFeedback -> {
                dispatch(SettingsContract.Event.ReportSheetClosed)
                val reportType = ReportType.entries.getOrNull(intent.typeIndex) ?: ReportType.OTHER
                // 서버가 요구하는 non-blank 폴백은 repository가 wire 코드로 채운다 — 화면 라벨은
                // 로케일에 따라 달라지는 표시용 문구라 payload로 싣지 않는다.
                val content = intent.detailText.orEmpty()
                viewModelScope.launch {
                    val success = runCatchingCancellable { reportRepository.submit(reportType, content) }.isSuccess
                    if (success) {
                        analytics.logEvent(
                            "feedback_sent",
                            mapOf(
                                "source" to "settings",
                                "type" to reportType.analyticsValue(),
                                "text_length" to content.trim().length.coerceAtMost(2000),
                            ),
                        )
                    }
                    val message = uiText(
                        if (success) R.string.settings_feedback_submit_success
                        else R.string.settings_feedback_submit_failure,
                    )
                    setSideEffect(SettingsContract.SideEffect.ShowMessage(message))
                }
            }

            SettingsContract.Intent.NavigateToNotificationSettings ->
                setSideEffect(SettingsContract.SideEffect.NavigateToNotificationSettings)

            SettingsContract.Intent.NavigateToPrivacy ->
                setSideEffect(SettingsContract.SideEffect.NavigateToPrivacy)

            SettingsContract.Intent.ContactTapped ->
                analytics.logEvent("settings_contact_tapped")

            SettingsContract.Intent.NavigateToCalendarLink ->
                setSideEffect(SettingsContract.SideEffect.NavigateToCalendarLink)

            SettingsContract.Intent.DeleteAccount -> {
                // 중복 DELETE 최종 게이트(행 비활성은 화면 쪽 방어).
                if (currentState.isDeletingAccount) return
                dispatch(SettingsContract.Event.AccountDeletionStarted)
                viewModelScope.launch {
                    if (runCatchingCancellable { accountRepository.deleteAccount() }.isFailure) {
                        dispatch(SettingsContract.Event.AccountDeletionFailed)
                        setSideEffect(
                            SettingsContract.SideEffect.ShowMessage(
                                uiText(R.string.settings_delete_account_failure),
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun reduce(state: SettingsContract.State, event: SettingsContract.Event): SettingsContract.State =
        when (event) {
            SettingsContract.Event.ReportSheetOpened -> state.copy(isReportSheetOpen = true)
            SettingsContract.Event.ReportSheetClosed -> state.copy(isReportSheetOpen = false)
            SettingsContract.Event.AccountDeletionStarted -> state.copy(isDeletingAccount = true)
            SettingsContract.Event.AccountDeletionFailed -> state.copy(isDeletingAccount = false)
        }
}

private fun ReportType.analyticsValue(): String = when (this) {
    ReportType.INACCURATE -> "inaccurate"
    ReportType.INCOMPLETE_RESPONSE -> "incomplete_response"
    ReportType.CONTENT_REPORT -> "content_report"
    ReportType.OTHER -> "other"
}
