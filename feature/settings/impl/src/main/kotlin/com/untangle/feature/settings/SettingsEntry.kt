package com.untangle.feature.settings

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.settings.api.NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyNavKey
import com.untangle.feature.settings.api.SettingsNavKey

fun EntryProviderScope<NavKey>.settingsEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<SettingsNavKey> {
        SettingsRoute(
            onBack = navigator::goBack,
            onNavigateToNotificationSettings = navigator::navigateToNotificationSettings,
            onNavigateToPrivacy = navigator::navigateToPrivacy,
            onShowSnackbar = onShowSnackbar,
        )
    }
    entry<PrivacyNavKey> {
        PrivacyRoute(onBack = navigator::goBack)
    }
    entry<NotificationSettingsNavKey> {
        NotificationSettingsRoute(onBack = navigator::goBack)
    }
}

private fun Navigator.navigateToPrivacy() = navigate(PrivacyNavKey)

private fun Navigator.navigateToNotificationSettings() = navigate(NotificationSettingsNavKey)
