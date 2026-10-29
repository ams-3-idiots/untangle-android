package com.untangle.feature.notice.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data class NoticeNavKey(val source: Source.Push? = null) : NavKey

fun Navigator.navigateToNotice() = navigate(NoticeNavKey())
