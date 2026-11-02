package com.untangle.feature.todo

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.chat.api.navigateToChat
import com.untangle.feature.notice.api.navigateToNotice
import com.untangle.feature.settings.api.navigateToSettings
import com.untangle.feature.timer.api.navigateToTimer
import com.untangle.feature.todo.api.TodoNavKey

fun EntryProviderScope<NavKey>.todoEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    onSelectionModeChange: (Boolean) -> Unit,
) {
    entry<TodoNavKey>(clazzContentKey = { TodoNavKey::class.java.name }) { key ->
        TodoRoute(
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
