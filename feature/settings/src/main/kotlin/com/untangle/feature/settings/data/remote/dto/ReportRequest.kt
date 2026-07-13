package com.untangle.feature.settings.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST report` (#91, re-synced to the real backend #120). A request DTO we
 * author, so the property name is the wire name directly (camelCase, no `@SerialName`). The wire
 * contract is shared with feature:chat's report path.
 *
 * [sessionId] / [sessionText] are nullable because the settings path always sends them as `null`
 * (they belong to the chat report path — chat transcript context). [content] is the required
 * non-blank body (≤2000 chars); the settings path passes the user's detail, or the category label
 * as a fallback when the detail is blank.
 *
 * @param sessionId chat session id — always `null` from the settings entry point.
 * @param sessionText chat transcript — always `null` from the settings entry point.
 * @param reportType feedback category wire code (domain enum mapped via `toWire()`).
 * @param content required non-blank report body (≤2000 chars).
 */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
