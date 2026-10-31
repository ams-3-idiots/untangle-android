package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PreferenceResponseDto(
    val reengagementEnabled: Boolean? = null,
    val revision: Long? = null,
)

@Serializable
internal data class PreferenceRequestDto(
    val reengagementEnabled: Boolean,
)
