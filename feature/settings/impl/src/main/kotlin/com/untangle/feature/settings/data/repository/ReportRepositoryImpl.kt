package com.untangle.feature.settings.data.repository

import com.untangle.core.report.ReportRemoteDataSource
import com.untangle.feature.settings.data.mapper.toWire
import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import javax.inject.Inject

internal class ReportRepositoryImpl @Inject constructor(
    private val remote: ReportRemoteDataSource,
) : ReportRepository {

    override suspend fun submit(reportType: ReportType, content: String) {
        remote.submit(reportType = reportType.toWire(), content = content)
    }
}
