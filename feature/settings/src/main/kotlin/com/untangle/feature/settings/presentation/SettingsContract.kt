package com.untangle.feature.settings.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract

internal interface SettingsContract {

    data class State(
        val isReportSheetOpen: Boolean = false,
        val isDeletingAccount: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data object OpenReportSheet : Intent

        data object CloseReportSheet : Intent

        data class SubmitFeedback(val typeIndex: Int, val detailText: String?) : Intent

        data object OpenPrivacy : Intent

        data object Logout : Intent

        data object DeleteAccount : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data object ReportSheetOpened : Event

        data object ReportSheetClosed : Event

        data object AccountDeletionStarted : Event

        /** "succeeded"는 없다 — 성공 시 세션 clear로 이 화면 자체가 사라진다. */
        data object AccountDeletionFailed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class Navigate(val key: NavKey) : SideEffect

        data class ShowMessage(val message: String) : SideEffect
    }
}
