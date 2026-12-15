package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.core.report.ReportRemoteDataSource
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.httpError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class ReportRepositoryImplTest {

    private val remote: ReportRemoteDataSource = mockk(relaxUnitFun = true)
    private val repo = ReportRepositoryImpl(remote)

    @Test
    fun `submit passes the session fields and content through to the shared report endpoint`() = runTest {
        repo.submit(
            sessionId = "sess-1",
            sessionText = "대화",
            reportType = ReportType.INACCURATE,
            content = "신고",
        )

        coVerify(exactly = 1) {
            remote.submit(reportType = "INACCURATE", content = "신고", sessionId = "sess-1", sessionText = "대화")
        }
    }

    @Test
    fun `submit maps every ReportType to its stable wire string`() = runTest {
        val expectedWire = mapOf(
            ReportType.INACCURATE to "INACCURATE",
            ReportType.INCOMPLETE_RESPONSE to "INCOMPLETE_RESPONSE",
            ReportType.CONTENT_REPORT to "CONTENT_REPORT",
            ReportType.OTHER to "OTHER",
        )
        for (type in ReportType.entries) {
            repo.submit(sessionId = null, sessionText = null, reportType = type, content = "x")

            coVerify {
                remote.submit(reportType = expectedWire.getValue(type), content = "x", sessionId = null, sessionText = null)
            }
        }
    }

    @Test
    fun `submit throws the failure as is for the caller to catch`() = runTest {
        for (error in listOf(httpError(HttpResponseStatus.InternalServerError), IOException("offline"))) {
            coEvery { remote.submit(any(), any(), any(), any()) } throws error

            val thrown = runCatching {
                repo.submit(sessionId = "s", sessionText = "t", reportType = ReportType.OTHER, content = "c")
            }.exceptionOrNull()

            assertThat(thrown).isSameInstanceAs(error)
        }
    }
}
