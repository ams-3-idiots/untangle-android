package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** ARCHIVED는 `status != DONE`이라 되살아나는 게 아니라 완료된다. */
class ToggleTodoUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true).also { coEvery { it.setStatus(any(), any()) } returns false }
    private val useCase = ToggleTodoUseCase(repository)

    @Test
    fun invoke_currentlyDone_setsActive() = runTest {
        useCase(id = "id1", currentlyDone = true)
        coVerify(exactly = 1) { repository.setStatus("id1", TaskStatus.ACTIVE) }
    }

    @Test
    fun invoke_currentlyNotDone_setsDone() = runTest {
        useCase(id = "id1", currentlyDone = false)
        coVerify(exactly = 1) { repository.setStatus("id1", TaskStatus.DONE) }
    }

    @Test
    fun invoke_doneTodo_reactivatesToActive() = runTest {
        useCase(todo(id = "done-1", status = TaskStatus.DONE))
        coVerify(exactly = 1) { repository.setStatus("done-1", TaskStatus.ACTIVE) }
    }

    @Test
    fun invoke_activeTodo_completesToDone() = runTest {
        useCase(todo(id = "active-1", status = TaskStatus.ACTIVE))
        coVerify(exactly = 1) { repository.setStatus("active-1", TaskStatus.DONE) }
    }

    @Test
    fun invoke_archivedTodo_isNotDone_soCompletesToDone() = runTest {
        useCase(todo(id = "arch-1", status = TaskStatus.ARCHIVED))
        coVerify(exactly = 1) { repository.setStatus("arch-1", TaskStatus.DONE) }
    }
}
