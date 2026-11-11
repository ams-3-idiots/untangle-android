package com.untangle.feature.settings.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.settings.domain.model.LinkedCalendar

internal interface SettingsContract {

    data class State(
        val isReportSheetOpen: Boolean = false,
        val isDeletingAccount: Boolean = false,
        val linkedCalendar: LinkedCalendar? = null,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data object OpenReportSheet : Intent

        data object CloseReportSheet : Intent

        data class SubmitFeedback(val typeIndex: Int, val detailText: String?) : Intent

        data object NavigateToNotificationSettings : Intent

        data object NavigateToPrivacy : Intent

        data object ContactTapped : Intent

        data object DeleteAccount : Intent

        data class CalendarLinkToggled(val checked: Boolean, val isOnline: Boolean) : Intent

        data object ChangeCalendar : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data object ReportSheetOpened : Event

        data object ReportSheetClosed : Event

        data object AccountDeletionStarted : Event

        /** "succeeded"는 없다 — 성공 시 세션 clear로 이 화면 자체가 사라진다. */
        data object AccountDeletionFailed : Event

        data class LinkedCalendarLoaded(val calendar: LinkedCalendar?) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data object NavigateToNotificationSettings : SideEffect

        data object NavigateToPrivacy : SideEffect

        data class NavigateToCalendarLink(val changeCalendar: Boolean) : SideEffect

        /** 해석되지 않은 채 실려 나간다 — 리소스 조회는 Compose를 아는 호스트 소관. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
