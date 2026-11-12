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

/** 이미 연동돼 있으면 캘린더만 다시 고르고, 아니면 안내 화면부터 연동을 켠다. 판단은 화면이 한다. */
@Serializable
data object CalendarLinkNavKey : NavKey

fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

fun Navigator.navigateToPrivacy() = navigate(PrivacyNavKey)

fun Navigator.navigateToNotificationSettings() = navigate(NotificationSettingsNavKey)
