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

/**
 * [CloseRevisitUseCase] — Revisit CTA로 하루 리셋을 확정한다 (#141). 두 쓰기(지난 활성분 보관 →
 * 표시 이력 기록)의 **순서가 계약**이라, 여기서는 값보다 순서와 실패 시의 복구 성질을 고정한다.
 *
 * 순서를 뒤집으면 "이력은 남았는데 지난 할 일은 활성인 채 홈에 섞여 있는" 상태로 굳어 복구 경로가
 * 사라진다 — 그래서 보관이 실패하면 마커도 남지 않아야 한다(다음 진입에서 재시도).
 *
 * (#191) 리셋 계측이 그 계약을 건드리지 않는다는 것도 여기서 고정한다: 대상 조회는 보관 **앞**
 * (일괄 UPDATE는 어떤 행이 바뀌었는지 남기지 않는다), 발화는 마커 **뒤**, 조회가 실패해도 리셋
 * 자체는 끝까지 간다.
 */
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

        // 기준일은 core:common의 논리적 오늘(새벽 4시 경계) — 규칙을 재구현하지 않고 실값과 대조한다.
        val today = logicalTodayKey()
        assertThat(archivedBefore.captured).isEqualTo(today)
        assertThat(markedDay.captured).isEqualTo(today)
        // 둘이 갈리면 "보관한 날"과 "봤다고 기록한 날"이 어긋난다.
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

    // ---- 리셋 계측 (#191) -----------------------------------------------------------------------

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
        // 사용자가 직접 보관한 것과 미뤄져서 보관된 것을 가르는 유일한 표식.
        assertThat(first["reset_date"]).isEqualTo(logicalTodayKey())
        assertThat(first["size_at_creation"]).isEqualTo(90)
        assertThat(first["subtask_count"]).isEqualTo(2)
        assertThat(first["completed_subtasks"]).isEqualTo(1)
        assertThat(first["is_split"]).isEqualTo(true)
        // 리셋 대상은 최상위 행뿐 — parent_id가 채워지면 하위까지 일괄 보관된 것처럼 읽힌다.
        assertThat(first["parent_id"]).isNull()
        assertThat(events.last()["is_split"]).isEqualTo(false)
    }

    @Test
    fun invoke_readingTheResetRowsFails_stillCompletesTheReset() = runTest {
        coEvery { repository.staleActive(any()) } throws IllegalStateException("db down")

        useCase()

        // 로그를 못 남기는 것보다 리셋을 못 끝내는 쪽이 훨씬 나쁘다 — 계약은 그대로 간다.
        coVerifyOrder {
            repository.archiveStaleActive(any())
            repository.setLastRevisitDay(any())
        }
        assertThat(analytics.events).isEmpty()
    }
}
