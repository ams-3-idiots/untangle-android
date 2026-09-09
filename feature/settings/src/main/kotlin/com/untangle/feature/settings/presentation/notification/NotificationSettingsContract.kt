package com.untangle.feature.settings.presentation.notification

import com.untangle.core.common.base.BaseContract

internal interface NotificationSettingsContract {

    /**
     * 토글이 켜져 보이는 조건은 [reminderEnabled] ∧ [hasPermission]이다 — 앱 토글과 OS 권한은
     * 별개 상태(D11)지만, 권한이 없으면 알림이 오지 않으므로 켜진 것으로 보여선 안 된다.
     * [hasPermission] 기본 `true`는 시스템 값을 읽기 전 한 프레임 동안 꺼짐이 번쩍이지 않게 한다.
     */
    data class State(
        val reminderEnabled: Boolean = true,
        val hasPermission: Boolean = true,
        val isPermissionDialogVisible: Boolean = false,
    ) : BaseContract.State {
        val isReminderOn: Boolean get() = reminderEnabled && hasPermission
    }

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data class SetReminder(val enabled: Boolean) : Intent

        /** 화면이 다시 보일 때 읽은 시스템 값 — 저장된 토글은 건드리지 않는다. */
        data class PermissionRefreshed(val granted: Boolean) : Intent

        /** 권한 대화상자의 답 — 허용이면 사용자가 방금 요청한 켜기를 완결한다. */
        data class PermissionRequestResult(val granted: Boolean) : Intent

        data object OpenSystemNotificationSettings : Intent

        data object DismissPermissionDialog : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ReminderLoaded(val enabled: Boolean) : Event

        data class PermissionChanged(val granted: Boolean) : Event

        data class PermissionDialogVisible(val visible: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data object RequestPermission : SideEffect

        data object OpenSystemNotificationSettings : SideEffect
    }
}
