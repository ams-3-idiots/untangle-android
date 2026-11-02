package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class EngagementBatchRequestDto(
    val installationId: String,
    val events: List<EngagementEventDto>,
)

@Serializable
internal data class EngagementEventDto(
    val eventId: String,
    val sequence: Long,
    val type: String,
    val occurredAt: String,
    val properties: JsonObject,
)

@Serializable
internal data class EngagementBatchResponseDto(
    val acceptedEventIds: List<String> = emptyList(),
    val rejected: List<EngagementRejectedDto> = emptyList(),
)

@Serializable
internal data class EngagementRejectedDto(
    val eventId: String? = null,
    val reason: String? = null,
)
