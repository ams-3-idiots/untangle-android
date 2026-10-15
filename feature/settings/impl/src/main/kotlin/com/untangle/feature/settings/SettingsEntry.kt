package com.untangle.feature.settings

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.settings.api.NotificationSettingsRoute as NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyRoute as PrivacyNavKey
import com.untangle.feature.settings.api.SettingsRoute as SettingsNavKey
import com.untangle.feature.settings.api.navigateToNotificationSettings
import com.untangle.feature.settings.api.navigateToPrivacy

fun EntryProviderScope<NavKey>.settingsEntry(
    navigator: Navigator,
    onShowSnackbar: suspend (String, String?) -> Boolean,
) {
    entry<SettingsNavKey> {
        SettingsRoute(
            onBack = navigator::goBack,
            onOpenNotificationSettings = navigator::navigateToNotificationSettings,
            onOpenPrivacy = navigator::navigateToPrivacy,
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
