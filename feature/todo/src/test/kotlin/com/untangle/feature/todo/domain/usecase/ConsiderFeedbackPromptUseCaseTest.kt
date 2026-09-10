package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class ConsiderFeedbackPromptUseCaseTest {

    private val feedback: FeedbackRepository = mockk(relaxUnitFun = true)
    private val useCase = ConsiderFeedbackPromptUseCase(feedback)

    private val today = LocalDate.of(2026, 9, 10)
    private val yesterday = today.minusDays(1)

    private fun givenDays(vararg days: LocalDate, allowed: Boolean = true) {
        coEvery { feedback.createdDays() } returns days.toList()
        coEvery { feedback.isPromptAllowed(today) } returns allowed
    }

    @Test
    fun `그날 첫 생성이고 다른 날의 기록이 있으면 마커를 박고 청한다`() = runTest {
        givenDays(yesterday, today)

        assertThat(useCase(today)).isTrue()
        coVerify(exactly = 1) { feedback.markPrompted(today) }
    }

    @Test
    fun `오늘 두 번째 생성이면 청하지 않는다`() = runTest {
        givenDays(yesterday, today, today)

        assertThat(useCase(today)).isFalse()
        coVerify(exactly = 0) { feedback.markPrompted(any()) }
    }

    @Test
    fun `방문 첫날이면 청하지 않는다`() = runTest {
        givenDays(today)

        assertThat(useCase(today)).isFalse()
        coVerify(exactly = 0) { feedback.markPrompted(any()) }
    }

    @Test
    fun `이미 종결됐거나 재청 간격 전이면 마커를 박지 않는다`() = runTest {
        givenDays(yesterday, today, allowed = false)

        assertThat(useCase(today)).isFalse()
        coVerify(exactly = 0) { feedback.markPrompted(any()) }
    }
}
