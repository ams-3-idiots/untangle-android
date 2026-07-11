package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.ReportType

/**
 * Domain contract for submitting an in-app report/feedback (#91). The implementation
 * ([com.untangle.feature.settings.data.repository.ReportRepositoryImpl]) owns the remote call
 * and translates every transport failure into a simple success/failure outcome — no transport
 * type (Dto / HttpResponseException / IOException) crosses this boundary (ACL, contract §4-B).
 */
internal interface ReportRepository {

    /**
     * Fire-and-forget submit of a settings feedback report. The settings path always sends a
     * `null` sessionId / conversationText (those fields exist for the chat report path); only the
     * category and free-text detail are meaningful here.
     *
     * @param reportType the picked feedback category.
     * @param reportText optional free-text detail (already trimmed; `null` when blank).
     * @return `true` on a 2xx submit, `false` on any failure (HTTP / offline / other) — the caller
     *   surfaces a success/failure snackbar and does not distinguish the failure family.
     */
    suspend fun submitFeedback(reportType: ReportType, reportText: String?): Boolean
}
