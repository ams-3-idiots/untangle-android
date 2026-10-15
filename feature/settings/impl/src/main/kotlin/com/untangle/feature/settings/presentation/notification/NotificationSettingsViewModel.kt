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

                        else -> setSideEffect(NotificationSettingsContract.SideEffect.OpenSystemNotificationSettings)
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
    }
}
