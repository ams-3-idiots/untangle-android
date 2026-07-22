package com.untangle.feature.settings.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.usecase.DeleteAccountUseCase
import com.untangle.feature.settings.domain.usecase.SubmitFeedbackUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Settings MVI ViewModel (#91). Inherits the project's own [BaseViewModel] (core:common). Owns
 * the report-modal open/close state and routes feedback submission through
 * [SubmitFeedbackUseCase]. Submission is fire-and-forget: the sheet closes immediately, the
 * network call runs on [viewModelScope] (survives the sheet leaving composition — the settings
 * destination itself stays mounted), and the outcome surfaces a one-shot snackbar.
 *
 * Account deletion (#150) runs through [DeleteAccountUseCase]: the confirm dialog is the screen's
 * own state, so this only sees the confirmed intent. Only the *failure* path is reported — on
 * success the session clear sends the app back to the login gate, so a success snackbar would be
 * posted to a screen that is already gone.
 */
@HiltViewModel
internal class SettingsViewModel @Inject constructor(
    private val submitFeedback: SubmitFeedbackUseCase,
    private val deleteAccount: DeleteAccountUseCase,
    private val sessionPreferences: SessionPreferencesDataSource,
    private val userPreferences: UserPreferencesDataSource,
) : BaseViewModel<SettingsContract.State, SettingsContract.Intent, SettingsContract.Event, SettingsContract.SideEffect>(
    SettingsContract.State(),
) {

    override fun handleIntent(intent: SettingsContract.Intent) {
        when (intent) {
            SettingsContract.Intent.Back ->
                setSideEffect(SettingsContract.SideEffect.NavigateBack)

            SettingsContract.Intent.OpenReportSheet ->
                dispatch(SettingsContract.Event.ReportSheetOpened)

            SettingsContract.Intent.CloseReportSheet ->
                dispatch(SettingsContract.Event.ReportSheetClosed)

            is SettingsContract.Intent.SubmitFeedback -> {
                // Close the sheet, then submit fire-and-forget. typeIndex is always a valid
                // selection (the sheet disables 제출 until a type is picked); fall back to OTHER
                // defensively. The server requires a non-blank content, so fall back to the picked
                // category label when the free-text detail is blank.
                dispatch(SettingsContract.Event.ReportSheetClosed)
                val reportType = ReportType.entries.getOrNull(intent.typeIndex) ?: ReportType.OTHER
                val content = intent.detailText ?: FEEDBACK_TYPE_OPTIONS.getOrElse(intent.typeIndex) { "기타" }
                viewModelScope.launch {
                    val success = submitFeedback(reportType, content)
                    val message = if (success) SUBMIT_SUCCESS_MESSAGE else SUBMIT_FAILURE_MESSAGE
                    setSideEffect(SettingsContract.SideEffect.ShowMessage(message))
                }
            }

            SettingsContract.Intent.Logout ->
                viewModelScope.launch {
                    // 세션을 먼저 비워 게이트를 로그인 화면으로 되돌린 뒤 user prefs(이름)를 비운다
                    // (#129 — §3-A 로그아웃 seam). 역순이면 "인증됨 ∧ 이름 없음" 창이 생겨 게이트가
                    // 온보딩 화면을 스쳐 지나간다.
                    sessionPreferences.clear()
                    userPreferences.clear()
                }

            SettingsContract.Intent.DeleteAccount -> {
                // 중복 탭 차단: 진행 중이면 두 번째 DELETE를 보내지 않는다(행 비활성은 화면
                // 쪽 방어이고, 여기가 최종 게이트).
                if (currentState.isDeletingAccount) return
                dispatch(SettingsContract.Event.AccountDeletionStarted)
                viewModelScope.launch {
                    // 성공 시 상태를 되돌리지 않는다 — 세션이 비워져 로그인 게이트로 돌아가므로
                    // 이 화면 자체가 사라진다(성공 스낵바도 같은 이유로 띄우지 않는다).
                    if (!deleteAccount()) {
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
