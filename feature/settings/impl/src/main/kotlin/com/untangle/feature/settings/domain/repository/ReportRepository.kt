package com.untangle.feature.settings.domain.repository

import com.untangle.feature.settings.domain.model.ReportType

internal interface ReportRepository {

    suspend fun submit(reportType: ReportType, content: String): Boolean
}
