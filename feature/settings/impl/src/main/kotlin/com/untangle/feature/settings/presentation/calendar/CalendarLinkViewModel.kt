package com.untangle.feature.settings.presentation.calendar

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.model.DeviceCalendar
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Event
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.SideEffect
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.State
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Step
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class CalendarLinkViewModel @Inject constructor(
    private val calendarLinkRepository: CalendarLinkRepository,
) : BaseViewModel<State, Intent, Event, SideEffect>(State()) {

    override fun handleIntent(intent: Intent) {
        when (intent) {
            is Intent.Start -> {
                // 구성 변경으로 Route가 다시 보내도 흐름을 처음부터 다시 돌리지 않는다.
                if (currentState.step != Step.None) return
                if (intent.changeCalendar) {
                    dispatch(Event.Started(Step.Permission))
                    requestPermission()
                } else {
                    dispatch(Event.Started(Step.Consent))
                }
            }

            // 창이 떠 있는 동안 다시 요청하면 빈 결과가 바로 돌아와 거절로 읽힌다.
            Intent.Agree -> if (!currentState.isRequestingPermission) requestPermission()

            is Intent.PermissionResult -> {
                dispatch(Event.PermissionAnswered)
                when {
                    intent.granted -> loadCalendars()
                    intent.canAskAgain -> setSideEffect(SideEffect.Close)
                    else -> dispatch(Event.SettingsGuideOpened)
                }
            }

            Intent.OpenAppSettings -> {
                dispatch(Event.SettingsOpened)
                setSideEffect(SideEffect.OpenAppSettings)
            }

            Intent.DismissSettingsGuide -> setSideEffect(SideEffect.Close)

            is Intent.Resumed -> {
                if (!currentState.isAwaitingSettingsReturn) return
                dispatch(Event.SettingsReturned)
                if (intent.granted) loadCalendars() else setSideEffect(SideEffect.Close)
            }

            is Intent.Select -> dispatch(Event.CalendarSelected(intent.id))

            Intent.Confirm -> {
                if (currentState.isLinking) return
                val calendar = currentState.calendars.firstOrNull { it.id == currentState.selectedId } ?: return
                dispatch(Event.LinkingStarted)
                viewModelScope.launch {
                    runCatchingCancellable { calendarLinkRepository.link(calendar) }
                        .onSuccess { setSideEffect(SideEffect.Close) }
                        .onFailure {
                            dispatch(Event.LinkingFailed)
                            setSideEffect(SideEffect.ShowMessage(uiText(R.string.settings_calendar_link_failure)))
                        }
                }
            }

            Intent.Close -> setSideEffect(SideEffect.Close)
        }
    }

    private fun requestPermission() {
        dispatch(Event.PermissionRequested)
        setSideEffect(SideEffect.RequestPermission)
    }

    private fun loadCalendars() {
        viewModelScope.launch {
            runCatchingCancellable {
                val calendars = calendarLinkRepository.loadCalendars()
                val linkedId = calendarLinkRepository.linkedCalendarId()
                Event.CalendarsLoaded(calendars, initialSelection(calendars, linkedId))
            }
                .onSuccess(::dispatch)
                .onFailure { dispatch(Event.CalendarsLoadFailed) }
        }
    }

    override fun reduce(state: State, event: Event): State = when (event) {
        is Event.Started -> state.copy(step = event.step)
        Event.PermissionRequested -> state.copy(isRequestingPermission = true)
        Event.PermissionAnswered -> state.copy(isRequestingPermission = false)
        is Event.CalendarsLoaded -> state.copy(
            step = Step.Picker,
            calendars = event.calendars,
            selectedId = event.selectedId,
            isLoadFailed = false,
        )
        Event.CalendarsLoadFailed -> state.copy(step = Step.Picker, isLoadFailed = true)
        is Event.CalendarSelected -> state.copy(selectedId = event.id)
        Event.SettingsGuideOpened -> state.copy(isSettingsGuideOpen = true)
        Event.SettingsOpened -> state.copy(isSettingsGuideOpen = false, isAwaitingSettingsReturn = true)
        Event.SettingsReturned -> state.copy(isAwaitingSettingsReturn = false)
        Event.LinkingStarted -> state.copy(isLinking = true)
        Event.LinkingFailed -> state.copy(isLinking = false)
    }
}

/**
 * 이미 연결한 캘린더가 있으면 그것을, 없으면 목록 맨 처음 계정의 기본 캘린더를 골라 둔다.
 * 그 계정에 기본 캘린더가 없으면 목록 맨 처음 캘린더다. 로컬·읽기 전용이어도 건너뛰지 않는다.
 */
private fun initialSelection(calendars: List<DeviceCalendar>, linkedId: Long?): Long? {
    calendars.firstOrNull { it.id == linkedId }?.let { return it.id }
    val first = calendars.firstOrNull() ?: return null
    return (calendars.firstOrNull { it.isPrimary && it.isSameAccount(first) } ?: first).id
}

private fun DeviceCalendar.isSameAccount(other: DeviceCalendar): Boolean =
    accountName == other.accountName && accountType == other.accountType
