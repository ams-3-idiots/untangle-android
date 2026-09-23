package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.AddedTodo
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodoViewModelTest {

    private val todoRepository: TodoRepository = mockk(relaxed = true)
    private val addTodo: AddTodoUseCase = mockk()
    private val saveTodoEdit: SaveTodoEditUseCase = mockk()
    private val analytics = RecordingAnalyticsHelper()

    private val parent = todo(
        id = "p1",
        status = TaskStatus.ACTIVE,
        estimatedMinutes = 45,
        subtasks = listOf(
            subtask(id = "s1", isDone = true, parentId = "p1", estimatedMinutes = 10),
            subtask(id = "s2", isDone = false, parentId = "p1", estimatedMinutes = 5),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { saveTodoEdit(any(), any()) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        home: Flow<List<Todo>> = flowOf(listOf(parent)),
        checkFeedbackDue: CheckFeedbackDueUseCase = mockk(relaxed = true),
    ): TodoViewModel {
        every { todoRepository.observeHomeTasks() } returns home
        every { todoRepository.observeHomeCardState() } returns flowOf(HomeCardState.Derived)
        return TodoViewModel(
            addTodoUseCase = addTodo,
            toggleTodoUseCase = mockk<ToggleTodoUseCase>(relaxed = true) {
                coEvery { this@mockk(any<String>(), any()) } returns null
                coEvery { this@mockk(any<Todo>()) } returns null
            },
            saveTodoEditUseCase = saveTodoEdit,
            todoRepository = todoRepository,
            checkFeedbackDueUseCase = checkFeedbackDue,
            feedbackRepository = mockk<FeedbackRepository>(relaxed = true),
            chatAutoOpenGate = ChatAutoOpenGate(),
            analyticsHelper = analytics,
        )
    }

    @Test
    fun `홈에서 추가하면 반환된 id로 task_created가 manual로 한 번 나간다`() = runTest {
        coEvery { addTodo(any(), any(), any(), any()) } returns AddedTodo(id = "new-id", isReminderRejected = false)
        val vm = viewModel()

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(title = "  우유 사기 ", estimatedMinutes = 25, memo = null, remindAt = null),
        )

        val params = analytics.single("task_created")
        assertThat(params["task_id"]).isEqualTo("new-id")
        assertThat(params["source"]).isEqualTo("manual")
        assertThat(params).doesNotContainKey("parent_id")
        assertThat(params["size_at_creation"]).isEqualTo(25)
        assertThat(params["title_length"]).isEqualTo("우유 사기".length)
        assertThat(params["onboarding"]).isEqualTo(false)
        assertThat(params.values).doesNotContain("우유 사기")
    }

    @Test
    fun `새 할 일은 Room 방출에 나타난 뒤 추가 시트를 닫는다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        coEvery { addTodo(any(), any(), any(), any()) } returns AddedTodo(
            id = "new-id",
            isReminderRejected = false,
        )
        val vm = viewModel(home)
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(
                title = "우유 사기",
                estimatedMinutes = 15,
                memo = null,
                remindAt = null,
            ),
        )

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()

        home.value = listOf(parent, todo(id = "new-id"))
        yield()

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.items.map(Todo::id)).contains("new-id")
    }

    @Test
    fun `편집 시트 저장은 부모와 기존 하위의 완료 변경을 전이 전 값으로 찍는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.DraftToggleDone)
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask("s1"))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        val events = analytics.ofType("task_status_changed")
        assertThat(events).hasSize(2)
        assertThat(events.single { it["task_id"] == "p1" }).containsExactly(
            "task_id", "p1",
            "parent_id", null,
            "from", "active",
            "to", "done",
            "size_at_creation", 45,
            "is_split", true,
            "subtask_count", 2,
            "completed_subtasks", 1,
            "reset_date", null,
            "source", null,
        )
        assertThat(events.single { it["task_id"] == "s1" }).containsExactly(
            "task_id", "s1",
            "parent_id", "p1",
            "from", "done",
            "to", "active",
            "size_at_creation", 10,
            "is_split", false,
            "subtask_count", 0,
            "completed_subtasks", 0,
            "reset_date", null,
            "source", null,
        )
    }

    @Test
    fun `편집 시트에서 새로 추가한 하위작업은 완료로 체크해도 이벤트를 남기지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.DraftAddSubtask("새 단계"))
        val newId = vm.uiState.value.edit!!.draft.subtasks.last().id
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask(newId))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `완료 여부가 원본과 같으면 토글을 오갔어도 저장 이벤트가 없다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.DraftToggleDone)
        vm.handleIntent(TodoContract.Intent.DraftToggleDone)
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask("s2"))
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask("s2"))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `외부 추가 진입은 열려 있던 편집 시트를 대체한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
        assertThat(vm.uiState.value.edit).isNull()
    }

    @Test
    fun `외부 할 일 진입은 열려 있던 추가 시트를 대체한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("p1"))

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.edit?.origin?.id).isEqualTo("p1")
    }

    @Test
    fun `외부 할 일 진입은 대상이 목록에 없어도 열려 있던 시트를 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("missing"))

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.ofType("task_detail_viewed")).isEmpty()
    }

    @Test
    fun `외부 홈 진입은 열려 있던 시트를 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DismissSheets)

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.edit).isNull()
    }

    @Test
    fun `외부 추가 진입은 피드백 시트를 닫고 추가 시트를 연다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        assertThat(vm.uiState.value.feedbackStage).isNull()
        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
    }

    @Test
    fun `피드백 판정 중 외부 추가 진입이 오면 판정 완료 뒤에도 피드백 시트를 열지 않는다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        val checkStarted = CompletableDeferred<Unit>()
        val checkResult = CompletableDeferred<Boolean>()
        coEvery { feedbackDue() } coAnswers {
            checkStarted.complete(Unit)
            checkResult.await()
        }
        val vm = viewModel(checkFeedbackDue = feedbackDue)

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        checkStarted.await()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)
        checkResult.complete(true)
        yield()

        assertThat(vm.uiState.value.feedbackStage).isNull()
        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
    }

    @Test
    fun `외부 할 일 진입은 피드백 시트를 닫고 편집 시트를 연다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("p1"))

        assertThat(vm.uiState.value.feedbackStage).isNull()
        assertThat(vm.uiState.value.edit?.origin?.id).isEqualTo("p1")
    }

    @Test
    fun `외부 홈 진입은 피드백 시트도 닫는다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        vm.handleIntent(TodoContract.Intent.DismissSheets)

        assertThat(vm.uiState.value.feedbackStage).isNull()
    }

    @Test
    fun `외부 추가 진입 뒤 빈 홈의 챗 자동 오픈을 억제한다`() = runTest {
        val vm = viewModel(home = flowOf(emptyList()))

        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.OpenAddSheet)
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
        }
    }

    @Test
    fun `외부 홈 진입 뒤 빈 홈의 챗 자동 오픈을 억제한다`() = runTest {
        val vm = viewModel(home = flowOf(emptyList()))

        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.DismissSheets)
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
        }
    }

    @Test
    fun `진입하면 로딩이 끝난 첫 상태에서 task_list_viewed를 진입당 한 번 찍는다`() = runTest {
        val home = MutableSharedFlow<List<Todo>>()
        val vm = viewModel(home)

        vm.handleIntent(TodoContract.Intent.Enter)
        assertThat(analytics.events).isEmpty()

        home.emit(listOf(parent, todo(id = "d1", status = TaskStatus.DONE)))
        assertThat(analytics.single("task_list_viewed")).containsExactly(
            "visible_count", 2,
            "active_count", 1,
            "subtask_visible_count", 1,
            "view", "card",
        )

        home.emit(emptyList())
        assertThat(analytics.ofType("task_list_viewed")).hasSize(1)

        vm.handleIntent(TodoContract.Intent.Enter)
        assertThat(analytics.ofType("task_list_viewed")).hasSize(2)
    }
}
