package com.untangle.feature.notice.api

import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

@Serializable
data class NoticeNavKey(override val request: NoticeRequest? = null) : RequestKey

fun Navigator.navigateToNotice() = navigate(NoticeNavKey())
