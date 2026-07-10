package com.untangle.feature.settings.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /reports` (#91). A request DTO we author, so the required
 * [reportType] is non-null; [sessionId] / [conversationText] / [reportText] are nullable
 * because the settings path always omits the first two (they belong to the chat report path)
 * and the detail text is optional (api-dto-code-gen §3 — request DTOs model our own shape).
 *
 * @param sessionId chat session id — always `null` from the settings entry point.
 * @param conversationText chat transcript — always `null` from the settings entry point.
 * @param reportType feedback category wire code (domain enum mapped via `toWire()`; wire contract
 *   is shared with feature:chat's report path, so keys/codes must stay aligned).
 * @param reportText optional free-text detail.
 */
@Serializable
internal data class ReportRequest(
    @SerialName("session_id") val sessionId: String?,
    @SerialName("conversation_text") val conversationText: String?,
    @SerialName("report_type") val reportType: String,
    @SerialName("report_text") val reportText: String?,
)
