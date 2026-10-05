package com.untangle.feature.plan.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val DAY = LocalDate.of(2026, 10, 5)
private const val NOW_ISO = "2026-10-05T03:00:00.000Z"

class PlanRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val clock = Clock.fixed(Instant.parse("2026-10-05T03:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val repository = PlanRepositoryImpl(dao, clock)

    @Test
    fun `오늘은 시계가 가리키는 날짜다`() {
        assertThat(repository.today()).isEqualTo(DAY)
    }

    @Test
    fun `하루를 읽을 때 그 날짜 키로 조회만 하고 어떤 쓰기도 하지 않는다`() = runTest {
        every { dao.observePlanDay("2026-10-05") } returns flowOf(listOf(row("a", estimatedMinutes = null)))

        val tasks = repository.observeDay(DAY).first()

        assertThat(tasks.single().id).isEqualTo("a")
        assertThat(tasks.single().estimatedMinutes).isNull()
        verify(exactly = 1) { dao.observePlanDay("2026-10-05") }
        confirmVerified(dao)
    }

    @Test
    fun `날짜 줄의 점은 범위 양끝 날짜 키로 조회해 날짜 집합으로 돌려준다`() = runTest {
        every { dao.observeDaysWithParents("2026-10-05", "2026-10-11") } returns flowOf(listOf("2026-10-05", "2026-10-07"))

        val days = repository.observeDaysWithTasks(DAY, DAY.plusDays(6)).first()

        assertThat(days).containsExactly(DAY, DAY.plusDays(2))
        verify(exactly = 1) { dao.observeDaysWithParents("2026-10-05", "2026-10-11") }
        confirmVerified(dao)
    }

    @Test
    fun `날짜로 읽을 수 없는 문자열은 점에서 버린다`() = runTest {
        every { dao.observeDaysWithParents(any(), any()) } returns flowOf(listOf("2026-10-05", "garbage", ""))

        assertThat(repository.observeDaysWithTasks(DAY, DAY.plusDays(6)).first()).containsExactly(DAY)
    }

    @Test
    fun `체크는 active에서 done으로 바꾸고 완료 시각과 수정 시각에 같은 now를 쓴다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a")

        repository.setDone("a", DAY, isDone = true)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(
                id = "a",
                day = "2026-10-05",
                from = "active",
                to = "done",
                completedAt = NOW_ISO,
                updatedAt = NOW_ISO,
            )
        }
        confirmVerified(dao)
    }

    @Test
    fun `되돌리기는 done에서 active로 바꾸고 완료 시각을 비운다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a", status = "done")

        repository.setDone("a", DAY, isDone = false)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(
                id = "a",
                day = "2026-10-05",
                from = "done",
                to = "active",
                completedAt = null,
                updatedAt = NOW_ISO,
            )
        }
        confirmVerified(dao)
    }

    @Test
    fun `날짜는 오늘이 아니라 넘긴 plannedFor로 건다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns null

        repository.setDone("a", DAY.minusDays(1), isDone = true)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(id = "a", day = "2026-10-04", from = any(), to = any(), completedAt = any(), updatedAt = any())
        }
    }

    @Test
    fun `바뀐 행이 없으면 false를 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns null

        assertThat(repository.setDone("a", DAY, isDone = true)).isFalse()
    }

    @Test
    fun `전이된 행이 있으면 true를 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a")

        assertThat(repository.setDone("a", DAY, isDone = true)).isTrue()
    }

    @Test
    fun `쓰기 실패는 삼키지 않고 던진다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } throws IllegalStateException("disk")

        val error = runCatching { repository.setDone("a", DAY, isDone = true) }.exceptionOrNull()

        assertThat(error).isInstanceOf(IllegalStateException::class.java)
    }

    private fun row(
        id: String,
        status: String = "active",
        estimatedMinutes: Int? = null,
    ) = TaskEntity(
        id = id,
        title = id,
        estimatedMinutes = estimatedMinutes,
        plannedFor = "2026-10-05",
        status = status,
        sortOrder = 1024,
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T00:00:00.000Z",
    )
}
