package com.untangle.feature.plan.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.domain.model.PlanStatusChange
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
    fun `바뀐 행이 없으면 null을 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns null

        assertThat(repository.setDone("a", DAY, isDone = true)).isNull()
    }

    @Test
    fun `직전 행의 예상 시간 원본과 샘플 여부를 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent("a", any(), any(), any(), any(), any()) } returns
            row("a", estimatedMinutes = 25, isSample = true)
        coEvery { dao.transitionStatusOfPlannedParent("b", any(), any(), any(), any(), any()) } returns
            row("b", estimatedMinutes = null)

        assertThat(repository.setDone("a", DAY, isDone = true)).isEqualTo(PlanStatusChange(25, true))
        assertThat(repository.setDone("b", DAY, isDone = true)).isEqualTo(PlanStatusChange(null, false))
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
        isSample: Boolean = false,
    ) = TaskEntity(
        id = id,
        title = id,
        estimatedMinutes = estimatedMinutes,
        plannedFor = "2026-10-05",
        status = status,
        sortOrder = 1024,
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T00:00:00.000Z",
        isSample = isSample,
    )
}
