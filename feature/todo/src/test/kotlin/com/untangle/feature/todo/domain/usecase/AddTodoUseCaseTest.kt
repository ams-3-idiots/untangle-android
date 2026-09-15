package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** importance 인자가 없다 — 저장값은 repository 안에서 고정된다(`TodoRepositoryImplTest` 참조). */
class AddTodoUseCaseTest {

    private val repository = mockk<TodoRepository>()

    private val clock = Clock.fixed(
        LocalDateTime.of(2026, 9, 9, 10, 0).atZone(ZoneId.systemDefault()).toInstant(),
        ZoneId.systemDefault(),
    )
    private val useCase = AddTodoUseCase(repository, SetTodoReminderUseCase(repository, clock))

    @Test
    fun invoke_trimsTitle() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"

        useCase(title = "  우유 사기  ", estimatedMinutes = 15)

        coVerify(exactly = 1) {
            repository.add(
                title = "우유 사기",
                estimatedMinutes = 15,
                parentId = null,
                memo = null,
            )
        }
    }

    @Test
    fun invoke_topLevelInsert_neverPassesParentId() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "id"

        useCase(title = "설거지", estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.add(
                title = "설거지",
                estimatedMinutes = null,
                parentId = null,
                memo = null,
            )
        }
    }

    @Test
    fun invoke_blankMemo_normalisedToNull() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "id"

        useCase(title = "할 일", estimatedMinutes = null, memo = "   ")

        coVerify(exactly = 1) { repository.add(any(), any(), any(), memo = null) }
    }

    @Test
    fun invoke_nonBlankMemo_trimmed() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "id"

        useCase(title = "할 일", estimatedMinutes = null, memo = "  분리수거  ")

        coVerify(exactly = 1) { repository.add(any(), any(), any(), memo = "분리수거") }
    }

    @Test
    fun invoke_pastReminder_isRejected_andNeverSaved() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"

        val rejected = useCase(title = "할 일", estimatedMinutes = null, remindAt = LocalTime.of(9, 0))

        assertThat(rejected).isTrue()
        coVerify(exactly = 1) { repository.add(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }
}
