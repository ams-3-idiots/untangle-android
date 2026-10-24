package com.untangle.feature.notice.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data object NoticeNavKey : NavKey

fun Navigator.navigateToNotice() = navigate(NoticeNavKey)
