package com.untangle.feature.notice.api

import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

@Serializable
data class NoticeRequest(
    override val id: String,
    val source: Source.Push,
) : NavRequest
