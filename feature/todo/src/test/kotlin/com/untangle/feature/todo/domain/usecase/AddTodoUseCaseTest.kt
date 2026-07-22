package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [AddTodoUseCase]: title.trim(), blank-memo → null normalisation, and delegation to
 * [TodoRepository.add] returning the generated id. **No importance argument since #138** (우선순위 UI
 * 은퇴 — the stored value is fixed inside the repository, see `TodoRepositoryImplTest`). The
 * repository is a mockk; args are checked with `coVerify`.
 */
class AddTodoUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = AddTodoUseCase(repository)

    @Test
    fun invoke_trimsTitle_returnsGeneratedId() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"

        val id = useCase(title = "  우유 사기  ", estimatedMinutes = 15)

        assertThat(id).isEqualTo("new-id")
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
}
