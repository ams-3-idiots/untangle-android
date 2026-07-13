package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ReportType

/**
 * The chat slice's remote report seam [#91], wired to the real server contract [#120]. Submits a
 * user's report of an AI response to `POST report` on the Untangle backend (the same AI-proxy host
 * the conversation runs against). Unlike [ChatRepository] (Room = SSOT, offline write), reporting is
 * a fire-and-forget POST — no local cache, no retry queue — so the result collapses to a single
 * success/failure the UI turns into one snackbar.
 *
 * Interface in `domain/repository/`, implementation in `data/repository/`
 * ([com.untangle.feature.chat.data.repository.ReportRepositoryImpl]); the DTO mapping (ACL) and the
 * `runCatching` exception→result translation (the single point per api-dto-code-gen) live in the
 * implementation so no transport type leaks past it. `internal`.
 */
internal interface ReportRepository {

    /**
     * POST the report. [sessionId] is the chat session id (client-generated per sheet open, #91) or
     * null; [sessionText] is the human-readable transcript with the reported line flagged (or null);
     * [reportType] the chosen reason; [content] the required, non-blank free-text body (the caller
     * supplies a non-blank value — the user's detail, or the reason label as a fallback — because the
     * server rejects an empty `content`, #120).
     *
     * @return `true` on a 2xx (204) server ack, `false` on any failure (HTTP error / offline / other) —
     *   all three families collapse to a single failure because the UI shows one snackbar.
     */
    suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean
}
