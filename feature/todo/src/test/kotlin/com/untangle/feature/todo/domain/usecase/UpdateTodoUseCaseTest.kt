package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * 빈 제목은 **early return** — 편집 중 필드를 비워도 저장된 이름이 남아야 한다. 부분 편집이
 * title/memo/estimate만 보내는 이유는 저장된 importance가 편집에서 살아남아야 하기 때문.
 */
class UpdateTodoUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val useCase = UpdateTodoUseCase(repository)

    @Test
    fun invoke_blankTitle_earlyReturns_neverCallsRepository() = runTest {
        useCase(id = "id1", title = "   ", memo = "메모", estimatedMinutes = 5)

        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun invoke_trimsTitle_andPersists() = runTest {
        useCase(id = "id1", title = "  새 제목  ", memo = null, estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.updateDetails(
                id = "id1",
                title = "새 제목",
                memo = null,
                estimatedMinutes = null,
            )
        }
    }

    @Test
    fun invoke_blankMemo_normalisedToNull() = runTest {
        useCase(id = "id1", title = "제목", memo = "   ", estimatedMinutes = null)

        coVerify(exactly = 1) {
            repository.updateDetails(id = any(), title = any(), memo = null, estimatedMinutes = any())
        }
    }

    @Test
    fun invoke_nonBlankMemo_trimmed_andPassesEstimate() = runTest {
        useCase(id = "id1", title = "제목", memo = "  메모  ", estimatedMinutes = 30)

        coVerify(exactly = 1) {
            repository.updateDetails(
                id = "id1",
                title = "제목",
                memo = "메모",
                estimatedMinutes = 30,
            )
        }
    }
}
