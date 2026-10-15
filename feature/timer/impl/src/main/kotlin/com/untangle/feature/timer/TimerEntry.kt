package com.untangle.feature.timer

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.timer.api.TimerRoute as TimerNavKey

fun EntryProviderScope<NavKey>.timerEntry(navigator: Navigator) {
    entry<TimerNavKey> { TimerRoute(taskId = it.taskId, onBack = navigator::goBack) }
}
