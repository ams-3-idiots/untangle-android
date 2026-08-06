package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class CloseRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val analytics = RecordingAnalyticsHelper()
    private val useCase = CloseRevisitUseCase(repository, analytics)

    @Before
    fun setUp() {
        coEvery { repository.staleActive(any()) } returns emptyList()
    }

    @Test
    fun invoke_archivesStaleActiveBeforeRecordingTheMarker() = runTest {
        useCase()

        coVerifyOrder {
            repository.archiveStaleActive(any())
            repository.setLastRevisitDay(any())
        }
    }

    @Test
    fun invoke_readsTheResetRowsBeforeArchivingThem() = runTest {
        useCase()

        // 보관 뒤에 읽으면 대상이 이미 archived라 조회 결과가 비고, 미룸이 통째로 기록되지 않는다.
        coVerifyOrder {
            repository.staleActive(any())
            repository.archiveStaleActive(any())
        }
    }

    @Test
    fun invoke_bothStepsUseTheSameLogicalToday() = runTest {
        val archivedBefore = slot<String>()
        val markedDay = slot<String>()
        coEvery { repository.archiveStaleActive(capture(archivedBefore)) } returns Unit
        coEvery { repository.setLastRevisitDay(capture(markedDay)) } returns Unit

        useCase()

        val today = logicalTodayKey()
        assertThat(archivedBefore.captured).isEqualTo(today)
        assertThat(markedDay.captured).isEqualTo(today)
        assertThat(archivedBefore.captured).isEqualTo(markedDay.captured)
    }

    @Test
    fun invoke_archiveFails_markerIsNotWritten_andTheFailurePropagates() = runTest {
        val boom = IllegalStateException("db down")
        coEvery { repository.archiveStaleActive(any()) } throws boom

        val thrown = runCatching { useCase() }.exceptionOrNull()

        assertThat(thrown).isSameInstanceAs(boom)
        // 마커가 없어야 다음 진입에서 Revisit이 다시 뜨고 보관을 재시도한다(복구 경로).
        coVerify(exactly = 0) { repository.setLastRevisitDay(any()) }
    }

    @Test
    fun invoke_logsOneStatusChangePerResetRow_markedWithTheResetDate() = runTest {
        coEvery { repository.staleActive(any()) } returns listOf(
            todo(
                id = "p1",
                estimatedMinutes = 90,
                subtasks = listOf(
                    subtask(id = "s1", parentId = "p1", isDone = true),
                    subtask(id = "s2", parentId = "p1"),
                ),
            ),
            todo(id = "p2"),
        )

        useCase()

        val events = analytics.ofType("task_status_changed")
        assertThat(events).hasSize(2)
        val first = events.first()
        assertThat(first["task_id"]).isEqualTo("p1")
        assertThat(first["from"]).isEqualTo("active")
        assertThat(first["to"]).isEqualTo("archived")
        assertThat(first["reset_date"]).isEqualTo(logicalTodayKey())
        assertThat(first["size_at_creation"]).isEqualTo(90)
        assertThat(first["subtask_count"]).isEqualTo(2)
        assertThat(first["completed_subtasks"]).isEqualTo(1)
        assertThat(first["is_split"]).isEqualTo(true)
        assertThat(first["parent_id"]).isNull()
        assertThat(events.last()["is_split"]).isEqualTo(false)
    }

    @Test
    fun invoke_readingTheResetRowsFails_stillCompletesTheReset() = runTest {
        coEvery { repository.staleActive(any()) } throws IllegalStateException("db down")

        useCase()

        // 로그를 못 남기는 것보다 리셋을 못 끝내는 쪽이 훨씬 나쁘다.
        coVerifyOrder {
            repository.archiveStaleActive(any())
            repository.setLastRevisitDay(any())
        }
        assertThat(analytics.events).isEmpty()
    }
}
