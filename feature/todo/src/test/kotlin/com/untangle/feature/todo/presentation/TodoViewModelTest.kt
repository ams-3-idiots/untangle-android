package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.AddedTodo
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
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
class TodoViewModelTest {

    private val todoRepository: TodoRepository = mockk(relaxed = true)
    private val addTodo: AddTodoUseCase = mockk()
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
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        home: Flow<List<Todo>> = flowOf(listOf(parent)),
        checkFeedbackDue: CheckFeedbackDueUseCase = mockk(relaxed = true),
        feedbackRepository: FeedbackRepository = mockk(relaxed = true),
    ): TodoViewModel {
        every { todoRepository.observeHomeTasks() } returns home
        every { todoRepository.observeHomeCardState() } returns flowOf(HomeCardState.Derived)
        return TodoViewModel(
            addTodoUseCase = addTodo,
            toggleTodoUseCase = ToggleTodoUseCase(todoRepository),
            todoRepository = todoRepository,
            checkFeedbackDueUseCase = checkFeedbackDue,
            feedbackRepository = feedbackRepository,
            chatAutoOpenGate = ChatAutoOpenGate(),
            analyticsHelper = analytics,
        )
    }

    @Test
    fun `홈에서 추가하면 반환된 id로 task_created가 manual로 한 번 나간다`() = runTest {
        coEvery { addTodo(any(), any(), any(), any()) } returns AddedTodo(id = "new-id", isReminderRejected = false)
        val vm = viewModel()

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(title = "  우유 사기 ", estimatedMinutes = 25, memo = "  준비물  ", remindAt = null),
        )

        val params = analytics.single("task_created")
        assertThat(params["task_id"]).isEqualTo("new-id")
        assertThat(params["source"]).isEqualTo("manual")
        assertThat(params).containsKey("parent_id")
        assertThat(params["parent_id"]).isNull()
        assertThat(params["memo_length"]).isEqualTo("준비물".length)
        assertThat(params["size_at_creation"]).isEqualTo(25)
        assertThat(params["title_length"]).isEqualTo("우유 사기".length)
        assertThat(params["onboarding"]).isEqualTo(false)
        assertThat(params.values).doesNotContain("우유 사기")
        assertThat(params.values).doesNotContain("준비물")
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
    fun `피드백 성공은 시트를 닫아도 기록하며 길이는 실제 전송 입력 기준이다`() = runTest {
        val sent = CompletableDeferred<Boolean>()
        val feedback = mockk<FeedbackRepository>()
        coEvery { feedback.send(any()) } coAnswers { sent.await() }
        val vm = viewModel(feedbackRepository = feedback)
        val text = "가".repeat(FeedbackRepository.MAX_INPUT_LENGTH + 10)

        vm.handleIntent(TodoContract.Intent.SendFeedback("  $text  "))
        assertThat(analytics.ofType("feedback_sent")).isEmpty()
        vm.handleIntent(TodoContract.Intent.CloseFeedbackSheet)
        sent.complete(true)
        yield()

        assertThat(analytics.single("feedback_sent")).containsExactly(
            "source", "home_prompt",
            "type", "other",
            "text_length", FeedbackRepository.MAX_INPUT_LENGTH,
        )
        assertThat(vm.uiState.value.feedbackStage).isNull()
    }

    @Test
    fun `피드백 전송 실패에는 성공 이벤트가 없다`() = runTest {
        val feedback = mockk<FeedbackRepository>()
        coEvery { feedback.send(any()) } returns false
        val vm = viewModel(feedbackRepository = feedback)

        vm.handleIntent(TodoContract.Intent.SendFeedback("의견"))

        assertThat(analytics.ofType("feedback_sent")).isEmpty()
    }

    @Test
    fun `부모 체크 전이는 쓰기 성공 후 변경 전 스냅샷으로 기록한다`() = runTest {
        val written = CompletableDeferred<Unit>()
        val home = MutableStateFlow(listOf(parent))
        coEvery { todoRepository.setStatus("p1", TaskStatus.DONE) } coAnswers {
            written.await()
            home.value = listOf(parent.copy(status = TaskStatus.DONE))
            null
        }
        val vm = viewModel(home)

        vm.handleIntent(TodoContract.Intent.ToggleDone(parent))
        advanceUntilIdle()
        assertThat(analytics.ofType("task_status_changed")).isEmpty()
        written.complete(Unit)
        yield()

        assertThat(analytics.single("task_status_changed")["from"]).isEqualTo("active")
        assertThat(analytics.single("task_status_changed")["to"]).isEqualTo("done")
        assertThat(analytics.single("task_status_changed")["completed_subtasks"]).isEqualTo(1)
    }

    @Test
    fun `하위 체크 쓰기가 실패하면 완료 이벤트가 없다`() {
        coEvery { todoRepository.setStatus("s2", TaskStatus.DONE) } throws IllegalStateException("write failed")

        assertThrows(IllegalStateException::class.java) {
            runTest {
                val vm = viewModel()
                vm.handleIntent(TodoContract.Intent.ToggleSubtask(parent.subtasks.last()))
                advanceUntilIdle()
            }
        }

        assertThat(analytics.ofType("task_status_changed")).isEmpty()
    }

    @Test
    fun `빈 홈은 챗을 auto_empty 출처로 자동 연다`() = runTest {
        val vm = viewModel(home = flowOf(emptyList()))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
        }
    }

    @Test
    fun `외부 추가 진입은 열려 있던 편집 시트를 대체한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
        assertThat(vm.uiState.value.editingId).isNull()
    }

    @Test
    fun `외부 할 일 진입은 열려 있던 추가 시트를 대체한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("p1"))

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.editingId).isEqualTo("p1")
    }

    @Test
    fun `외부 할 일 진입은 대상이 목록에 없어도 추가 시트를 닫고 그 id로 편집을 연다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("missing"))

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.editingId).isEqualTo("missing")
    }

    @Test
    fun `오늘 목록에 없는 할 일도 편집으로 열고 이후 홈 방출이 닫지 않는다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        val vm = viewModel(home)

        vm.handleIntent(TodoContract.Intent.EditTodo("other-day"))
        home.value = listOf(parent, todo(id = "new-id"))
        yield()

        assertThat(vm.uiState.value.items.map(Todo::id)).contains("new-id")
        assertThat(vm.uiState.value.editingId).isEqualTo("other-day")
    }

    @Test
    fun `외부 홈 진입은 열려 있던 시트를 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DismissSheets)

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.editingId).isNull()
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
        assertThat(vm.uiState.value.editingId).isEqualTo("p1")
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
            "view", "list",
        )

        home.emit(emptyList())
        assertThat(analytics.ofType("task_list_viewed")).hasSize(1)

        vm.handleIntent(TodoContract.Intent.Enter)
        assertThat(analytics.ofType("task_list_viewed")).hasSize(2)
    }
}
