package com.untangle.feature.timer

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.timer.api.TimerNavKey

fun EntryProviderScope<NavKey>.timerEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<TimerNavKey> {
        TimerRoute(taskId = it.taskId, onBack = navigator::goBack, onShowSnackbar = onShowSnackbar)
    }
}
