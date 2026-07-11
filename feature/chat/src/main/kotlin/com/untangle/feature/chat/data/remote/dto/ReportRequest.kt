package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /reports` [#91] — the AI-response report the user submits from the chat
 * overlay. This is a **request** DTO (we author it), so per api-dto-code-gen §3 the required field
 * ([reportType], always set from a [com.untangle.feature.chat.domain.model.ReportType]) is non-null;
 * the contextual fields are nullable because a report may omit them (a fresh session before any id,
 * an empty transcript, no free-text detail).
 *
 * @param sessionId the chat session id (generated once per sheet open), or null.
 * @param conversationText the human-readable transcript with the reported line flagged, or null.
 * @param reportType the wire code for the chosen reason (ACL `toWire()` maps the domain enum).
 * @param reportText optional free-text detail (blank → null before this DTO is built).
 */
@Serializable
internal data class ReportRequest(
    @SerialName("session_id") val sessionId: String?,
    @SerialName("conversation_text") val conversationText: String?,
    @SerialName("report_type") val reportType: String,
    @SerialName("report_text") val reportText: String?,
)
