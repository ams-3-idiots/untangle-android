package com.untangle.feature.settings.presentation.calendar

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.settings.domain.model.DeviceCalendar

internal interface CalendarLinkContract {

    /** [Permission]은 안내 화면 없이 권한 결과를 기다리는 단계다(캘린더 바꾸기). */
    enum class Step { None, Consent, Permission, Picker }

    data class State(
        val step: Step = Step.None,
        val calendars: List<DeviceCalendar> = emptyList(),
        val selectedId: Long? = null,
        val isRequestingPermission: Boolean = false,
        val isLoadFailed: Boolean = false,
        val isSettingsGuideOpen: Boolean = false,
        val isAwaitingSettingsReturn: Boolean = false,
        val isLinking: Boolean = false,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data class Start(val changeCalendar: Boolean) : Intent

        data object Agree : Intent

        /** [canAskAgain]이 거짓이면 다시 요청해도 창이 뜨지 않는다. */
        data class PermissionResult(val granted: Boolean, val canAskAgain: Boolean) : Intent

        data object OpenAppSettings : Intent

        data object DismissSettingsGuide : Intent

        data class Resumed(val granted: Boolean) : Intent

        data class Select(val id: Long) : Intent

        data object Confirm : Intent

        data object Close : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class Started(val step: Step) : Event

        data object PermissionRequested : Event

        data object PermissionAnswered : Event

        data class CalendarsLoaded(val calendars: List<DeviceCalendar>, val selectedId: Long?) : Event

        data object CalendarsLoadFailed : Event

        data class CalendarSelected(val id: Long) : Event

        data object SettingsGuideOpened : Event

        data object SettingsOpened : Event

        data object SettingsReturned : Event

        data object LinkingStarted : Event

        data object LinkingFailed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        /** 읽기와 쓰기를 한 번에 요청한다. */
        data object RequestPermission : SideEffect

        data object OpenAppSettings : SideEffect

        data object Close : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect
    }
}
