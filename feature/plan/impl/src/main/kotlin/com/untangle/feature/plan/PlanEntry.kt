package com.untangle.feature.plan

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.chat.api.navigateToChat
import com.untangle.feature.notice.api.navigateToNotice
import com.untangle.feature.plan.api.PlanRoute as PlanNavKey
import com.untangle.feature.settings.api.navigateToSettings
import com.untangle.feature.timer.api.navigateToTimer

fun EntryProviderScope<NavKey>.planEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<PlanNavKey>(clazzContentKey = { PlanNavKey::class.java.name }) { key ->
        PlanRoute(
            onOpenNotice = navigator::navigateToNotice,
            onOpenSettings = navigator::navigateToSettings,
            onOpenChat = navigator::navigateToChat,
            onOpenTimer = navigator::navigateToTimer,
            onShowSnackbar = onShowSnackbar,
            request = key.request,
        )
    }
}
