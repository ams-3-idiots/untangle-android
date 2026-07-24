package com.untangle.feature.settings.domain.usecase

import com.untangle.feature.settings.domain.model.ReportType
import com.untangle.feature.settings.domain.repository.ReportRepository
import javax.inject.Inject

/** Thin pass-through over [ReportRepository]. */
internal class SubmitFeedbackUseCase @Inject constructor(
    private val repository: ReportRepository,
) {
    suspend operator fun invoke(reportType: ReportType, content: String): Boolean =
        repository.submitFeedback(reportType, content)
}
