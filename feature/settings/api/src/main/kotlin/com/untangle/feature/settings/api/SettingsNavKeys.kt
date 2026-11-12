package com.untangle.feature.settings.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data object SettingsNavKey : NavKey

@Serializable
data object PrivacyNavKey : NavKey

@Serializable
data object NotificationSettingsNavKey : NavKey

@Serializable
data object CalendarLinkNavKey : NavKey

fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

fun Navigator.navigateToPrivacy() = navigate(PrivacyNavKey)

fun Navigator.navigateToNotificationSettings() = navigate(NotificationSettingsNavKey)
