package com.untangle.feature.settings.data.repository

import com.untangle.core.report.ReportRemoteDataSource
import com.untangle.feature.settings.domain.model.ReportType
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ReportRepositoryImplTest {

    private val remote: ReportRemoteDataSource = mockk(relaxUnitFun = true)
    private val repository = ReportRepositoryImpl(remote)

    @Test
    fun `설정 경로는 유형의 wire 코드와 입력을 보내고 chat 전용 필드는 비운다`() = runTest {
        repository.submit(ReportType.INCOMPLETE_RESPONSE, "본문")

        coVerify(exactly = 1) {
            remote.submit(reportType = "INCOMPLETE_RESPONSE", content = "본문", sessionId = null, sessionText = null)
        }
    }
}
