package com.untangle.feature.settings.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.navigation.PrivacyRoute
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
                // 서버는 non-blank content를 요구한다 — 자유 입력이 비면 선택한 카테고리 라벨로 폴백.
                dispatch(SettingsContract.Event.ReportSheetClosed)
                val reportType = ReportType.entries.getOrNull(intent.typeIndex) ?: ReportType.OTHER
                val content = intent.detailText ?: FEEDBACK_TYPE_OPTIONS.getOrElse(intent.typeIndex) { "기타" }
                viewModelScope.launch {
                    val success = reportRepository.submitFeedback(reportType, content)
                    val message = if (success) SUBMIT_SUCCESS_MESSAGE else SUBMIT_FAILURE_MESSAGE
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
                        setSideEffect(SettingsContract.SideEffect.ShowMessage(DELETE_ACCOUNT_FAILURE_MESSAGE))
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

    private companion object {
        const val SUBMIT_SUCCESS_MESSAGE = "피드백이 전송됐어요. 소중한 의견 감사합니다"
        const val SUBMIT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"
        const val DELETE_ACCOUNT_FAILURE_MESSAGE = "계정 삭제에 실패했어요. 잠시 후 다시 시도해주세요"
    }
}
