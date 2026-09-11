package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.data.remote.datasource.ReportRemoteDataSource
import com.untangle.feature.todo.data.remote.dto.ReportRequest
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class FeedbackRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val prefs: UserPreferencesDataSource = mockk(relaxUnitFun = true)
    private val remote: ReportRemoteDataSource = mockk()
    private val repository = FeedbackRepositoryImpl(dao, prefs, remote)

    private val today = LocalDate.of(2026, 9, 10)

    private fun givenMarkers(day: String?, closed: Boolean = false, onboardingDay: String? = null) {
        every { prefs.feedbackPromptDay } returns flowOf(day)
        every { prefs.feedbackPromptClosed } returns flowOf(closed)
        every { prefs.onboardingChatDoneDay } returns flowOf(onboardingDay)
    }

    @Test
    fun `보낸 본문은 기타 유형에 경로 표식을 붙여 나가고 성공하면 종결된다`() = runTest {
        val sent = slot<ReportRequest>()
        coEvery { remote.submitReport(capture(sent)) } just Runs
        givenMarkers(day = null)

        assertThat(repository.send(" 문장 ")).isTrue()

        assertThat(sent.captured.reportType).isEqualTo("OTHER")
        assertThat(sent.captured.content).isEqualTo("intent: 문장")
        assertThat(sent.captured.sessionId).isNull()
        assertThat(sent.captured.sessionText).isNull()
        coVerify(exactly = 1) { prefs.setFeedbackPromptClosed() }
    }

    @Test
    fun `공백뿐인 입력은 전송하지 않는다`() = runTest {
        assertThat(repository.send("   ")).isFalse()

        coVerify(exactly = 0) { remote.submitReport(any()) }
        coVerify(exactly = 0) { prefs.setFeedbackPromptClosed() }
    }

    @Test
    fun `아직 띄운 적 없으면 청할 수 있다`() = runTest {
        givenMarkers(day = null)

        assertThat(repository.isPromptAllowed(today)).isTrue()
    }

    @Test
    fun `첫 노출 13일 뒤는 이르고 14일 뒤부터 다시 청한다`() = runTest {
        givenMarkers(day = today.minusDays(13).toString())
        assertThat(repository.isPromptAllowed(today)).isFalse()

        givenMarkers(day = today.minusDays(14).toString())
        assertThat(repository.isPromptAllowed(today)).isTrue()
    }

    @Test
    fun `온보딩을 마친 날에는 청하지 않고 다음 날부터 청한다`() = runTest {
        givenMarkers(day = null, onboardingDay = today.toString())
        assertThat(repository.isPromptAllowed(today)).isFalse()

        givenMarkers(day = null, onboardingDay = today.minusDays(1).toString())
        assertThat(repository.isPromptAllowed(today)).isTrue()
    }

    @Test
    fun `종결 마커가 박혔으면 간격과 무관하게 청하지 않는다`() = runTest {
        givenMarkers(day = today.minusDays(30).toString(), closed = true)

        assertThat(repository.isPromptAllowed(today)).isFalse()
    }

    @Test
    fun `두 번째 노출은 그 자리에서 종결까지 박는다`() = runTest {
        givenMarkers(day = null)
        repository.markPrompted(today)
        coVerify(exactly = 0) { prefs.setFeedbackPromptClosed() }

        givenMarkers(day = today.minusDays(14).toString())
        repository.markPrompted(today)
        coVerify(exactly = 1) { prefs.setFeedbackPromptClosed() }
        coVerify(exactly = 2) { prefs.setFeedbackPromptDay(today.toString()) }
    }

    @Test
    fun `읽지 못한 생성 스탬프는 건너뛴다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf("2026-09-10T05:00:00.000Z", "언젠가")

        assertThat(repository.createdDays()).hasSize(1)
    }
}
