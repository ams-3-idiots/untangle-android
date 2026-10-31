package com.untangle.feature.settings.presentation.notification

import com.untangle.core.common.base.BaseContract

internal interface NotificationSettingsContract {

    /**
     * 두 토글 모두 저장된 값 ∧ [hasPermission]일 때만 켜져 보인다 — 저장 값과 OS 권한은 별개 상태(D11)지만,
     * 권한이 없으면 알림이 오지 않으므로 켜진 것으로 보여선 안 된다.
     * [hasPermission] 기본 `true`는 시스템 값을 읽기 전 한 프레임 동안 꺼짐이 번쩍이지 않게 한다.
     */
    data class State(
        val reminderEnabled: Boolean = true,
        val marketingConsent: Boolean = false,
        val hasPermission: Boolean = true,
        val isPermissionDialogVisible: Boolean = false,
    ) : BaseContract.State {
        val isReminderOn: Boolean get() = reminderEnabled && hasPermission
        val isMarketingOn: Boolean get() = marketingConsent && hasPermission
    }

    sealed interface Intent : BaseContract.Intent {

        data object Back : Intent

        data class SetReminder(val enabled: Boolean) : Intent

        data class SetMarketingConsent(val consented: Boolean) : Intent

        data object DismissPermissionDialog : Intent

        /** 화면이 다시 보일 때 읽은 시스템 값 — 저장된 토글은 건드리지 않는다. */
        data class PermissionRefreshed(
            val granted: Boolean,
            val isRuntimePermissionRequired: Boolean,
        ) : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class ReminderLoaded(val enabled: Boolean) : Event

        data class MarketingConsentLoaded(val consented: Boolean) : Event

        data class PermissionDialogChanged(val visible: Boolean) : Event

        data class PermissionChanged(val granted: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
