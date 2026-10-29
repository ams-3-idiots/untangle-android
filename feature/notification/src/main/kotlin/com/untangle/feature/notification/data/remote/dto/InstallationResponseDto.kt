package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class InstallationResponseDto(
    val installationId: String? = null,
    val serverUpdatedAt: String? = null,
)
