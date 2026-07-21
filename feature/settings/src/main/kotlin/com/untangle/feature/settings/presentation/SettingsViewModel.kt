package com.untangle.feature.settings.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.feature.settings.domain.model.ReportType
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
 */
@HiltViewModel
internal class SettingsViewModel @Inject constructor(
    private val submitFeedback: SubmitFeedbackUseCase,
    private val sessionPreferences: SessionPreferencesDataSource,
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
                viewModelScope.launch { sessionPreferences.clear() }
        }
    }

    override fun reduce(state: SettingsContract.State, event: SettingsContract.Event): SettingsContract.State =
        when (event) {
            SettingsContract.Event.ReportSheetOpened -> state.copy(isReportSheetOpen = true)
            SettingsContract.Event.ReportSheetClosed -> state.copy(isReportSheetOpen = false)
        }

    private companion object {
        const val SUBMIT_SUCCESS_MESSAGE = "피드백이 전송됐어요. 소중한 의견 감사합니다"
        const val SUBMIT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"
    }
}
