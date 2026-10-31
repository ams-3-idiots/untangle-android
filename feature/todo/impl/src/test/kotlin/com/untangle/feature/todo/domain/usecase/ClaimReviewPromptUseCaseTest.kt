package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ClaimReviewPromptUseCaseTest {

    private val todoRepository: TodoRepository = mockk(relaxUnitFun = true)
    private val useCase = ClaimReviewPromptUseCase(todoRepository)

    private fun given(prompted: Boolean = false, days: Int = 2) {
        coEvery { todoRepository.isReviewPrompted() } returns prompted
        coEvery { todoRepository.countCompletedDays() } returns days
    }

    @Test
    fun `완료한 날이 2일이면 마커를 박고 청한다`() = runTest {
        given()

        assertThat(useCase()).isTrue()
        coVerify(exactly = 1) { todoRepository.markReviewPrompted() }
    }

    @Test
    fun `완료한 날이 하루뿐이면 마커를 박지 않는다`() = runTest {
        given(days = 1)

        assertThat(useCase()).isFalse()
        coVerify(exactly = 0) { todoRepository.markReviewPrompted() }
    }

    @Test
    fun `이미 청했으면 완료 기록을 읽지 않는다`() = runTest {
        given(prompted = true)

        assertThat(useCase()).isFalse()
        coVerify(exactly = 0) { todoRepository.countCompletedDays() }
        coVerify(exactly = 0) { todoRepository.markReviewPrompted() }
    }
}
