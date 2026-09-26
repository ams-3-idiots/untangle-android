package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CheckFeedbackDueUseCaseTest {

    private val feedback: FeedbackRepository = mockk(relaxUnitFun = true)
    private val useCase = CheckFeedbackDueUseCase(feedback)

    private fun given(allowed: Boolean = true, created: Boolean = true) {
        coEvery { feedback.isAskAllowed() } returns allowed
        coEvery { feedback.hasCreatedTodayAndOnAnotherDay() } returns created
    }

    @Test
    fun `오늘 적은 할 일이 있고 다른 날의 기록이 있으면 마커를 박고 청한다`() = runTest {
        given()

        assertThat(useCase()).isTrue()
        coVerify(exactly = 1) { feedback.markAsked() }
    }

    @Test
    fun `생성 이력 조건을 채우지 못하면 청하지 않는다`() = runTest {
        given(created = false)

        assertThat(useCase()).isFalse()
        coVerify(exactly = 0) { feedback.markAsked() }
    }

    @Test
    fun `이미 종결됐거나 재청 간격 전이면 생성 이력을 읽지 않고 마커도 박지 않는다`() = runTest {
        given(allowed = false)

        assertThat(useCase()).isFalse()
        coVerify(exactly = 0) { feedback.markAsked() }
        coVerify(exactly = 0) { feedback.hasCreatedTodayAndOnAnotherDay() }
    }
}
