package com.untangle.feature.settings.presentation.calendar

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.model.UnlinkScope

internal interface CalendarLinkContract {

    data class State(
        val linkedId: Long? = null,
        val isEnabled: Boolean = false,
        val isPermissionDenied: Boolean = false,
        val calendars: List<DeviceCalendar>? = null,
        val selectedId: Long? = null,
        val isLoadFailed: Boolean = false,
        val isSettingsGuideOpen: Boolean = false,
        val isAwaitingSettingsReturn: Boolean = false,
        val isSaving: Boolean = false,
        val isUnlinkDialogOpen: Boolean = false,
    ) : BaseContract.State {

        val linkedCalendar: DeviceCalendar?
            get() = calendars?.firstOrNull { it.id == linkedId }

        val canSave: Boolean
            get() = selectedId != null && selectedId != linkedId && !isSaving && !isPermissionDenied
    }

    sealed interface Intent : BaseContract.Intent {

        data class PermissionResult(val granted: Boolean) : Intent

        data class Toggle(val checked: Boolean, val granted: Boolean, val isOnline: Boolean) : Intent

        data object RequestPermissionGuide : Intent

        data object OpenAppSettings : Intent

        data object DismissSettingsGuide : Intent

        data class Resumed(val granted: Boolean) : Intent

        data class Unlink(val scope: UnlinkScope) : Intent

        data object DismissUnlinkDialog : Intent

        data class Select(val id: Long) : Intent

        data object Save : Intent

        data object Close : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class LinkLoaded(val id: Long) : Event

        data class PermissionChecked(val granted: Boolean) : Event

        data object Enabled : Event

        data object Disabled : Event

        data class CalendarsLoaded(val calendars: List<DeviceCalendar>) : Event

        data object CalendarsLoadFailed : Event

        data class CalendarSelected(val id: Long) : Event

        data object UnlinkDialogOpened : Event

        data object UnlinkDialogClosed : Event

        data object SettingsGuideOpened : Event

        data object SettingsGuideClosed : Event

        data object SettingsOpened : Event

        data object SettingsReturned : Event

        data object SavingStarted : Event

        data class Saved(val id: Long) : Event

        data object SavingFailed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object RequestPermission : SideEffect

        data object OpenAppSettings : SideEffect

        data object Close : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect
    }
}
