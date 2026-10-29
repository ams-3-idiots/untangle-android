package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class FirebaseTokenRequestDto(
    val token: String,
    val enabled: Boolean,
    val platform: String,
    val timezone: String,
)
