package com.untangle.core.report

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ReportRequestDto(
    @SerialName("sessionId") val sessionId: String?,
    @SerialName("sessionText") val sessionText: String?,
    @SerialName("reportType") val reportType: String,
    @SerialName("content") val content: String,
)
