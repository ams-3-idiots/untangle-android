package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class NotificationProblemDto(
    val code: String? = null,
)
