package com.untangle.feature.todo.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
