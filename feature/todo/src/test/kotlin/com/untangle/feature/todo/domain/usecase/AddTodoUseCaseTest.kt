package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [AddTodoUseCase]: title.trim(), importance default LOW (#99/#100), blank-memo → null
 * normalisation, and delegation to [TodoRepository.add] returning the generated id. The repository
 * is a mockk; args are checked with `coVerify`.
 */
class AddTodoUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = AddTodoUseCase(repository)

    @Test
    fun invoke_trimsTitle_defaultsImportanceLow_returnsGeneratedId() = runTest {
        coEvery { repository.add(any(), any(), any(), any(), any()) } returns "new-id"

        val id = useCase(title = "  우유 사기  ", estimatedMinutes = 15)

        assertThat(id).isEqualTo("new-id")
        coVerify(exactly = 1) {
            repository.add(
                title = "우유 사기",
                importance = Importance.LOW,
                estimatedMinutes = 15,
                parentId = null,
                memo = null,
            )
        }
    }

    @Test
    fun invoke_explicitImportance_passedThrough() = runTest {
        coEvery { repository.add(any(), any(), any(), any(), any()) } returns "id"

        useCase(title = "설거지", importance = Importance.HIGH, estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.add(
                title = "설거지",
                importance = Importance.HIGH,
                estimatedMinutes = null,
                parentId = null,
                memo = null,
            )
        }
    }

    @Test
    fun invoke_blankMemo_normalisedToNull() = runTest {
        coEvery { repository.add(any(), any(), any(), any(), any()) } returns "id"

        useCase(title = "할 일", estimatedMinutes = null, memo = "   ")

        coVerify(exactly = 1) { repository.add(any(), any(), any(), any(), memo = null) }
    }

    @Test
    fun invoke_nonBlankMemo_trimmed() = runTest {
        coEvery { repository.add(any(), any(), any(), any(), any()) } returns "id"

        useCase(title = "할 일", estimatedMinutes = null, memo = "  분리수거  ")

        coVerify(exactly = 1) { repository.add(any(), any(), any(), any(), memo = "분리수거") }
    }
}
