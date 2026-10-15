package com.untangle.feature.settings.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object PrivacyRoute : NavKey

@Serializable
data object NotificationSettingsRoute : NavKey
