package com.untangle.feature.settings.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText

internal interface SettingsContract {

    /**
     * [isDeletingAccount]: in-flight 중 행 비활성(중복 `DELETE me` 차단). Never reset on
     * success — the session clear tears this screen down.
     */
    data class State(
        val isReportSheetOpen: Boolean = false,
        val isDeletingAccount: Boolean = false,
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

        data object OpenPrivacy : Intent

        data object Logout : Intent

        data object DeleteAccount : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data object ReportSheetOpened : Event

        data object ReportSheetClosed : Event

        data object AccountDeletionStarted : Event

        /** Re-enables the row for retry. "succeeded" 이벤트는 없다 — 성공 시 세션 clear로 화면 자체가 사라진다. */
        data object AccountDeletionFailed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        /** 호스트에 이동 요청 — 중립 core:navigation [NavKey]만 싣는다. */
        data class Navigate(val key: NavKey) : SideEffect

        /** 해석되지 않은 채 실려 나간다 — 리소스 조회는 Compose를 아는 호스트 소관. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
