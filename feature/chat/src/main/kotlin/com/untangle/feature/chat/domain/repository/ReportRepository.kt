package com.untangle.feature.chat.domain.repository

import com.untangle.feature.chat.domain.model.ReportType

/**
 * The chat slice's first **remote** data seam [#91]: submits a user's report of an AI response to
 * the Untangle server (the same self-hosted AI proxy the conversation runs against). Unlike
 * [ChatRepository] (Room = SSOT, offline write), reporting is a fire-and-forget POST — there is no
 * local cache and no retry queue, so the result collapses to a single success/failure the UI turns
 * into one snackbar.
 *
 * Interface in `domain/repository/`, implementation in `data/repository/`
 * ([com.untangle.feature.chat.data.repository.ReportRepositoryImpl]); the DTO mapping (ACL) and the
 * `runCatching` exception→result translation (the single point per api-dto-code-gen) live in the
 * implementation so no transport type leaks past it. `internal` — the domain never escapes the feature.
 */
internal interface ReportRepository {

    /**
     * POST the report. [sessionId] identifies the chat session (generated once per sheet open),
     * [conversationText] is the human-readable transcript with the reported line flagged,
     * [reportType] the chosen reason, [reportText] the optional free-text detail.
     *
     * @return `true` on a 2xx server ack, `false` on any failure (HTTP error / offline / other) —
     *   all three families collapse to a single failure because the UI shows one snackbar.
     */
    suspend fun submit(
        sessionId: String,
        conversationText: String,
        reportType: ReportType,
        reportText: String?,
    ): Boolean
}
