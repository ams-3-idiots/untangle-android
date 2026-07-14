package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [ToggleTodoUseCase]: `currentlyDone` true → back to [TaskStatus.ACTIVE] (완료 uncheck, REQ-TD-3);
 * false → [TaskStatus.DONE]. The [com.untangle.feature.todo.domain.model.todo.Todo] overload derives
 * `currentlyDone` as `status == DONE` and delegates to the `(id, currentlyDone)` overload — so an
 * ARCHIVED todo (status != DONE) completes rather than reactivates.
 */
class ToggleTodoUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val useCase = ToggleTodoUseCase(repository)

    // ---- (id, currentlyDone) overload ----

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

    // ---- Todo overload (status -> boolean) ----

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
        // currentlyDone = (ARCHIVED == DONE) == false -> completes to DONE.
        useCase(todo(id = "arch-1", status = TaskStatus.ARCHIVED))
        coVerify(exactly = 1) { repository.setStatus("arch-1", TaskStatus.DONE) }
    }
}
