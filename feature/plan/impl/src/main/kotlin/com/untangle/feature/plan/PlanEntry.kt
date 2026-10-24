package com.untangle.feature.plan

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.timer.api.TimerNavKey

fun EntryProviderScope<NavKey>.planEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
) {
    entry<PlanNavKey>(clazzContentKey = { PlanNavKey::class.java.name }) { key ->
        PlanRoute(
            onNavigateToNotice = navigator::navigateToNotice,
            onNavigateToSettings = navigator::navigateToSettings,
            onNavigateToChat = navigator::navigateToChat,
            onNavigateToTimer = navigator::navigateToTimer,
            onShowSnackbar = onShowSnackbar,
            onSelectionModeChange = onSelectionModeChange,
            request = key.request,
        )
    }
}

private fun Navigator.navigateToNotice() = navigate(NoticeNavKey)

private fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

private fun Navigator.navigateToChat(request: ChatRequest) = navigate(ChatNavKey(request))

private fun Navigator.navigateToTimer(taskId: String) = navigate(TimerNavKey(taskId))
