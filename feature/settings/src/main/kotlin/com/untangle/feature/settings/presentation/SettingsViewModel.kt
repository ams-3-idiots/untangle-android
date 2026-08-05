package com.untangle.feature.settings.presentation

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.session.SessionPreferencesDataSource
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.usecase.DeleteAccountUseCase
import com.untangle.feature.settings.domain.usecase.SubmitFeedbackUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 피드백 제출은 fire-and-forget — 시트를 즉시 닫고 [viewModelScope]에서 돌아 시트가 컴포지션을
 * 떠나도 살아남는다.
 */
@HiltViewModel
internal class SettingsViewModel @Inject constructor(
    private val submitFeedback: SubmitFeedbackUseCase,
    private val deleteAccount: DeleteAccountUseCase,
    private val sessionPreferences: SessionPreferencesDataSource,
    private val userPreferences: UserPreferencesDataSource,
    private val settingsPreferences: SettingsPreferencesDataSource,
) : BaseViewModel<SettingsContract.State, SettingsContract.Intent, SettingsContract.Event, SettingsContract.SideEffect>(
    SettingsContract.State(),
) {

    init {
        viewModelScope.launch {
            settingsPreferences.sessionRecordingEnabled.collect { enabled ->
                dispatch(SettingsContract.Event.SessionRecordingLoaded(enabled))
            }
        }
    }

    override fun handleIntent(intent: SettingsContract.Intent) {
        when (intent) {
            SettingsContract.Intent.Back -> {
                // 삭제 in-flight 중 이탈은 이 스코프를 걷어내 `DELETE me` 왕복을 자른다 —
                // 서버가 이미 처리했으면 기기에만 데이터가 남는다.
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
                // 서버는 non-blank content를 요구한다 — 자유 입력이 비면 카테고리 라벨로 폴백.
                val content = intent.detailText ?: FEEDBACK_TYPE_OPTIONS.getOrElse(intent.typeIndex) { "기타" }
                viewModelScope.launch {
                    val success = submitFeedback(reportType, content)
                    val message = if (success) SUBMIT_SUCCESS_MESSAGE else SUBMIT_FAILURE_MESSAGE
                    setSideEffect(SettingsContract.SideEffect.ShowMessage(message))
                }
            }

            SettingsContract.Intent.Logout ->
                viewModelScope.launch {
                    // 취소 밖에서 — 세션 clear가 게이트를 뒤집어 이 스코프를 걷어내므로, 취소
                    // 가능한 자리면 첫 clear가 두 번째를 잘라낸다(이름·온보딩 플래그 잔존).
                    withContext(NonCancellable) {
                        // 세션 먼저 — 역순이면 "인증됨 ∧ 이름 없음" 창이 생겨 게이트가 온보딩
                        // 화면을 스쳐 지나간다. prefs 쓰기는 손상·IO로 던지는데 잡지 않으면
                        // 사용자가 로그인된 채로 앱이 죽는다.
                        runCatchingCancellable { sessionPreferences.clear() }
                            .onFailure { Log.w(TAG, "logout: session clear failed", it) }
                        runCatchingCancellable { userPreferences.clear() }
                            .onFailure { Log.w(TAG, "logout: user prefs clear failed", it) }
                    }
                }

            is SettingsContract.Intent.SetSessionRecording ->
                viewModelScope.launch {
                    // 기록 seam이 이 값을 관찰한다 — 여기서 recorder를 직접 부르면 저장과 적용이
                    // 두 경로로 갈린다.
                    runCatchingCancellable { settingsPreferences.setSessionRecordingEnabled(intent.enabled) }
                        .onFailure { Log.w(TAG, "session recording preference write failed", it) }
                }

            SettingsContract.Intent.DeleteAccount -> {
                if (currentState.isDeletingAccount) return
                dispatch(SettingsContract.Event.AccountDeletionStarted)
                viewModelScope.launch {
                    // 성공 시 상태 복원·스낵바 없음 — 세션 clear로 이 화면 자체가 사라진다.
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
            is SettingsContract.Event.SessionRecordingLoaded ->
                state.copy(sessionRecordingEnabled = event.enabled)
        }

    private companion object {
        const val TAG = "UntangleSettings"
        const val SUBMIT_SUCCESS_MESSAGE = "피드백이 전송됐어요. 소중한 의견 감사합니다"
        const val SUBMIT_FAILURE_MESSAGE = "전송에 실패했어요. 잠시 후 다시 시도해주세요"
        const val DELETE_ACCOUNT_FAILURE_MESSAGE = "계정 삭제에 실패했어요. 잠시 후 다시 시도해주세요"
    }
}
