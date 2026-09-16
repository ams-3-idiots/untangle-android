package com.untangle.feature.timer

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.TimerRoute
import com.untangle.feature.timer.presentation.TimerScreen

fun EntryProviderScope<NavKey>.timerEntry(
    onBack: () -> Unit,
) {
    entry<TimerRoute> { TimerScreen(taskId = it.taskId, onBack = onBack) }
}
