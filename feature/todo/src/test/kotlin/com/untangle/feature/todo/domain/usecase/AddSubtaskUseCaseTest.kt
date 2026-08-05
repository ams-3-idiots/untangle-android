package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** 하위작업은 체크오프 스텝이라 **자기 estimate를 갖지 않는다**. */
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
