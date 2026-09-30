package com.untangle.feature.todo.presentation.revisit

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.usecase.CloseRevisitUseCase
import com.untangle.feature.todo.domain.usecase.ResolveRevisitUseCase
import com.untangle.feature.todo.presentation.ChatAutoOpenGate
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RevisitViewModelTest {

    private val resolveRevisit: ResolveRevisitUseCase = mockk()
    private val closeRevisit: CloseRevisitUseCase = mockk()
    private val analytics = RecordingAnalyticsHelper()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = RevisitViewModel(
        resolveRevisit = resolveRevisit,
        closeRevisit = closeRevisit,
        chatAutoOpenGate = ChatAutoOpenGate(),
        analytics = analytics,
    )

    @Test
    fun `StartToday는 리셋된 행마다 상태 전이 이벤트를 하나씩 남긴다`() = runTest {
        val today = logicalTodayKey()
        coEvery { closeRevisit() } returns listOf(
            todo(
                id = "p1",
                estimatedMinutes = 90,
                subtasks = listOf(
                    subtask(id = "s1", parentId = "p1", isDone = true),
                    subtask(id = "s2", parentId = "p1"),
                ),
            ),
            todo(id = "p2", isSample = true),
        )
        val vm = viewModel()

        vm.handleIntent(RevisitContract.Intent.StartToday)

        val events = analytics.ofType("task_status_changed")
        assertThat(events).hasSize(2)
        val first = events.first()
        assertThat(first["task_id"]).isEqualTo("p1")
        assertThat(first["parent_id"]).isNull()
        assertThat(first["is_sample"]).isEqualTo(false)
        assertThat(first["from"]).isEqualTo("active")
        assertThat(first["to"]).isEqualTo("archived")
        assertThat(first["reset_date"]).isEqualTo(today)
        assertThat(first["subtask_count"]).isEqualTo(2)
        assertThat(first["completed_subtasks"]).isEqualTo(1)
        val second = events.last()
        assertThat(second["task_id"]).isEqualTo("p2")
        assertThat(second["is_sample"]).isEqualTo(true)
        assertThat(second["subtask_count"]).isEqualTo(0)
        assertThat(second["completed_subtasks"]).isEqualTo(0)
    }

    @Test
    fun `리셋된 행이 없으면 이벤트가 나가지 않는다`() = runTest {
        coEvery { closeRevisit() } returns emptyList()
        val vm = viewModel()

        vm.handleIntent(RevisitContract.Intent.StartToday)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `StartToday는 정리가 끝난 뒤 닫고 챗으로 이동한다`() = runTest {
        coEvery { closeRevisit() } returns emptyList()
        val vm = viewModel()
        val effects = collectSideEffects(vm)

        vm.handleIntent(RevisitContract.Intent.StartToday)

        assertThat(vm.uiState.value.phase).isEqualTo(RevisitContract.State.Phase.Skip)
        assertThat(effects).hasSize(1)
        assertThat(effects.single()).isEqualTo(RevisitContract.SideEffect.Navigate(ChatRoute(source = "revisit")))
    }

    private fun TestScope.collectSideEffects(vm: RevisitViewModel): List<RevisitContract.SideEffect> {
        val effects = mutableListOf<RevisitContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
