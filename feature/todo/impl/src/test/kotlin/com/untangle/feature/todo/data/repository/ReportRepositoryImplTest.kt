package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import com.untangle.feature.todo.data.local.TodoPreferencesDataSource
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ReportRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val prefs: TodoPreferencesDataSource = mockk(relaxUnitFun = true)
    private val install: InstallPreferencesDataSource = mockk()
    private val remote: ReportRemoteDataSource = mockk()
    private val repository = ReportRepositoryImpl(
        dao,
        prefs,
        install,
        remote,
        Clock.fixed(Instant.parse("2026-09-10T12:00:00Z"), ZoneOffset.UTC),
    )

    private val today = LocalDate.of(2026, 9, 10)

    private val yesterdayStamp = "2026-09-09T12:00:00.000Z"
    private val todayStamp = "2026-09-10T05:00:00.000Z"

    private fun givenMarkers(day: String?, closed: Boolean = false, seededDay: String? = null) {
        every { prefs.feedbackPromptDay } returns flowOf(day)
        every { prefs.feedbackPromptClosed } returns flowOf(closed)
        every { install.sampleSeededDay } returns flowOf(seededDay)
    }

    @Test
    fun `보낸 본문은 기타 유형에 경로 표식을 붙여 나가고 성공하면 종결된다`() = runTest {
        val sent = slot<ReportRequest>()
        coEvery { remote.submitReport(capture(sent)) } just Runs
        givenMarkers(day = null)

        repository.send(" 문장 ")

        assertThat(sent.captured.reportType).isEqualTo("OTHER")
        assertThat(sent.captured.content).isEqualTo("intent: 문장")
        assertThat(sent.captured.sessionId).isNull()
        assertThat(sent.captured.sessionText).isNull()
        coVerify(exactly = 1) { prefs.setFeedbackPromptClosed() }
    }

    @Test
    fun `공백뿐인 입력은 전송하지 않고 거절한다`() = runTest {
        assertThat(runCatching { repository.send("   ") }.isFailure).isTrue()

        coVerify(exactly = 0) { remote.submitReport(any()) }
        coVerify(exactly = 0) { prefs.setFeedbackPromptClosed() }
    }

    @Test
    fun `아직 띄운 적 없으면 청할 수 있다`() = runTest {
        givenMarkers(day = null)

        assertThat(repository.isAskAllowed()).isTrue()
    }

    @Test
    fun `첫 노출 13일 뒤는 이르고 14일 뒤부터 다시 청한다`() = runTest {
        givenMarkers(day = today.minusDays(13).toString())
        assertThat(repository.isAskAllowed()).isFalse()

        givenMarkers(day = today.minusDays(14).toString())
        assertThat(repository.isAskAllowed()).isTrue()
    }

    @Test
    fun `시드한 날에는 청하지 않고 다음 날부터 청한다`() = runTest {
        givenMarkers(day = null, seededDay = today.toString())
        assertThat(repository.isAskAllowed()).isFalse()

        givenMarkers(day = null, seededDay = today.minusDays(1).toString())
        assertThat(repository.isAskAllowed()).isTrue()
    }

    @Test
    fun `종결 마커가 박혔으면 간격과 무관하게 청하지 않는다`() = runTest {
        givenMarkers(day = today.minusDays(30).toString(), closed = true)

        assertThat(repository.isAskAllowed()).isFalse()
    }

    @Test
    fun `두 번째 노출은 그 자리에서 종결까지 박는다`() = runTest {
        givenMarkers(day = null)
        repository.markAsked()
        coVerify(exactly = 0) { prefs.setFeedbackPromptClosed() }

        givenMarkers(day = today.minusDays(14).toString())
        repository.markAsked()
        coVerify(exactly = 1) { prefs.setFeedbackPromptClosed() }
        coVerify(exactly = 2) { prefs.setFeedbackPromptDay(today.toString()) }
    }

    @Test
    fun `오늘 적은 할 일이 있고 다른 날의 기록이 있으면 참이다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf(yesterdayStamp, todayStamp)

        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isTrue()
    }

    /** 브레인덤프는 한 번의 저장으로 여러 할 일을 쓴다 — 순번을 세면 이 경로가 통째로 걸러진다. */
    @Test
    fun `한 번에 여러 할 일이 저장된 날에도 참이다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf(yesterdayStamp, todayStamp, todayStamp, todayStamp)

        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isTrue()
    }

    @Test
    fun `오늘 적은 할 일이 없으면 거짓이다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf(yesterdayStamp, yesterdayStamp)

        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isFalse()
    }

    @Test
    fun `방문 첫날이면 거짓이다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf(todayStamp, todayStamp)

        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isFalse()
    }

    @Test
    fun `읽지 못한 생성 스탬프는 건너뛴다`() = runTest {
        coEvery { dao.getCreatedAtStamps() } returns listOf(todayStamp, "언젠가")
        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isFalse()

        coEvery { dao.getCreatedAtStamps() } returns listOf(yesterdayStamp, "언젠가", todayStamp)
        assertThat(repository.hasCreatedTodayAndOnAnotherDay()).isTrue()
    }
}
