package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CloseRevisitUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)
    private val useCase = CloseRevisitUseCase(repository)

    @Test
    fun invoke_archivesStaleActiveBeforeRecordingTheMarker_andReturnsTheArchivedSnapshot() = runTest {
        val archived = listOf(todo(id = "p1"), todo(id = "p2"))
        coEvery { repository.archiveStaleActive() } returns archived

        assertThat(useCase()).isEqualTo(archived)

        coVerifyOrder {
            repository.archiveStaleActive()
            repository.markRevisitShownToday()
        }
    }

    @Test
    fun invoke_archiveFails_markerIsNotWritten_andTheFailurePropagates() = runTest {
        val boom = IllegalStateException("db down")
        coEvery { repository.archiveStaleActive() } throws boom

        val thrown = runCatching { useCase() }.exceptionOrNull()

        assertThat(thrown).isSameInstanceAs(boom)
        // 마커가 없어야 다음 진입에서 Revisit이 다시 뜨고 보관을 재시도한다(복구 경로).
        coVerify(exactly = 0) { repository.markRevisitShownToday() }
    }
}
