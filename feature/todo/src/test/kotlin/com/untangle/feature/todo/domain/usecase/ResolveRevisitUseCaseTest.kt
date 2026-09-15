package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ResolveRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ResolveRevisitUseCase(repository)

    private val entries = listOf(
        todo(id = "r1", title = "장보기", status = TaskStatus.DONE),
        todo(id = "r2", title = "설거지", status = TaskStatus.ACTIVE),
    )

    @Test
    fun invoke_alreadyShownToday_returnsEmptyList_withoutLookingUpTodos() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns true

        assertThat(useCase()).isEmpty()

        coVerify(exactly = 0) { repository.lastDayTodos() }
    }

    @Test
    fun invoke_notShownToday_returnsTheTodos() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns false
        coEvery { repository.lastDayTodos() } returns entries

        assertThat(useCase()).isEqualTo(entries)
    }

    @Test
    fun invoke_notShownToday_butNothingToShow_returnsEmptyList() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns false
        coEvery { repository.lastDayTodos() } returns emptyList()

        assertThat(useCase()).isEmpty()
    }
}
