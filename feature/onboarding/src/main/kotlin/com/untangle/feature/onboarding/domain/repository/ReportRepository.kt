package com.untangle.feature.onboarding.domain.repository

import com.untangle.feature.onboarding.domain.model.ReportType

internal interface ReportRepository {

    suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ): Boolean
}
