package com.untangle.feature.todo

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.newRequestId
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.todo.api.TodoNavKey

fun EntryProviderScope<NavKey>.todoEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
) {
    entry<TodoNavKey>(clazzContentKey = { TodoNavKey::class.java.name }) {
        TodoRoute(
            onNavigateToNotice = navigator::navigateToNotice,
            onNavigateToSettings = navigator::navigateToSettings,
            onNavigateToChat = navigator::navigateToChat,
            onNavigateToTimer = navigator::navigateToTimer,
            onShowSnackbar = onShowSnackbar,
            onSelectionModeChange = onSelectionModeChange,
        )
    }
}

private fun Navigator.navigateToNotice() = navigate(NoticeNavKey)

private fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

private fun Navigator.navigateToChat(source: String, itemId: String?, splitIntro: Boolean) =
    navigate(ChatNavKey(ChatRequest(newRequestId(), source, itemId, splitIntro)))

private fun Navigator.navigateToTimer(taskId: String) = navigate(TimerNavKey(taskId))
