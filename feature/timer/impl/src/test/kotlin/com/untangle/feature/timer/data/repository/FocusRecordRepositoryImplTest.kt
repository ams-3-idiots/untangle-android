package com.untangle.feature.timer.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.model.TimerMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import com.untangle.core.analytics.event.api.AnalyticsHelper
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.Instant

class FocusRecordRepositoryImplTest {

    private val focusRecordDao: FocusRecordDao = mockk(relaxUnitFun = true)
    private val taskDao: TaskDao = mockk(relaxUnitFun = true)
    private val transactions: TransactionRunner = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val repository = FocusRecordRepositoryImpl(focusRecordDao, taskDao, transactions, analytics)

    @Before
    fun runTransactionsInline() {
        coEvery { transactions.run<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
    }

    @Test
    fun `구간 행과 누적 갱신이 함께 일어난다`() = runTest {
        val entity = slot<FocusRecordEntity>()
        coEvery { focusRecordDao.insert(capture(entity)) } returns Unit

        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 1500))

        verify(exactly = 1) { analytics.logEvent("focus_record_saved", match { it["record_id"] == entity.captured.id && it["focused_seconds"] == 1500 && it["session_id"] == "sess-1" && it["is_sample"] == false }) }
        assertThat(entity.captured.taskId).isEqualTo("t1")
        assertThat(entity.captured.rootTaskId).isEqualTo("t1")
        assertThat(entity.captured.seconds).isEqualTo(1500)
        assertThat(entity.captured.sessionId).isEqualTo("sess-1")
        coVerify(exactly = 1) { taskDao.addFocusedSeconds("t1", 1500, any()) }
    }

    @Test
    fun `샘플 기록은 저장 이벤트에 is_sample true를 싣는다`() = runTest {
        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 1500, isSample = true))

        verify(exactly = 1) { analytics.logEvent("focus_record_saved", match { it["is_sample"] == true }) }
    }

    @Test
    fun `하위 작업에 귀속되면 부모 누적도 같은 값만큼 오른다`() = runTest {
        repository.save(record(taskId = "s1", rootTaskId = "t1", seconds = 900))

        coVerify(exactly = 1) { taskDao.addFocusedSeconds("s1", 900, any()) }
        coVerify(exactly = 1) { taskDao.addFocusedSeconds("t1", 900, any()) }
    }

    @Test
    fun `할 일 자신에 귀속되면 누적 갱신은 한 번뿐이다`() = runTest {
        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 900))

        coVerify(exactly = 1) { taskDao.addFocusedSeconds(any(), any(), any()) }
    }

    @Test
    fun `트랜잭션이 블록을 실행하지 않으면 아무것도 쓰이지 않는다`() = runTest {
        coEvery { transactions.run<Any?>(any()) } throws IllegalStateException("트랜잭션 실패")

        runCatching { repository.save(record(taskId = "s1", rootTaskId = "t1", seconds = 900)) }

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        coVerify(exactly = 0) { focusRecordDao.insert(any()) }
        coVerify(exactly = 0) { taskDao.addFocusedSeconds(any(), any(), any()) }
    }

    @Test
    fun `시각은 tasks 시각 컬럼 포맷으로 쓴다`() = runTest {
        val entity = slot<FocusRecordEntity>()
        val updatedAt = slot<String>()
        coEvery { focusRecordDao.insert(capture(entity)) } returns Unit
        coEvery { taskDao.addFocusedSeconds(any(), any(), capture(updatedAt)) } returns Unit

        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 60))

        val isoMillis = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z"""
        assertThat(entity.captured.startedAt).isEqualTo("2026-09-16T09:00:00.000Z")
        assertThat(entity.captured.endedAt).isEqualTo("2026-09-16T09:25:00.000Z")
        assertThat(entity.captured.createdAt).matches(isoMillis)
        assertThat(updatedAt.captured).isEqualTo(entity.captured.createdAt)
    }

    @Test
    fun `포모 구간은 pomodoro로 쓰고 행 id는 매번 새로 발급한다`() = runTest {
        val ids = mutableListOf<FocusRecordEntity>()
        coEvery { focusRecordDao.insert(capture(ids)) } returns Unit

        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 60))
        repository.save(record(taskId = "t1", rootTaskId = "t1", seconds = 60))

        assertThat(ids.map { it.mode }).containsExactly("pomodoro", "pomodoro")
        assertThat(ids[0].id).isNotEqualTo(ids[1].id)
    }

    @Test
    fun `휴식 구간은 저장할 수 없다`() = runTest {
        val rest = record(taskId = "t1", rootTaskId = "t1", seconds = 60).copy(mode = TimerMode.BREAK)

        assertThat(runCatching { repository.save(rest) }.isFailure).isTrue()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        coVerify(exactly = 0) { focusRecordDao.insert(any()) }
    }

    private fun record(taskId: String, rootTaskId: String, seconds: Int, isSample: Boolean = false) = FocusRecord(
        taskId = taskId,
        rootTaskId = rootTaskId,
        startedAt = Instant.parse("2026-09-16T09:00:00Z"),
        endedAt = Instant.parse("2026-09-16T09:25:00Z"),
        seconds = seconds,
        mode = TimerMode.POMODORO,
        sessionId = "sess-1",
        isSample = isSample,
    )
}
