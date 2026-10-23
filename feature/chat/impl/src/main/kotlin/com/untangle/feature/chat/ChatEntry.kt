package com.untangle.feature.chat

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.newRequestId
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.todo.api.TodoNavKey

fun EntryProviderScope<NavKey>.chatEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<ChatNavKey>(clazzContentKey = { ChatNavKey::class.java.name }) { key ->
        ChatRoute(
            request = key.request,
            onNavigateToPlanDay = navigator::navigateToPlanDay,
            onNavigateToTodo = navigator::navigateToTodo,
            onShowSnackbar = onShowSnackbar,
        )
    }
}

private fun Navigator.navigateToPlanDay(date: String) = navigate(PlanNavKey(PlanRequest.ShowDay(date, newRequestId())))

private fun Navigator.navigateToTodo() = navigate(TodoNavKey)
