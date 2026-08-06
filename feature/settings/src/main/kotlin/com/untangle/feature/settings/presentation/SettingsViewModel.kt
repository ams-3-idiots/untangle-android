package com.untangle.feature.settings.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.PrivacyRoute
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.AccountRepository
import com.untangle.feature.settings.domain.repository.ReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Settings MVI ViewModel. 피드백 제출 = fire-and-forget(시트 즉시 닫고 [viewModelScope]에서 —
 * 시트가 컴포지션을 떠나도 살아남는다). 계정 삭제는 *실패*만 보고 — 성공 시 세션 clear로 이
 * 화면이 이미 사라진 뒤라 성공 스낵바가 닿을 곳이 없다. 계약 정본: feature/settings/CLAUDE.md.
 */
@HiltViewModel
internal class SettingsViewModel @Inject constructor(
    private val reportRepository: ReportRepository,
    private val accountRepository: AccountRepository,
) : BaseViewModel<SettingsContract.State, SettingsContract.Intent, SettingsContract.Event, SettingsContract.SideEffect>(
    SettingsContract.State(),
) {

    override fun handleIntent(intent: SettingsContract.Intent) {
        when (intent) {
            SettingsContract.Intent.Back -> {
                // 삭제 in-flight 중 이탈은 이 스코프를 걷어내 `DELETE me` 왕복을 자른다 —
                // 서버가 이미 처리했으면 기기에만 데이터가 남는다(행 비활성은 화면 쪽 방어).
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
                    val success = reportRepository.submitFeedback(reportType, content)
                    val message = uiText(
                        if (success) R.string.settings_feedback_submit_success
                        else R.string.settings_feedback_submit_failure,
                    )
                    setSideEffect(SettingsContract.SideEffect.ShowMessage(message))
                }
            }

            SettingsContract.Intent.OpenPrivacy ->
                setSideEffect(SettingsContract.SideEffect.Navigate(PrivacyRoute))

            SettingsContract.Intent.Logout ->
                viewModelScope.launch { accountRepository.logout() }

            SettingsContract.Intent.DeleteAccount -> {
                // 중복 DELETE 최종 게이트(행 비활성은 화면 쪽 방어).
                if (currentState.isDeletingAccount) return
                dispatch(SettingsContract.Event.AccountDeletionStarted)
                viewModelScope.launch {
                    // 성공 시 상태 복원·스낵바 없음 — 세션 clear로 이 화면 자체가 사라진다.
                    if (!accountRepository.deleteAccount()) {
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
