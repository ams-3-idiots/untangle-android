package com.untangle.feature.settings.presentation.notification

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel
internal class NotificationSettingsViewModel @Inject constructor(
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<
    NotificationSettingsContract.State,
    NotificationSettingsContract.Intent,
    NotificationSettingsContract.Event,
    NotificationSettingsContract.SideEffect,
    >(NotificationSettingsContract.State()) {

    private val reminderWriteMutex = Mutex()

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
                updatePermission(intent.granted, intent.isRuntimePermissionRequired)

            is NotificationSettingsContract.Intent.PermissionRequestResult -> {
                analytics.logEvent(
                    "notification_permission_result",
                    mapOf("granted" to intent.granted, "source" to "settings"),
                )
                updatePermission(intent.granted, isRuntimePermissionRequired = true)
                // 거절이면 저장하지 않는다 — 켜 둔 채 알림이 오지 않는 상태를 만들지 않는다.
                if (intent.granted) setReminder(enabled = true)
            }

        }
    }

    private fun updatePermission(granted: Boolean, isRuntimePermissionRequired: Boolean) {
        dispatch(NotificationSettingsContract.Event.PermissionChanged(granted))
        analytics.setUserProperty(
            "notif_permission",
            when {
                !isRuntimePermissionRequired -> "n_a"
                granted -> "granted"
                else -> "denied"
            },
        )
    }

    // 할 일 탭의 자동 요청과 누적 2회를 공유한다. 답이 돌아오지 않아도 횟수를 세도록 요청 직전에 올린다.
    private fun setReminder(enabled: Boolean) {
        viewModelScope.launch {
            runCatchingCancellable {
                reminderWriteMutex.withLock {
                    when {
                        !enabled || currentState.hasPermission -> {
                            val previous = settingsPreferences.reminderEnabled.first()
                            settingsPreferences.setReminderEnabled(enabled)
                            if (previous != enabled) {
                                analytics.logEvent(
                                    "notification_toggle_changed",
                                    mapOf("enabled" to enabled),
                                )
                            }
                        }

                        else -> {
                            val canRequest = settingsPreferences.tryIncrementNotificationPermissionRequestCount(MAX_PERMISSION_REQUESTS)
                            setSideEffect(
                                if (canRequest) NotificationSettingsContract.SideEffect.RequestPermission
                                else NotificationSettingsContract.SideEffect.OpenSystemNotificationSettings,
                            )
                        }
                    }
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
    }

    private companion object {
        const val TAG = "UntangleSettings"

        /** `feature:todo`의 홈 도착 자동 요청도 같은 값을 쓴다 — 한쪽만 바꾸면 누적 2회 결정이 깨진다. */
        const val MAX_PERMISSION_REQUESTS = 2
    }
}
