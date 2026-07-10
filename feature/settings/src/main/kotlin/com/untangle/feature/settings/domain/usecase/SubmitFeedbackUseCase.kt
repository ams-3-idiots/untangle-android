package com.untangle.feature.settings.domain.usecase

import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import javax.inject.Inject

/**
 * Submit a settings feedback report (#91). Thin pass-through over [ReportRepository] (golden
 * style, `feature:todo` use cases) — depends only on the domain interface, never the impl.
 */
internal class SubmitFeedbackUseCase @Inject constructor(
    private val repository: ReportRepository,
) {
    suspend operator fun invoke(reportType: ReportType, reportText: String?): Boolean =
        repository.submitFeedback(reportType, reportText)
}
