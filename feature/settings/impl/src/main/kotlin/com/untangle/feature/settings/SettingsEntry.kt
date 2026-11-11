package com.untangle.feature.settings

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.settings.api.CalendarLinkNavKey
import com.untangle.feature.settings.api.NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.settings.api.navigateToNotificationSettings
import com.untangle.feature.settings.api.navigateToPrivacy

fun EntryProviderScope<NavKey>.settingsEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<SettingsNavKey> {
        SettingsRoute(
            onBack = navigator::goBack,
            onNavigateToNotificationSettings = navigator::navigateToNotificationSettings,
            onNavigateToPrivacy = navigator::navigateToPrivacy,
            onNavigateToCalendarLink = { navigator.navigate(CalendarLinkNavKey(it)) },
            onShowSnackbar = onShowSnackbar,
        )
    }
    entry<PrivacyNavKey> {
        PrivacyRoute(onBack = navigator::goBack)
    }
    entry<NotificationSettingsNavKey> {
        NotificationSettingsRoute(onBack = navigator::goBack)
    }
    entry<CalendarLinkNavKey> { key ->
        CalendarLinkRoute(
            changeCalendar = key.changeCalendar,
            onClose = navigator::goBack,
            onShowSnackbar = onShowSnackbar,
        )
    }
}
