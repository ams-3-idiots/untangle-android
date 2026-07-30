package com.untangle.feature.settings.presentation

import com.untangle.core.common.base.BaseContract

internal interface SettingsContract {

    /**
     * [isDeletingAccount]: in-flight 중 행 비활성(중복 `DELETE me` 차단). Never reset on
     * success — the session clear tears this screen down.
     *
     * [sessionRecordingEnabled]: 저장된 값의 거울일 뿐 사용자 탭으로 직접 뒤집지 않는다 —
     * 스위치가 낙관적으로 움직이면 쓰기 실패 시 화면과 실제 수집 여부가 갈린다. 기본값
     * `true`는 prefs 기본(옵트아웃 모델)과 같아 첫 프레임에 스위치가 튀지 않는다.
     */
    data class State(
        val isReportSheetOpen: Boolean = false,
        val isDeletingAccount: Boolean = false,
        val sessionRecordingEnabled: Boolean = true,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data object OpenReportSheet : Intent

        data object CloseReportSheet : Intent

        /**
         * [typeIndex] indexes the sheet's label list — aligned with `ReportType` declaration
         * order; [detailText] is the optional free-text detail (`null` when blank).
         */
        data class SubmitFeedback(val typeIndex: Int, val detailText: String?) : Intent

        data object Logout : Intent

        data object DeleteAccount : Intent

        /** 화면 이용 기록 수집 허용/거부 — 쓰기만 하고 상태는 저장된 값의 방출로 돌아온다. */
        data class SetSessionRecording(val enabled: Boolean) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data object ReportSheetOpened : Event

        data object ReportSheetClosed : Event

        data object AccountDeletionStarted : Event

        /** Re-enables the row for retry. "succeeded" 이벤트는 없다 — 성공 시 세션 clear로 화면 자체가 사라진다. */
        data object AccountDeletionFailed : Event

        /** 저장된 화면 이용 기록 설정이 도착했다(최초 + 이후 변경). */
        data class SessionRecordingLoaded(val enabled: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class ShowMessage(val message: String) : SideEffect
    }
}
