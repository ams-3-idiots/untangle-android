package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST report` [#91], re-aligned to the real server contract [#120]. This is a
 * **request** DTO (we author it): the wire is camelCase and the property names equal the wire keys, so
 * no `@SerialName` is needed (core:network's `Json` has no naming strategy). The required [reportType]
 * and [content] are non-null (the server rejects an empty `content`); the contextual fields are
 * nullable because a report may omit them.
 *
 * @param sessionId the chat session id (uuid, generated once per sheet open), or null.
 * @param sessionText the human-readable transcript with the reported line flagged (≤20000), or null.
 * @param reportType the wire code for the chosen reason (ACL `toWire()` maps the domain enum).
 * @param content the required, non-blank free-text body (≤2000) — the caller supplies a non-blank value.
 */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
