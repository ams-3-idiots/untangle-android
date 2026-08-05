package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.data.remote.service.ReportService
import javax.inject.Inject

/**
 * Thin remote seam: [ReportService] 호출 + [checkResponse] 언랩만. **아무것도 catch하지 않는다** —
 * 단일 번역 지점은 `ReportRepositoryImpl`의 `runCatchingCancellable`. 역할 정본: feature/chat/CLAUDE.md.
 */
internal class ReportRemoteDataSource @Inject constructor(
    private val service: ReportService,
) {
    suspend fun submitReport(request: ReportRequest) {
        checkResponse(service.submitReport(request))
    }
}
