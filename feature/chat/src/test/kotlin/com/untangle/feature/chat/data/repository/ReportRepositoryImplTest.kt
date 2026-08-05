package com.untangle.feature.chat.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.chat.data.remote.dto.ReportRequest
import com.untangle.feature.chat.domain.model.ReportType
import com.untangle.feature.chat.httpError
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/**
 * Tier 3 — `data/repository/ReportRepositoryImpl.kt` (ReportRemoteDataSource mocked). Covers the
 * request-field truncation (sessionText ≤ 20000, content ≤ 2000), the `runCatchingCancellable.fold`
 * mapping (2xx → true; HTTP / offline / other → false; 취소는 전파), and — indirectly, since
 * `toWire()` is private — the domain→wire `ReportType` string mapping via the captured
 * [ReportRequest].
 */
class ReportRepositoryImplTest {

    private val remote: ReportRemoteDataSource = mockk()
    private val repo = ReportRepositoryImpl(remote)

    @Test
    fun `submit truncates sessionText to 20000 and content to 2000 chars`() = runTest {
        val request = slot<ReportRequest>()
        coEvery { remote.submitReport(capture(request)) } just Runs

        val ok = repo.submit(
            sessionId = "sess-1",
            sessionText = "a".repeat(20001),
            reportType = ReportType.INACCURATE,
            content = "b".repeat(2001),
        )

        assertThat(ok).isTrue()
        assertThat(request.captured.sessionText).hasLength(20000)
        assertThat(request.captured.content).hasLength(2000)
        assertThat(request.captured.sessionId).isEqualTo("sess-1")
    }

    @Test
    fun `submit passes short text through untruncated and preserves a null sessionText`() = runTest {
        val request = slot<ReportRequest>()
        coEvery { remote.submitReport(capture(request)) } just Runs

        repo.submit(
            sessionId = null,
            sessionText = null,
            reportType = ReportType.OTHER,
            content = "짧은 신고",
        )

        assertThat(request.captured.sessionText).isNull()
        assertThat(request.captured.sessionId).isNull()
        assertThat(request.captured.content).isEqualTo("짧은 신고")
    }

    /**
     * 서버가 빈 content를 거절하므로 세부 입력이 없으면 유형으로 채우되, 채우는 값은 **wire
     * 코드**다 — 사람이 읽는 라벨이면 같은 신고가 기기 언어에 따라 다른 몸통을 갖고, 그 정보는
     * `reportType` 필드가 이미 담는다(settings 피드백 경로와 같은 규칙).
     */
    @Test
    fun `submit fills a blank content with the wire code, never a localized label`() = runTest {
        val request = slot<ReportRequest>()
        coEvery { remote.submitReport(capture(request)) } just Runs

        repo.submit(
            sessionId = null,
            sessionText = null,
            reportType = ReportType.CONTENT_REPORT,
            content = "",
        )

        assertThat(request.captured.content).isEqualTo("CONTENT_REPORT")
    }

    @Test
    fun `submit maps every ReportType to its stable wire string (toWire, verified via the request)`() = runTest {
        val expectedWire = mapOf(
            ReportType.INACCURATE to "INACCURATE",
            ReportType.INCOMPLETE_RESPONSE to "INCOMPLETE_RESPONSE",
            ReportType.CONTENT_REPORT to "CONTENT_REPORT",
            ReportType.OTHER to "OTHER",
        )
        for (type in ReportType.entries) {
            val request = slot<ReportRequest>()
            coEvery { remote.submitReport(capture(request)) } just Runs

            repo.submit(sessionId = null, sessionText = null, reportType = type, content = "x")

            assertThat(request.captured.reportType).isEqualTo(expectedWire.getValue(type))
        }
    }

    @Test
    fun `submit returns true on a successful POST`() = runTest {
        coEvery { remote.submitReport(any()) } just Runs
        assertThat(
            repo.submit(sessionId = "s", sessionText = "t", reportType = ReportType.CONTENT_REPORT, content = "c"),
        ).isTrue()
    }

    @Test
    fun `submit returns false when the server rejects with an HTTP error`() = runTest {
        coEvery { remote.submitReport(any()) } throws httpError(HttpResponseStatus.InternalServerError)
        assertThat(
            repo.submit(sessionId = "s", sessionText = "t", reportType = ReportType.INACCURATE, content = "c"),
        ).isFalse()
    }

    @Test
    fun `submit returns false on an offline IOException`() = runTest {
        coEvery { remote.submitReport(any()) } throws IOException("offline")
        assertThat(
            repo.submit(sessionId = "s", sessionText = "t", reportType = ReportType.INACCURATE, content = "c"),
        ).isFalse()
    }

    @Test
    fun `submit returns false on any other failure`() = runTest {
        coEvery { remote.submitReport(any()) } throws IllegalStateException("serialization")
        assertThat(
            repo.submit(sessionId = "s", sessionText = "t", reportType = ReportType.OTHER, content = "c"),
        ).isFalse()
    }

    @Test
    fun `submit lets a coroutine cancellation through instead of reporting a failed send`() = runTest {
        // 화면을 떠난 것을 "전송 실패"로 접으면 이미 죽은 스코프에 실패 스낵바가 예약된다 (#215 H1).
        coEvery { remote.submitReport(any()) } coAnswers { awaitCancellation() }
        var result: Boolean? = null

        val job = launch {
            result = repo.submit(
                sessionId = null,
                sessionText = null,
                reportType = ReportType.OTHER,
                content = "c",
            )
        }
        advanceUntilIdle()
        job.cancelAndJoin()

        assertThat(result).isNull()
    }
}
