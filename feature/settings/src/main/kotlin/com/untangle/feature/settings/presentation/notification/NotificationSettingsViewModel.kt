package com.untangle.feature.settings.presentation.notification

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class NotificationSettingsViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferencesDataSource,
) : BaseViewModel<
    NotificationSettingsContract.State,
    NotificationSettingsContract.Intent,
    NotificationSettingsContract.Event,
    NotificationSettingsContract.SideEffect,
    >(NotificationSettingsContract.State()) {

    init {
        viewModelScope.launch {
            settingsPreferences.reminderEnabled.collect { enabled ->
                dispatch(NotificationSettingsContract.Event.ReminderLoaded(enabled))
            }
        }
    }

    override fun handleIntent(intent: NotificationSettingsContract.Intent) {
        when (intent) {
            NotificationSettingsContract.Intent.Back ->
                setSideEffect(NotificationSettingsContract.SideEffect.NavigateBack)

            is NotificationSettingsContract.Intent.SetReminder -> setReminder(intent.enabled)

            is NotificationSettingsContract.Intent.PermissionRefreshed ->
                dispatch(NotificationSettingsContract.Event.PermissionChanged(intent.granted))

            is NotificationSettingsContract.Intent.PermissionRequestResult -> {
                dispatch(NotificationSettingsContract.Event.PermissionChanged(intent.granted))
                // 거절이면 저장하지 않는다 — 켜 둔 채 알림이 오지 않는 상태를 만들지 않는다.
                if (intent.granted) setReminder(enabled = true)
            }

            NotificationSettingsContract.Intent.OpenSystemNotificationSettings -> {
                dispatch(NotificationSettingsContract.Event.PermissionDialogVisible(false))
                setSideEffect(NotificationSettingsContract.SideEffect.OpenSystemNotificationSettings)
            }

            NotificationSettingsContract.Intent.DismissPermissionDialog ->
                dispatch(NotificationSettingsContract.Event.PermissionDialogVisible(false))
        }
    }

    /**
     * 요청 횟수는 홈 도착 자동 요청과 **한 카운터를 공유한다**(진입점 구분 없이 누적 2회) — 그래서
     * 소진 판정을 상태가 아니라 저장소에서 매번 읽는다. 증가 시점이 요청 직전인 것도 계약이다:
     * 대화상자의 답을 기다렸다가 올리면 답이 오지 않는 경로에서 횟수가 새지 않는다.
     */
    private fun setReminder(enabled: Boolean) {
        viewModelScope.launch {
            runCatchingCancellable {
                when {
                    !enabled || currentState.hasPermission ->
                        settingsPreferences.setReminderEnabled(enabled)

                    settingsPreferences.notificationPermissionRequestCount.first() < MAX_PERMISSION_REQUESTS -> {
                        settingsPreferences.incrementNotificationPermissionRequestCount()
                        setSideEffect(NotificationSettingsContract.SideEffect.RequestPermission)
                    }

                    // OS가 더는 대화상자를 띄우지 않는 지점 — 남은 길은 시스템 설정뿐이다.
                    else -> dispatch(NotificationSettingsContract.Event.PermissionDialogVisible(true))
                }
            }.onFailure { Log.w(TAG, "reminder preference write failed", it) }
        }
    }

    override fun reduce(
        state: NotificationSettingsContract.State,
        event: NotificationSettingsContract.Event,
    ): NotificationSettingsContract.State = when (event) {
        is NotificationSettingsContract.Event.ReminderLoaded ->
            state.copy(reminderEnabled = event.enabled)

        is NotificationSettingsContract.Event.PermissionChanged ->
            state.copy(hasPermission = event.granted)

        is NotificationSettingsContract.Event.PermissionDialogVisible ->
            state.copy(isPermissionDialogVisible = event.visible)
    }

    private companion object {
        const val TAG = "UntangleSettings"

        /** `app`의 홈 도착 자동 요청도 같은 값을 쓴다 — 한쪽만 바꾸면 누적 2회 결정이 깨진다. */
        const val MAX_PERMISSION_REQUESTS = 2
    }
}
