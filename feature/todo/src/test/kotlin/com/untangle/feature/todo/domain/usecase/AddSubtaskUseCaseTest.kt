package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [AddSubtaskUseCase]: a subtask is a check-off step — **never with its own estimate**, inserted
 * under the given parentId with a trimmed title (importance is no longer passed by anyone since
 * #138). Repository `add` returns a String id which the use case discards.
 */
class AddSubtaskUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = AddSubtaskUseCase(repository)

    @Test
    fun invoke_nullEstimate_trimsTitle_underParent() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "sub-id"

        useCase(parentId = "parent-1", title = "  1단계 하기  ")

        coVerify(exactly = 1) {
            repository.add(
                title = "1단계 하기",
                estimatedMinutes = null,
                parentId = "parent-1",
                memo = null,
            )
        }
    }
}
