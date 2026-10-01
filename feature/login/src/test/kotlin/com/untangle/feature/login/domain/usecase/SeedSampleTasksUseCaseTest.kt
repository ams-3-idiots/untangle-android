package com.untangle.feature.login.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.login.domain.model.SampleTask
import com.untangle.feature.login.domain.model.SampleTaskText
import com.untangle.feature.login.domain.repository.SampleTaskRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SeedSampleTasksUseCaseTest {

    private val repository: SampleTaskRepository = mockk(relaxed = true)
    private val useCase = SeedSampleTasksUseCase(repository)

    @Test
    fun `완료 대기를 삽입보다 먼저 기록한다`() = runTest {
        useCase()

        coVerifyOrder {
            repository.armOnboardingCompletion()
            repository.insertSampleTasks(any())
        }
    }

    @Test
    fun `삽입이 실패해도 완료 대기는 기록돼 있다`() = runTest {
        coEvery { repository.insertSampleTasks(any()) } throws IllegalStateException("db")

        runCatching { useCase() }

        coVerify(exactly = 1) { repository.armOnboardingCompletion() }
    }

    @Test
    fun `고정 id 6개를 정해진 순서와 부모·소요 시간·문구 키로 넘긴다`() = runTest {
        val captured = slot<List<SampleTask>>()
        coEvery { repository.insertSampleTasks(capture(captured)) } returns Unit

        useCase()

        val inserted = captured.captured

        assertThat(inserted.map { it.id }).containsExactly(
            "sample-split",
            "sample-split-1",
            "sample-split-2",
            "sample-split-3",
            "sample-reminder",
            "sample-widget",
        ).inOrder()
        assertThat(inserted.map { it.parentId })
            .containsExactly(null, "sample-split", "sample-split", "sample-split", null, null).inOrder()
        assertThat(inserted.map { it.estimatedMinutes })
            .containsExactly(5, null, null, null, 25, 1).inOrder()
        assertThat(inserted.filter { it.memo != null }.map { it.id }).containsExactly("sample-widget")
        assertThat(inserted.map { it.title }).containsExactly(
            SampleTaskText.SPLIT_TITLE,
            SampleTaskText.SPLIT_STEP_1,
            SampleTaskText.SPLIT_STEP_2,
            SampleTaskText.SPLIT_STEP_3,
            SampleTaskText.REMINDER_TITLE,
            SampleTaskText.WIDGET_TITLE,
        ).inOrder()
        assertThat(inserted.last().memo).isEqualTo(SampleTaskText.WIDGET_MEMO)
    }
}
