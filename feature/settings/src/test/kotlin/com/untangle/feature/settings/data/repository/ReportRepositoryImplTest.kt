package com.untangle.feature.settings.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.settings.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.settings.data.remote.dto.ReportRequest
import com.untangle.feature.settings.domain.model.ReportType
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Tier 3 — `data/repository/ReportRepositoryImpl.kt`의 payload 조립. 고정하는 성질은 하나다:
 * 서버가 요구하는 non-blank `content`의 폴백이 **화면 라벨이 아니라 wire 코드**라는 것. 라벨은
 * 로케일에 따라 달라지는 표시용 문구라, payload로 나가면 같은 신고가 기기 언어마다 다른 몸통을
 * 갖는다(#229에서 라벨이 문자열 리소스가 되며 드러난 지점).
 */
class ReportRepositoryImplTest {

    private val remote: ReportRemoteDataSource = mockk()
    private val repository = ReportRepositoryImpl(remote)
    private val sent = slot<ReportRequest>()

    private suspend fun submit(reportType: ReportType, content: String): ReportRequest {
        coEvery { remote.submitReport(capture(sent)) } just Runs
        repository.submitFeedback(reportType, content)
        return sent.captured
    }

    @Test
    fun `세부 입력이 비면 유형의 wire 코드가 content로 나간다`() = runTest {
        assertThat(submit(ReportType.INACCURATE, "").content).isEqualTo("INACCURATE")
    }

    @Test
    fun `공백뿐인 세부 입력도 같은 폴백으로 접힌다`() = runTest {
        assertThat(submit(ReportType.OTHER, "   ").content).isEqualTo("OTHER")
    }

    @Test
    fun `사용자가 적은 세부 입력은 그대로 실린다`() = runTest {
        assertThat(submit(ReportType.CONTENT_REPORT, "이 답변이 이상해요").content)
            .isEqualTo("이 답변이 이상해요")
    }

    @Test
    fun `content는 서버 상한인 2000자로 잘린다`() = runTest {
        assertThat(submit(ReportType.OTHER, "가".repeat(2500)).content).hasLength(2000)
    }

    @Test
    fun `설정 경로는 chat 전용 필드를 비운다`() = runTest {
        val request = submit(ReportType.INCOMPLETE_RESPONSE, "본문")

        assertThat(request.sessionId).isNull()
        assertThat(request.sessionText).isNull()
        assertThat(request.reportType).isEqualTo("INCOMPLETE_RESPONSE")
    }
}
