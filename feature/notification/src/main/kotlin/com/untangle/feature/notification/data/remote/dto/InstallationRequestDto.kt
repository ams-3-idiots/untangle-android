package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class InstallationRequestDto(
    val platform: String,
    val environment: String,
    val buildNumber: String,
    val timeZone: String,
    val locale: String,
    val fcmToken: String?,
    val permission: String,
    val channelEnabled: Boolean,
    val observedAt: String,
    val capabilities: List<String>,
)
