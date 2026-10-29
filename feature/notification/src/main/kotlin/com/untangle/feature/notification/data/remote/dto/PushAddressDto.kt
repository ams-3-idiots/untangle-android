package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PushAddressDto(
    val provider: String,
    val kind: String,
    val value: String,
)
