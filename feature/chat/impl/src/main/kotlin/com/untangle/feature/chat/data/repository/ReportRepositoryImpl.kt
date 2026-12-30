package com.untangle.feature.chat.data.repository

import com.untangle.core.report.ReportRemoteDataSource
import com.untangle.feature.chat.data.mapper.toWire
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.domain.repository.ReportRepository
import javax.inject.Inject

internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submit(
        sessionId: String?,
        sessionText: String?,
        reportType: ReportType,
        content: String,
    ) {
        remote.submit(
            reportType = reportType.toWire(),
            content = content,
            sessionId = sessionId,
            sessionText = sessionText,
        )
    }
}
