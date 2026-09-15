package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.revisitEntry
import com.untangle.feature.todo.revisitRecord
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ResolveRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>()
    private val useCase = ResolveRevisitUseCase(repository)

    private val record = revisitRecord(
        entries = listOf(
            revisitEntry(title = "장보기", isDone = true),
            revisitEntry(title = "설거지", isDone = false),
        ),
    )

    @Test
    fun invoke_alreadyShownToday_returnsNull_withoutLookingUpTheRecord() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns true

        assertThat(useCase()).isNull()

        coVerify(exactly = 0) { repository.lastDayRecord() }
    }

    @Test
    fun invoke_notShownToday_returnsTheRecord() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns false
        coEvery { repository.lastDayRecord() } returns record

        assertThat(useCase()).isEqualTo(record)
    }

    @Test
    fun invoke_notShownToday_butNothingToShow_returnsNull() = runTest {
        coEvery { repository.wasRevisitShownToday() } returns false
        coEvery { repository.lastDayRecord() } returns null

        assertThat(useCase()).isNull()
    }
}
