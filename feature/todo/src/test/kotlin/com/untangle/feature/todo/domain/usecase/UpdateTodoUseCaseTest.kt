package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.model.Importance
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [UpdateTodoUseCase]: a blank (trimmed-empty) title is an **early return** — the repository is
 * never touched (a todo keeps its last real name while the field is cleared mid-edit). Otherwise
 * title is trimmed, memo blank→null normalised, and the partial edit delegates to
 * [TodoRepository.updateDetails]. Repository is a mockk with `relaxUnitFun` (updateDetails → Unit).
 */
class UpdateTodoUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val useCase = UpdateTodoUseCase(repository)

    @Test
    fun invoke_blankTitle_earlyReturns_neverCallsRepository() = runTest {
        useCase(id = "id1", title = "   ", memo = "메모", importance = Importance.HIGH, estimatedMinutes = 5)

        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any(), any()) }
    }

    @Test
    fun invoke_trimsTitle_andPersists() = runTest {
        useCase(id = "id1", title = "  새 제목  ", memo = null, importance = Importance.MEDIUM, estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.updateDetails(
                id = "id1",
                title = "새 제목",
                memo = null,
                importance = Importance.MEDIUM,
                estimatedMinutes = null,
            )
        }
    }

    @Test
    fun invoke_blankMemo_normalisedToNull() = runTest {
        useCase(id = "id1", title = "제목", memo = "   ", importance = Importance.LOW, estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.updateDetails(id = any(), title = any(), memo = null, importance = any(), estimatedMinutes = any())
        }
    }

    @Test
    fun invoke_nonBlankMemo_trimmed_andPassesImportanceAndEstimate() = runTest {
        useCase(id = "id1", title = "제목", memo = "  메모  ", importance = Importance.HIGH, estimatedMinutes = 30)

        coVerify(exactly = 1) {
            repository.updateDetails(
                id = "id1",
                title = "제목",
                memo = "메모",
                importance = Importance.HIGH,
                estimatedMinutes = 30,
            )
        }
    }
}
