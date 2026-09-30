package com.untangle.feature.todo.presentation.archive

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.ObserveArchivedUseCase
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ArchiveViewModelTest {
    private val repository = mockk<TodoRepository>()
    private val analytics = RecordingAnalyticsHelper()
    private val archived = todo(id = "archived", status = TaskStatus.ARCHIVED)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { repository.observeArchived() } returns flowOf(listOf(archived))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = ArchiveViewModel(ObserveArchivedUseCase(repository), repository, analytics)

    @Test
    fun `복원 성공 후에만 재계획 전이와 성공 안내가 나간다`() = runTest {
        val written = CompletableDeferred<Boolean>()
        coEvery { repository.restore("archived") } coAnswers { written.await() }
        val vm = viewModel()

        vm.sideEffect.test {
            vm.handleIntent(ArchiveContract.Intent.Restore(archived))
            assertThat(analytics.events).isEmpty()
            expectNoEvents()

            written.complete(true)
            yield()

            assertThat(analytics.single("task_status_changed")).containsAtLeast(
                "task_id", "archived",
                "is_sample", false,
                "from", "archived",
                "to", "active",
                "source", "archive_restore",
            )
            assertThat(analytics.single("task_status_changed")["is_split"]).isNull()
            assertThat(awaitItem()).isInstanceOf(ArchiveContract.SideEffect.ShowMessage::class.java)
        }
    }

    @Test
    fun `변경 행이 없는 복원은 전이와 성공 안내를 남기지 않는다`() = runTest {
        coEvery { repository.restore("archived") } returns false
        val vm = viewModel()

        vm.sideEffect.test {
            vm.handleIntent(ArchiveContract.Intent.Restore(archived))
            advanceUntilIdle()

            assertThat(analytics.events).isEmpty()
            expectNoEvents()
        }
    }

    @Test
    fun `낡은 보관함 행을 다시 복원해도 성공은 한 번만 기록한다`() = runTest {
        coEvery { repository.restore("archived") } returnsMany listOf(true, false)
        val vm = viewModel()

        vm.sideEffect.test {
            vm.handleIntent(ArchiveContract.Intent.Restore(archived))
            assertThat(awaitItem()).isInstanceOf(ArchiveContract.SideEffect.ShowMessage::class.java)

            vm.handleIntent(ArchiveContract.Intent.Restore(archived))
            advanceUntilIdle()

            assertThat(analytics.ofType("task_status_changed")).hasSize(1)
            expectNoEvents()
        }
    }

    @Test
    fun `복원 실패에는 전이와 성공 안내가 없다`() {
        coEvery { repository.restore("archived") } throws IllegalStateException("restore failed")

        assertThrows(IllegalStateException::class.java) {
            runTest {
                val vm = viewModel()
                vm.sideEffect.test {
                    vm.handleIntent(ArchiveContract.Intent.Restore(archived))
                    advanceUntilIdle()
                    expectNoEvents()
                }
            }
        }

        assertThat(analytics.events).isEmpty()
    }
}
