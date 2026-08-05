package com.untangle.feature.settings.presentation

import com.untangle.core.common.base.BaseContract

internal interface SettingsContract {

    /**
     * [sessionRecordingEnabled]는 저장된 값의 거울일 뿐 탭으로 직접 뒤집지 않는다 — 낙관적으로
     * 움직이면 쓰기 실패 시 화면과 실제 수집 여부가 갈린다. 기본값 `true`는 prefs 기본과 같아
     * 첫 프레임에 스위치가 튀지 않는다.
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

        /** [typeIndex]는 시트 라벨 목록의 인덱스 — `ReportType` 선언 순서와 정렬돼 있다. */
        data class SubmitFeedback(val typeIndex: Int, val detailText: String?) : Intent

        data object Logout : Intent

        data object DeleteAccount : Intent

        data class SetSessionRecording(val enabled: Boolean) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data object ReportSheetOpened : Event

        data object ReportSheetClosed : Event

        data object AccountDeletionStarted : Event

        /** "succeeded" 이벤트는 없다 — 성공 시 세션 clear로 화면 자체가 사라진다. */
        data object AccountDeletionFailed : Event

        data class SessionRecordingLoaded(val enabled: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class ShowMessage(val message: String) : SideEffect
    }
}
