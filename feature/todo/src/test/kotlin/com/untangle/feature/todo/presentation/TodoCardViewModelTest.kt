package com.untangle.feature.todo.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodoCardViewModelTest {

    private val todoRepository = mockk<TodoRepository>(relaxed = true)
    private val toggleTodo = mockk<ToggleTodoUseCase>(relaxed = true)
    private val cardState = MutableStateFlow(HomeCardState.Derived)
    private val analytics = RecordingAnalyticsHelper()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // relaxed 목은 String? 에 "" 를 돌려줘 부모가 완료된 것으로 읽힌다 — 기본은 "부모 완료 없음".
        coEvery { toggleTodo(any<String>(), any()) } returns null
        coEvery { toggleTodo(any<Todo>()) } returns null
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `완료하면 다음이 지금이 되고 다음은 비워진다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 화면이 들고 있던 다음이 지금이 되고, 새 다음은 다음 방출에서 파생된다.
        coVerify(exactly = 1) { todoRepository.setNowNext("p2", null, null) }
        coVerify(exactly = 1) { toggleTodo(match<Todo> { it.id == "p1" }) }
    }

    @Test
    fun `다음이 없을 때 완료하면 지금도 비워져 다음 방출에서 파생된다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        coVerify(exactly = 1) { todoRepository.setNowNext(null, null, null) }
    }

    @Test
    fun `하위 작업이 지금이면 그 하위 행을 쓴다`() = runTest {
        val parent = todo(id = "p1", subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(parent)

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 부모를 쓰면 하위 하나를 끝낸 것이 할 일 전체를 끝낸 것이 된다.
        coVerify(exactly = 1) { toggleTodo("s1", currentlyDone = false) }
        coVerify(exactly = 0) { toggleTodo(any<Todo>()) }
    }

    @Test
    fun `마지막 하위를 완료해 부모까지 완료되면 부모의 완료 이벤트도 전이 전 값으로 찍는다`() = runTest {
        val parent = todo(id = "p1", estimatedMinutes = 30, subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(parent)
        coEvery { toggleTodo("s1", currentlyDone = false) } returns "p1"

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        val events = analytics.ofType("task_status_changed")
        assertThat(events.map { it["task_id"] }).containsExactly("s1", "p1").inOrder()
        val parentEvent = events.last()
        assertThat(parentEvent["from"]).isEqualTo("active")
        assertThat(parentEvent["to"]).isEqualTo("done")
        assertThat(parentEvent["subtask_count"]).isEqualTo(1)
    }

    @Test
    fun `Room 쓰기가 실패하면 덮어쓰기 값이 직전 값으로 돌아간다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(
            nowActionId = "p1",
            nextActionId = "p2",
            nextOrigin = NextOrigin.SENT_BACK,
        )
        coEvery { toggleTodo(any<Todo>()) } throws RuntimeException("write failed")
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.CompleteNow)

        // 되돌리지 않으면 완료되지 않은 행동이 다음 자리로 밀린 채 남는다.
        coVerify(exactly = 1) { todoRepository.setNowNext("p1", "p2", NextOrigin.SENT_BACK) }
    }

    @Test
    fun `교환하면 두 id가 바뀌고 출처가 뒤로 보냄이다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        coVerify(exactly = 1) { todoRepository.setNowNext("p2", "p1", NextOrigin.SENT_BACK) }
    }

    @Test
    fun `다음이 없으면 교환을 받지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"))

        vm.handleIntent(TodoContract.Intent.SwapNowNext)

        coVerify(exactly = 0) { todoRepository.setNowNext(any(), any(), any()) }
    }

    @Test
    fun `고르기는 지금을 건드리지 않는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"), todo(id = "p3"))

        vm.handleIntent(TodoContract.Intent.PickNext("p3"))

        // 저장된 지금이 비어 있으면 비운 채로 다시 쓴다 — 화면이 파생으로 들고 있던 값을 적으면
        // 고르기가 지금까지 고정해 버린다.
        coVerify(exactly = 1) { todoRepository.setNowNext(null, "p3", NextOrigin.PICKED) }
    }

    @Test
    fun `저장된 지금이 있으면 고르기가 그 값을 그대로 다시 쓴다`() = runTest {
        cardState.value = HomeCardState.Derived.copy(nowActionId = "p2")
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"), todo(id = "p3"))

        vm.handleIntent(TodoContract.Intent.PickNext("p3"))

        coVerify(exactly = 1) { todoRepository.setNowNext("p2", "p3", NextOrigin.PICKED) }
    }

    @Test
    fun `고른 행동이 지금과 같으면 쓰지 않고 시트만 닫는다`() = runTest {
        val vm = viewModel(todo(id = "p1"), todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        vm.handleIntent(TodoContract.Intent.PickNext("p1"))

        coVerify(exactly = 0) { todoRepository.setNowNext(any(), any(), any()) }
        assertThat(vm.uiState.value.pick).isNull()
    }

    @Test
    fun `시트는 세트를 펼치거나 단독을 고르고 둘 중 하나만 남는다`() = runTest {
        val set = todo(id = "p1", subtasks = listOf(subtask(id = "s1", parentId = "p1")))
        val vm = viewModel(set, todo(id = "p2"))
        vm.handleIntent(TodoContract.Intent.OpenPickSheet)

        vm.handleIntent(TodoContract.Intent.SelectPickRow("p1"))
        assertThat(vm.uiState.value.pick?.expandedSetId).isEqualTo("p1")
        assertThat(vm.uiState.value.pick?.selectedSingleId).isNull()

        vm.handleIntent(TodoContract.Intent.SelectPickRow("p2"))
        assertThat(vm.uiState.value.pick?.expandedSetId).isNull()
        assertThat(vm.uiState.value.pick?.selectedSingleId).isEqualTo("p2")
    }

    private fun viewModel(vararg todos: Todo): TodoViewModel {
        every { todoRepository.observeHomeTasks() } returns flowOf(todos.toList())
        every { todoRepository.observeHomeCardState() } returns cardState
        return TodoViewModel(
            addTodoUseCase = mockk<AddTodoUseCase>(relaxed = true),
            toggleTodoUseCase = toggleTodo,
            saveTodoEditUseCase = mockk<SaveTodoEditUseCase>(relaxed = true),
            todoRepository = todoRepository,
            checkFeedbackDueUseCase = mockk<CheckFeedbackDueUseCase>(relaxed = true),
            feedbackRepository = mockk<FeedbackRepository>(relaxed = true),
            chatAutoOpenGate = ChatAutoOpenGate(),
            analyticsHelper = analytics,
        )
    }
}
