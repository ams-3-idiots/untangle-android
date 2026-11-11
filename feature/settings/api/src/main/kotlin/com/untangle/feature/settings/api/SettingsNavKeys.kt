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

/** [changeCalendar]이면 연동을 켠 채 캘린더만 다시 고르고, 아니면 안내 화면부터 연동을 켠다. */
@Serializable
data class CalendarLinkNavKey(val changeCalendar: Boolean) : NavKey

fun Navigator.navigateToSettings() = navigate(SettingsNavKey)

fun Navigator.navigateToPrivacy() = navigate(PrivacyNavKey)

fun Navigator.navigateToNotificationSettings() = navigate(NotificationSettingsNavKey)
