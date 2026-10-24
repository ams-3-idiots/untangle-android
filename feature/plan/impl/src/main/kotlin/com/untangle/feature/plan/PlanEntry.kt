package com.untangle.feature.plan

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.chat.api.navigateToChat
import com.untangle.feature.notice.api.navigateToNotice
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.navigateToSettings
import com.untangle.feature.timer.api.navigateToTimer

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
