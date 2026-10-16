package com.untangle.feature.settings.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object SettingsNavKey : NavKey

@Serializable
data object PrivacyNavKey : NavKey

@Serializable
data object NotificationSettingsNavKey : NavKey
