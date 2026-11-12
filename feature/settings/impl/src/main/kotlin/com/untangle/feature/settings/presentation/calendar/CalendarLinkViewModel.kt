package com.untangle.feature.settings.presentation.calendar

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.UiText
import com.untangle.core.common.ui.uiText
import com.untangle.feature.settings.R
import com.untangle.feature.settings.domain.repository.CalendarLinkRepository
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Event
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.Intent
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.SideEffect
import com.untangle.feature.settings.presentation.calendar.CalendarLinkContract.State
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class CalendarLinkViewModel @Inject constructor(
    private val calendarLinkRepository: CalendarLinkRepository,
) : BaseViewModel<State, Intent, Event, SideEffect>(State()) {

    init {
        viewModelScope.launch {
            runCatchingCancellable { calendarLinkRepository.linkedCalendarId() }.getOrNull()
                ?.let { dispatch(Event.LinkLoaded(it)) }
            setSideEffect(SideEffect.RequestPermission)
        }
    }

    override fun handleIntent(intent: Intent) {
        when (intent) {
            is Intent.PermissionResult -> if (intent.granted && currentState.linkedId != null) {
                // 권한이 생긴 뒤에야 연결한 캘린더를 지금 목록의 번호로 다시 찾을 수 있다.
                viewModelScope.launch {
                    runCatchingCancellable { calendarLinkRepository.linkedCalendarId() }.getOrNull()
                        ?.let { dispatch(Event.LinkLoaded(it)) }
                    enable()
                }
            }

            is Intent.Toggle -> when {
                // 저장이 끝나기 전에 끄면 연결 행이 저장 뒤에 남는다.
                currentState.isSaving -> Unit
                intent.checked && intent.granted -> enable()
                intent.checked -> dispatch(Event.SettingsGuideOpened)
                currentState.linkedId == null -> dispatch(Event.Disabled)
                // 끄기는 서버 사본을 지우는 일이라 연결이 없으면 시작하지 않는다.
                !intent.isOnline -> showMessage(uiText(R.string.settings_calendar_unlink_offline))
                else -> dispatch(Event.UnlinkDialogOpened)
            }

            is Intent.Unlink -> {
                dispatch(Event.UnlinkDialogClosed)
                viewModelScope.launch {
                    runCatchingCancellable { calendarLinkRepository.unlink(intent.scope) }
                        .onSuccess {
                            dispatch(Event.Disabled)
                            showMessage(uiText(R.string.settings_calendar_unlinked))
                        }
                        .onFailure { showMessage(uiText(R.string.settings_calendar_unlink_failure)) }
                }
            }

            Intent.DismissUnlinkDialog -> dispatch(Event.UnlinkDialogClosed)

            Intent.OpenAppSettings -> {
                dispatch(Event.SettingsOpened)
                setSideEffect(SideEffect.OpenAppSettings)
            }

            Intent.DismissSettingsGuide -> dispatch(Event.SettingsGuideClosed)

            is Intent.Resumed -> {
                if (!currentState.isAwaitingSettingsReturn) return
                dispatch(Event.SettingsReturned)
                if (intent.granted) enable()
            }

            is Intent.Select -> dispatch(Event.CalendarSelected(intent.id))

            Intent.Save -> {
                if (!currentState.canSave) return
                val calendar = currentState.calendars?.firstOrNull { it.id == currentState.selectedId } ?: return
                dispatch(Event.SavingStarted)
                viewModelScope.launch {
                    runCatchingCancellable { calendarLinkRepository.link(calendar) }
                        .onSuccess {
                            dispatch(Event.Saved(calendar.id))
                            val name = calendar.displayName ?: calendar.accountName
                            showMessage(uiText(R.string.settings_calendar_linked, name))
                        }
                        .onFailure {
                            dispatch(Event.SavingFailed)
                            showMessage(uiText(R.string.settings_calendar_link_failure))
                        }
                }
            }

            Intent.Close -> setSideEffect(SideEffect.Close)
        }
    }

    private fun enable() {
        dispatch(Event.Enabled)
        viewModelScope.launch {
            runCatchingCancellable { calendarLinkRepository.loadCalendars() }
                .onSuccess { dispatch(Event.CalendarsLoaded(it)) }
                .onFailure { dispatch(Event.CalendarsLoadFailed) }
        }
    }

    private fun showMessage(message: UiText) = setSideEffect(SideEffect.ShowMessage(message))

    override fun reduce(state: State, event: Event): State = when (event) {
        is Event.LinkLoaded -> state.copy(linkedId = event.id, selectedId = event.id)
        Event.Enabled -> state.copy(isEnabled = true)
        Event.Disabled -> state.copy(isEnabled = false, linkedId = null, selectedId = null)
        is Event.CalendarsLoaded -> state.copy(calendars = event.calendars, isLoadFailed = false)
        Event.CalendarsLoadFailed -> state.copy(isLoadFailed = true)
        is Event.CalendarSelected -> state.copy(selectedId = event.id)
        Event.UnlinkDialogOpened -> state.copy(isUnlinkDialogOpen = true)
        Event.UnlinkDialogClosed -> state.copy(isUnlinkDialogOpen = false)
        Event.SettingsGuideOpened -> state.copy(isSettingsGuideOpen = true)
        Event.SettingsGuideClosed -> state.copy(isSettingsGuideOpen = false)
        Event.SettingsOpened -> state.copy(isSettingsGuideOpen = false, isAwaitingSettingsReturn = true)
        Event.SettingsReturned -> state.copy(isAwaitingSettingsReturn = false)
        Event.SavingStarted -> state.copy(isSaving = true)
        is Event.Saved -> state.copy(linkedId = event.id, isSaving = false)
        Event.SavingFailed -> state.copy(isSaving = false)
    }
}
