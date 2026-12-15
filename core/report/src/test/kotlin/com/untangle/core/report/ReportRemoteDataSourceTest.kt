package com.untangle.core.report

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.Response

class ReportRemoteDataSourceTest {

    private val service: ReportService = mockk()
    private val dataSource = ReportRemoteDataSource(service)
    private val sent = slot<ReportRequestDto>()

    private suspend fun submit(
        reportType: String,
        content: String,
        sessionId: String? = null,
        sessionText: String? = null,
    ): ReportRequestDto {
        coEvery { service.postReport(capture(sent)) } returns Response.success(Unit)
        dataSource.submit(reportType, content, sessionId, sessionText)
        return sent.captured
    }

    @Test
    fun `content는 2000자, sessionText는 20000자로 자른다`() = runTest {
        val request = submit("INACCURATE", "b".repeat(2001), "sess-1", "a".repeat(20001))

        assertThat(request.content).hasLength(2000)
        assertThat(request.sessionText).hasLength(20000)
        assertThat(request.sessionId).isEqualTo("sess-1")
    }

    @Test
    fun `비거나 공백뿐인 content는 wire 코드로 채운다`() = runTest {
        assertThat(submit("CONTENT_REPORT", "").content).isEqualTo("CONTENT_REPORT")
        assertThat(submit("OTHER", "   ").content).isEqualTo("OTHER")
    }

    @Test
    fun `세션 필드를 주지 않으면 null로 나간다`() = runTest {
        val request = submit("OTHER", "본문")

        assertThat(request.sessionId).isNull()
        assertThat(request.sessionText).isNull()
        assertThat(request.content).isEqualTo("본문")
    }

    @Test
    fun `실패 응답은 HttpResponseException으로 던진다`() = runTest {
        coEvery { service.postReport(any()) } returns Response.error(500, "".toResponseBody())

        val thrown = runCatching { dataSource.submit("OTHER", "본문") }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(HttpResponseException::class.java)
    }
}
