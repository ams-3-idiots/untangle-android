package com.untangle.feature.settings.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey

fun Navigator.navigateToSettings() = navigate(SettingsRoute)

fun Navigator.navigateToPrivacy() = navigate(PrivacyRoute)

fun Navigator.navigateToNotificationSettings() = navigate(NotificationSettingsRoute)
