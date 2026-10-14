package com.untangle.feature.todo.presentation

import androidx.lifecycle.ViewModelStore
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.atWallClock
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.NotificationPermissionRepository
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class TodoViewModelTest {

    private val todoRepository: TodoRepository = mockk(relaxed = true)
    private val addTodo: AddTodoUseCase = mockk()
    private val saveTodoEdit = SaveTodoEditUseCase(todoRepository)
    private val analytics = RecordingAnalyticsHelper()
    private val crashReporter: CrashReporter = mockk(relaxed = true)

    private val parent = todo(
        id = "p1",
        status = TaskStatus.ACTIVE,
        estimatedMinutes = 45,
        subtasks = listOf(
            subtask(id = "s1", isDone = true, parentId = "p1", estimatedMinutes = 10),
            subtask(id = "s2", isDone = false, parentId = "p1", estimatedMinutes = 5),
        ),
    )

    private val remindedAt = Instant.parse("2026-10-06T03:00:00Z")
    private val day = LocalDate.of(2026, 10, 10)
    private val start = LocalTime.of(14, 0)
    private val deletedAt = "2026-10-07T01:00:00.000Z"

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { todoRepository.setSchedules(any(), any(), any()) } returns emptySet()
        coEvery { todoRepository.delete(any()) } returns deletedAt
        coEvery { todoRepository.deleteAll(any()) } returns deletedAt
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        home: Flow<List<Todo>> = flowOf(listOf(parent)),
        doneHidden: Flow<Boolean> = flowOf(false),
        checkFeedbackDue: CheckFeedbackDueUseCase = mockk(relaxed = true),
        feedbackRepository: FeedbackRepository = mockk(relaxed = true),
        notificationPermissionRepository: NotificationPermissionRepository = mockk(relaxed = true),
        notificationPermissionRequestGate: NotificationPermissionRequestGate = NotificationPermissionRequestGate(),
        resolvePermission: Boolean = true,
        analyticsHelper: AnalyticsHelper = analytics,
    ): TodoViewModel {
        every { todoRepository.observeHomeTasks() } returns home
        every { todoRepository.observeDoneHidden() } returns doneHidden
        return TodoViewModel(
            addTodoUseCase = addTodo,
            toggleTodoUseCase = ToggleTodoUseCase(todoRepository),
            saveTodoEditUseCase = saveTodoEdit,
            todoRepository = todoRepository,
            checkFeedbackDueUseCase = checkFeedbackDue,
            feedbackRepository = feedbackRepository,
            chatAutoOpenGate = ChatAutoOpenGate(),
            notificationPermissionRepository = notificationPermissionRepository,
            notificationPermissionRequestGate = notificationPermissionRequestGate,
            analyticsHelper = analyticsHelper,
            crashReporter = crashReporter,
        ).also { if (resolvePermission) it.handleIntent(TodoContract.Intent.CheckNotificationPermission(null)) }
    }

    @Test
    fun `홈에서 추가하면 반환된 id로 task_created가 manual로 한 번 나간다`() = runTest {
        coEvery { addTodo(any(), any(), any()) } returns "new-id"
        val vm = viewModel()

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(title = "  우유 사기 ", estimatedMinutes = 25, memo = "  준비물  "),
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
        assertThat(analytics.events.map { it.first }).containsNoneOf("reminder_set", "reminder_updated", "reminder_cancelled")
    }

    @Test
    fun `새 할 일은 Room 방출에 나타난 뒤 추가 시트를 닫는다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        coEvery { addTodo(any(), any(), any()) } returns "new-id"
        val vm = viewModel(home)
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.SubmitNewTodo(title = "우유 사기", estimatedMinutes = 15, memo = null))

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()

        home.value = listOf(parent, todo(id = "new-id"))
        yield()

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.items.map(Todo::id)).contains("new-id")

        vm.handleIntent(TodoContract.Intent.SubmitNewTodo(title = "빨래", estimatedMinutes = null, memo = null))

        coVerify(exactly = 2) { addTodo(any(), any(), any()) }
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
            "is_sample", false,
            "parent_id", null,
            "from", "active",
            "to", "done",
            "size_at_creation", 45,
            "is_split", true,
            "subtask_count", 2,
            "completed_subtasks", 1,
        )
        assertThat(events.single { it["task_id"] == "s1" }).containsExactly(
            "task_id", "s1",
            "is_sample", false,
            "parent_id", "p1",
            "from", "done",
            "to", "active",
            "size_at_creation", 10,
            "is_split", false,
            "subtask_count", 0,
            "completed_subtasks", 0,
        )
    }

    @Test
    fun `샘플 할 일의 편집 이벤트는 부모와 하위 모두 is_sample true를 싣는다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent.copy(isSample = true))))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        assertThat(analytics.single("task_detail_viewed")["is_sample"]).isEqualTo(true)
        assertThat(analytics.single("todo_edit_opened")["is_sample"]).isEqualTo(true)
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.DraftToggleDone)
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask("s1"))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        val events = analytics.ofType("task_status_changed")
        assertThat(events).hasSize(2)
        assertThat(events.map { it["is_sample"] }).containsExactly(true, true)
    }

    @Test
    fun `수동 하위작업은 실제 저장 id로 생성과 완료를 기록한다`() = runTest {
        coEvery { todoRepository.add(any(), any(), any(), any()) } returns "persisted-child"
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.DraftAddSubtask("새 단계"))
        val newId = vm.uiState.value.edit!!.draft.subtasks.last().id
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask(newId))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        assertThat(analytics.single("task_created")).containsExactly(
            "task_id", "persisted-child",
            "is_sample", false,
            "parent_id", "p1",
            "onboarding", false,
            "source", "manual",
            "size_at_creation", null,
            "title_length", "새 단계".length,
            "memo_length", 0,
        )
        assertThat(analytics.single("task_status_changed")["task_id"]).isEqualTo("persisted-child")
        assertThat(analytics.single("task_status_changed")["to"]).isEqualTo("done")
        assertThat(analytics.single("task_edited")["fields"]).isEqualTo("subtask_added")
        assertThat(analytics.events.flatMap { it.second.values }).doesNotContain(newId)
        coVerify(exactly = 1) { todoRepository.setStatus("persisted-child", TaskStatus.DONE) }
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
    fun `열린 편집 시트만 기록하며 저장 뒤 경과 시간을 붙인다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("missing"))
        assertThat(analytics.ofType("todo_edit_opened")).isEmpty()

        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        assertThat(analytics.single("todo_edit_opened")).containsExactly("task_id", "p1", "is_sample", false, "is_split", true)
        vm.handleIntent(TodoContract.Intent.DraftMemoChanged("  준비물  "))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        val edit = analytics.single("task_edited")
        assertThat(edit["fields"]).isEqualTo("memo")
        assertThat(edit["memo_length"]).isEqualTo("준비물".length)
        assertThat(edit["elapsed_ms"] as Long).isAtLeast(0L)
        assertThat(edit.values).doesNotContain("준비물")
    }

    @Test
    fun `새 하위행 삽입과 완료 쓰기가 끝나기 전에는 저장 이벤트가 없다`() = runTest {
        val statusWritten = CompletableDeferred<Unit>()
        coEvery { todoRepository.add(any(), any(), any(), any()) } returns "persisted"
        coEvery { todoRepository.setStatus("persisted", TaskStatus.DONE) } coAnswers {
            statusWritten.await()
            null
        }
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.DraftAddSubtask("단계"))
        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask(vm.uiState.value.edit!!.draft.subtasks.last().id))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.SaveEdit)
        assertThat(analytics.events).isEmpty()
        statusWritten.complete(Unit)
        yield()

        assertThat(analytics.single("task_created")["task_id"]).isEqualTo("persisted")
        assertThat(analytics.single("task_status_changed")["task_id"]).isEqualTo("persisted")
        assertThat(analytics.single("task_edited")["fields"]).isEqualTo("subtask_added")
    }

    @Test
    fun `편집의 후속 쓰기가 실패하면 생성 완료 편집 성공 이벤트를 남기지 않는다`() {
        coEvery { todoRepository.add(any(), any(), any(), any()) } returns "persisted"
        coEvery { todoRepository.setStatus("persisted", TaskStatus.DONE) } throws IllegalStateException("write failed")

        assertThrows(IllegalStateException::class.java) {
            runTest {
                val vm = viewModel()
                vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
                vm.handleIntent(TodoContract.Intent.DraftAddSubtask("단계"))
                vm.handleIntent(TodoContract.Intent.DraftToggleSubtask(vm.uiState.value.edit!!.draft.subtasks.last().id))
                analytics.events.clear()
                vm.handleIntent(TodoContract.Intent.SaveEdit)
                advanceUntilIdle()
            }
        }

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `초안에서 추가 후 지운 하위행과 공백 제목은 수정으로 세지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.DraftAddSubtask("단계"))
        vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask(vm.uiState.value.edit!!.draft.subtasks.last().id))
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("  "))
        analytics.events.clear()

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `알림 없이 연 할 일은 알림을 켜도 초안에 알림이 생기지 않고 저장해도 쓰지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderToggled(true))

        assertThat(vm.uiState.value.edit!!.hasSavedReminder).isFalse()
        assertThat(vm.uiState.value.edit!!.draft.remindAt).isNull()

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 0) { todoRepository.setRemindAt(any(), any()) }
    }

    @Test
    fun `알림이 걸린 할 일은 알림을 끄고 저장하면 알림을 지운다`() = runTest {
        val vm = viewModel(flowOf(listOf(parent.copy(remindAt = remindedAt))))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderToggled(false))

        assertThat(vm.uiState.value.edit!!.draft.remindAt).isNull()

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 1) { todoRepository.setRemindAt("p1", null) }
        assertThat(analytics.ofType("reminder_cancelled")).hasSize(1)
    }

    @Test
    fun `알림을 껐다 다시 켜면 연 시점의 알림으로 돌아가고 저장해도 쓰지 않는다`() = runTest {
        val vm = viewModel(flowOf(listOf(parent.copy(remindAt = remindedAt))))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderToggled(false))
        vm.handleIntent(TodoContract.Intent.DraftReminderToggled(true))

        assertThat(vm.uiState.value.edit!!.draft.remindAt).isEqualTo(remindedAt)

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 0) { todoRepository.setRemindAt(any(), any()) }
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
    fun `마지막 하위를 완료해 부모까지 완료되면 부모의 완료 이벤트도 전이 전 값으로 찍는다`() = runTest {
        val lastStepParent = todo(
            id = "p1",
            estimatedMinutes = 30,
            subtasks = listOf(subtask(id = "s1", parentId = "p1")),
        )
        val home = MutableStateFlow(listOf(lastStepParent))
        coEvery { todoRepository.setStatus("s1", TaskStatus.DONE) } coAnswers {
            home.value = listOf(
                lastStepParent.copy(
                    status = TaskStatus.DONE,
                    subtasks = lastStepParent.subtasks.map { it.copy(isDone = true) },
                ),
            )
            yield()
            "p1"
        }
        val vm = viewModel(home)

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(lastStepParent.subtasks.single()))
        advanceUntilIdle()

        val events = analytics.ofType("task_status_changed")
        assertThat(events.map { it["task_id"] }).containsExactly("s1", "p1")
        val parentEvent = events.first { it["task_id"] == "p1" }
        assertThat(parentEvent["from"]).isEqualTo("active")
        assertThat(parentEvent["to"]).isEqualTo("done")
        assertThat(parentEvent["subtask_count"]).isEqualTo(1)
    }

    @Test
    fun `빈 할 일 탭에 오늘 할 일도 없으면 챗을 auto_empty 출처로 자동 연다`() = runTest {
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(home = flowOf(emptyList()))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
        }
    }

    @Test
    fun `오늘 할 일이 있으면 빈 할 일 탭에서도 챗을 자동으로 열지 않는다`() = runTest {
        coEvery { todoRepository.hasTodayTodos() } returns true
        val vm = viewModel(home = flowOf(emptyList()))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
        }
    }

    @Test
    fun `오늘 할 일이 있어 열지 않은 판정은 게이트를 소비하지 않아 다음 판정이 연다`() = runTest {
        coEvery { todoRepository.hasTodayTodos() } returnsMany listOf(true, false)
        val vm = viewModel(home = flowOf(emptyList()))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            expectNoEvents()

            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
        }
    }

    @Test
    fun `오늘 할 일을 조회하는 사이 할 일 탭이 채워지면 챗을 열지 않고 게이트도 남긴다`() = runTest {
        val home = MutableStateFlow(emptyList<Todo>())
        val lookup = CompletableDeferred<Boolean>()
        coEvery { todoRepository.hasTodayTodos() } coAnswers { lookup.await() }
        val vm = viewModel(home = home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            home.value = listOf(parent)
            lookup.complete(false)
            expectNoEvents()

            home.value = emptyList()
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
        }
    }

    @Test
    fun `할 일 탭을 처음 읽는 중에는 오늘 할 일을 묻지 않는다`() = runTest {
        val vm = viewModel(home = MutableSharedFlow<List<Todo>>())

        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        coVerify(exactly = 0) { todoRepository.hasTodayTodos() }
    }

    @Test
    fun `상세 챗은 실제 버튼 문구를 정한 초안의 하위 유무로 출처를 나눈다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split_more")),
            )

            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s2"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split")),
            )
        }
    }

    @Test
    fun `설명용 할 일의 쪼개기는 id 없이 splitIntro로 챗을 연다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent.copy(isSample = true))))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s2"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.Navigate(ChatRoute(splitIntro = true, source = "detail_split")),
            )
        }
    }

    @Test
    fun `추가 시트 열기는 열려 있던 편집 시트를 대체한다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
        assertThat(vm.uiState.value.edit).isNull()
    }

    @Test
    fun `떠날 때의 시트 닫기는 열려 있던 시트를 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DismissSheets)

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.edit).isNull()
    }

    @Test
    fun `추가 시트를 열면 피드백 시트가 닫히고 추가 시트가 뜬다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        assertThat(vm.uiState.value.feedbackStage).isNull()
        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
    }

    @Test
    fun `피드백 판정 중 추가 시트가 열리면 판정 완료 뒤에도 피드백 시트를 열지 않는다`() = runTest {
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
    fun `떠날 때의 시트 닫기는 피드백 시트도 닫는다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        vm.handleIntent(TodoContract.Intent.DismissSheets)

        assertThat(vm.uiState.value.feedbackStage).isNull()
    }

    @Test
    fun `추가 시트 열기 뒤 빈 홈의 챗 자동 오픈을 억제한다`() = runTest {
        val vm = viewModel(home = flowOf(emptyList()))

        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.OpenAddSheet)
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
        }
    }

    @Test
    fun `떠날 때의 시트 닫기 뒤 빈 홈의 챗 자동 오픈을 억제한다`() = runTest {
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
        )

        home.emit(emptyList())
        assertThat(analytics.ofType("task_list_viewed")).hasSize(1)

        vm.handleIntent(TodoContract.Intent.Enter)
        assertThat(analytics.ofType("task_list_viewed")).hasSize(2)
    }

    @Test
    fun `저장된 숨김 값이 상태에 반영되고 바뀌면 따라간다`() = runTest {
        val stored = MutableStateFlow(false)
        val vm = viewModel(doneHidden = stored)
        assertThat(vm.uiState.value.isDoneHidden).isFalse()

        stored.value = true
        assertThat(vm.uiState.value.isDoneHidden).isTrue()

        stored.value = false
        assertThat(vm.uiState.value.isDoneHidden).isFalse()
    }

    @Test
    fun `숨김 전환은 현재 값의 반대를 저장하고 메뉴를 닫는다`() = runTest {
        val stored = MutableStateFlow(false)
        val vm = viewModel(doneHidden = stored)
        vm.handleIntent(TodoContract.Intent.OpenMenu)
        assertThat(vm.uiState.value.isMenuVisible).isTrue()

        vm.handleIntent(TodoContract.Intent.ToggleDoneHidden)

        coVerify(exactly = 1) { todoRepository.setDoneHidden(true) }
        assertThat(vm.uiState.value.isMenuVisible).isFalse()

        stored.value = true
        vm.handleIntent(TodoContract.Intent.ToggleDoneHidden)

        coVerify(exactly = 1) { todoRepository.setDoneHidden(false) }
    }

    @Test
    fun `숨김 저장이 실패하면 상태는 그대로 두고 크래시 리포터에 남긴다`() = runTest {
        val failure = IllegalStateException("disk full")
        coEvery { todoRepository.setDoneHidden(any()) } throws failure
        val vm = viewModel()

        vm.handleIntent(TodoContract.Intent.ToggleDoneHidden)

        assertThat(vm.uiState.value.isDoneHidden).isFalse()
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `완료한 할 일을 숨겨도 task_list_viewed의 visible_count는 저장된 수 전부다`() = runTest {
        val vm = viewModel(
            home = flowOf(listOf(parent, todo(id = "d1", status = TaskStatus.DONE))),
            doneHidden = flowOf(true),
        )

        vm.handleIntent(TodoContract.Intent.Enter)

        assertThat(analytics.single("task_list_viewed")["visible_count"]).isEqualTo(2)
    }

    @Test
    fun `완료한 할 일만 남은 목록을 숨겨도 챗을 자동으로 열지 않는다`() = runTest {
        val vm = viewModel(
            home = flowOf(listOf(todo(id = "d1", status = TaskStatus.DONE))),
            doneHidden = flowOf(true),
        )
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
        }
        coVerify(exactly = 0) { todoRepository.hasTodayTodos() }
    }

    private suspend fun ReceiveTurbine<TodoContract.SideEffect>.awaitUndo(): TodoContract.SideEffect.ShowUndo =
        awaitItem() as TodoContract.SideEffect.ShowUndo

    private fun TodoViewModel.confirmDateSheet(
        id: String,
        startTime: LocalTime? = null,
        remindBeforeMinutes: Int? = null,
    ) {
        handleIntent(TodoContract.Intent.OpenDateSheet(id))
        handleIntent(TodoContract.Intent.ConfirmDateSheet(day, startTime, remindBeforeMinutes))
    }

    @Test
    fun `날짜 시트 확정 하나는 날짜·시작 시각·알림을 쓰기 한 번에 쓰고 시트를 닫는다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.confirmDateSheet("p1", startTime = start, remindBeforeMinutes = 10)

            val remindAt = day.atWallClock(start).minus(Duration.ofMinutes(10))
            coVerify(exactly = 1) { todoRepository.setSchedules(any(), any(), any()) }
            coVerify { todoRepository.setSchedules(day, start, mapOf("p1" to remindAt)) }
            assertThat(vm.uiState.value.dateSheetTodoId).isNull()
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Moved(day, isReminderRejected = false, count = 1))
        }
    }

    @Test
    fun `시작 시각 없이 확정하면 지금 알림을 그대로 넘긴다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent.copy(remindAt = remindedAt))))

        vm.confirmDateSheet("p1", startTime = null, remindBeforeMinutes = 10)

        coVerify(exactly = 1) { todoRepository.setSchedules(day, null, mapOf("p1" to remindedAt)) }
    }

    @Test
    fun `시작 시각을 고르고 알림을 고르지 않으면 알림을 지운다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent.copy(remindAt = remindedAt))))

        vm.confirmDateSheet("p1", startTime = start, remindBeforeMinutes = null)

        coVerify(exactly = 1) { todoRepository.setSchedules(day, start, mapOf("p1" to null)) }
    }

    @Test
    fun `알림이 거절되면 지난 알림 문구를 단다`() = runTest {
        coEvery { todoRepository.setSchedules(any(), any(), any()) } answers { thirdArg<Map<String, Instant?>>().keys }
        val vm = viewModel()
        vm.sideEffect.test {
            vm.confirmDateSheet("p1", startTime = start, remindBeforeMinutes = 10)

            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Moved(day, isReminderRejected = true, count = 1))
        }
    }

    @Test
    fun `밀어서 지우기는 확인 없이 지우고 실행 취소를 띄운다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))

            coVerify(exactly = 1) { todoRepository.delete("p1") }
            assertThat(vm.uiState.value.swipeOpenId).isNull()
            assertThat(vm.uiState.value.edit).isNull()
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Deleted(count = 1))
        }
    }

    @Test
    fun `옮기기 되돌리기는 옮기기 전 값으로 한 번만 쓴다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent.copy(remindAt = remindedAt))))
        vm.sideEffect.test {
            vm.confirmDateSheet("p1", startTime = start, remindBeforeMinutes = null)
            val actionId = awaitUndo().actionId

            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            vm.handleIntent(TodoContract.Intent.Undo(actionId))

            coVerify(exactly = 1) { todoRepository.setSchedules(null, null, mapOf("p1" to remindedAt)) }
            coVerify(exactly = 2) { todoRepository.setSchedules(any(), any(), any()) }
            assertThat(vm.uiState.value.undoActionId).isNull()
        }
    }

    @Test
    fun `삭제 되돌리기는 그 삭제 시각으로 한 번만 되살린다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId

            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            vm.handleIntent(TodoContract.Intent.Undo(actionId))

            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p1"), deletedAt) }
        }
    }

    @Test
    fun `앞 동작 id의 되돌리기는 아무것도 쓰지 않는다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.sideEffect.test {
            vm.confirmDateSheet("p1")
            val moved = awaitUndo().actionId
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p2"))
            val deleted = awaitUndo().actionId

            vm.handleIntent(TodoContract.Intent.Undo(moved))

            coVerify(exactly = 1) { todoRepository.setSchedules(any(), any(), any()) }
            coVerify(exactly = 0) { todoRepository.restoreAll(any(), any()) }

            vm.handleIntent(TodoContract.Intent.Undo(deleted))

            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p2"), deletedAt) }
        }
    }

    @Test
    fun `새 동작에 밀린 앞 동작의 쓰기 완료는 기록도 스낵바도 내지 않는다`() = runTest {
        val firstWrite = CompletableDeferred<String>()
        coEvery { todoRepository.delete("p1") } coAnswers { firstWrite.await() }
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p2"))
            val second = awaitUndo().actionId

            firstWrite.complete("2026-10-07T00:00:00.000Z")
            advanceUntilIdle()

            expectNoEvents()
            vm.handleIntent(TodoContract.Intent.Undo(second - 1))
            coVerify(exactly = 0) { todoRepository.restoreAll(any(), any()) }
            assertThat(vm.uiState.value.undoActionId).isEqualTo(second)
        }
    }

    @Test
    fun `실행 취소 스낵바가 떠 있는 동안에는 빈 홈이어도 챗을 자동으로 열지 않는다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            awaitUndo()
            home.value = emptyList()
            yield()

            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
            coVerify(exactly = 0) { todoRepository.hasTodayTodos() }
        }
    }

    @Test
    fun `되돌린 할 일이 홈에 다시 보이기 전에는 챗을 자동으로 열지 않는다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId
            home.value = emptyList()
            yield()

            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
            assertThat(vm.uiState.value.undoActionId).isEqualTo(actionId)

            home.value = listOf(parent)
            yield()

            assertThat(vm.uiState.value.undoActionId).isNull()
        }
    }

    @Test
    fun `되돌린 할 일이 끝내 돌아오지 않아도 상한이 지나면 챗 자동 열기를 다시 허용한다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        val vm = viewModel(home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId
            home.value = emptyList()
            yield()

            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            advanceTimeBy(TodoViewModel.UNDO_REAPPEAR_TIMEOUT_MS + 1)

            assertThat(vm.uiState.value.undoActionId).isNull()
        }
    }

    @Test
    fun `닫히는 삭제 버튼을 다시 눌러도 앞 삭제의 실행 취소를 지킨다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))

            expectNoEvents()
            coVerify(exactly = 1) { todoRepository.delete("p1") }
            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p1"), deletedAt) }
        }
    }

    @Test
    fun `삭제 쓰기가 끝나기 전에 같은 할 일을 다시 지워도 한 번만 지운다`() = runTest {
        val firstWrite = CompletableDeferred<String>()
        coEvery { todoRepository.delete("p1") } coAnswers { firstWrite.await() }
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            firstWrite.complete(deletedAt)
            val actionId = awaitUndo().actionId

            expectNoEvents()
            coVerify(exactly = 1) { todoRepository.delete("p1") }
            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p1"), deletedAt) }
        }
    }

    @Test
    fun `삭제 쓰기가 실패하면 진행 중 표시와 실행 취소 대기를 풀고 앞 스낵바를 닫는다`() = runTest {
        coEvery { todoRepository.delete("p1") } throws IllegalStateException("write failed")
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))

            awaitDismissUndo()
            assertThat(vm.uiState.value.undoActionId).isNull()

            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))

            awaitDismissUndo()
            coVerify(exactly = 2) { todoRepository.delete("p1") }
        }
    }

    @Test
    fun `새 동작의 쓰기가 실패하면 앞 동작의 실행 취소 스낵바를 닫고 앞 동작은 되돌리지 않는다`() = runTest {
        coEvery { todoRepository.delete("p2") } throws IllegalStateException("write failed")
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val first = awaitUndo().actionId

            vm.handleIntent(TodoContract.Intent.SwipeDelete("p2"))

            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.Undo(first))
            coVerify(exactly = 0) { todoRepository.restoreAll(any(), any()) }
            assertThat(vm.uiState.value.undoActionId).isNull()
        }
    }

    @Test
    fun `새 동작에 밀린 앞 동작의 쓰기 실패는 새 동작의 실행 취소를 건드리지 않는다`() = runTest {
        val firstWrite = CompletableDeferred<String>()
        coEvery { todoRepository.delete("p1") } coAnswers { firstWrite.await() }
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p2"))
            val second = awaitUndo().actionId

            firstWrite.completeExceptionally(IllegalStateException("write failed"))
            advanceUntilIdle()

            expectNoEvents()
            assertThat(vm.uiState.value.undoActionId).isEqualTo(second)
            vm.handleIntent(TodoContract.Intent.Undo(second))
            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p2"), deletedAt) }
        }
    }

    @Test
    fun `한 번에 지우는 쓰기가 끝나기 전에 그 안의 할 일을 밀어 지워도 쓰지 않는다`() = runTest {
        val firstWrite = CompletableDeferred<String>()
        coEvery { todoRepository.deleteAll(any()) } coAnswers { firstWrite.await() }
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.sideEffect.test {
            vm.select("p1", "p2")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.DeleteSelected)
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p2"))
            firstWrite.complete(deletedAt)
            val actionId = awaitUndo().actionId

            expectNoEvents()
            coVerify(exactly = 0) { todoRepository.delete(any()) }
            vm.handleIntent(TodoContract.Intent.Undo(actionId))
            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p1", "p2"), deletedAt) }
        }
    }

    @Test
    fun `실행 취소 없이 스낵바가 닫히면 챗 자동 열기 조건을 다시 본다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId
            home.value = emptyList()
            yield()

            vm.handleIntent(TodoContract.Intent.UndoClosed(actionId))
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
        }
    }

    @Test
    fun `목록에서 사라진 할 일의 밀기와 날짜 시트는 닫힌다`() = runTest {
        val home = MutableStateFlow(listOf(parent, todo(id = "p2")))
        val vm = viewModel(home)
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
        vm.handleIntent(TodoContract.Intent.OpenDateSheet("p2"))

        home.value = emptyList()
        yield()

        assertThat(vm.uiState.value.swipeOpenId).isNull()
        assertThat(vm.uiState.value.dateSheetTodoId).isNull()
    }

    @Test
    fun `다른 카드의 수정 시트를 열면 열린 밀기가 닫힌다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))

        vm.handleIntent(TodoContract.Intent.EditTodo("p2"))

        assertThat(vm.uiState.value.swipeOpenId).isNull()
        assertThat(vm.uiState.value.edit?.origin?.id).isEqualTo("p2")
    }

    @Test
    fun `시트 닫기·추가 시트 열기는 날짜 시트와 열린 밀기를 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenDateSheet("p1"))
        vm.handleIntent(TodoContract.Intent.DismissSheets)
        assertThat(vm.uiState.value.dateSheetTodoId).isNull()

        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)
        assertThat(vm.uiState.value.swipeOpenId).isNull()
    }

    private suspend fun ReceiveTurbine<TodoContract.SideEffect>.awaitDismissUndo() {
        assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.DismissUndo)
    }

    private fun TodoViewModel.select(vararg ids: String) {
        handleIntent(TodoContract.Intent.StartSelection)
        ids.forEach { handleIntent(TodoContract.Intent.ToggleSelected(it)) }
    }

    private fun TodoViewModel.collapsedIds(): Set<String> =
        (uiState.value.home as TodoHomeUiState.Success).collapsedIds

    @Test
    fun `선택 모드에 들어가면 메뉴와 밀기를 닫고 펼친 카드를 접으며, 끝나도 다시 펴지 않는다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.handleIntent(TodoContract.Intent.OpenMenu)
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p2"))

        vm.handleIntent(TodoContract.Intent.StartSelection)

        assertThat(vm.uiState.value.selectedIds).isEmpty()
        assertThat(vm.uiState.value.isMenuVisible).isFalse()
        assertThat(vm.uiState.value.swipeOpenId).isNull()
        assertThat(vm.collapsedIds()).containsExactly("p1")

        vm.handleIntent(TodoContract.Intent.EndSelection)

        assertThat(vm.uiState.value.selectedIds).isNull()
        assertThat(vm.collapsedIds()).containsExactly("p1")
    }

    @Test
    fun `선택 모드에 들어가면 실행 취소 스낵바를 닫고 앞 동작은 되돌릴 수 없다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
            val actionId = awaitUndo().actionId

            vm.handleIntent(TodoContract.Intent.StartSelection)
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.Undo(actionId))

            assertThat(vm.uiState.value.undoActionId).isNull()
            coVerify(exactly = 0) { todoRepository.restoreAll(any(), any()) }
        }
    }

    @Test
    fun `선택 모드 중에는 완료·수정·펼치기·하위 체크·밀기·단건 날짜·밀어서 삭제를 처리하지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.StartSelection)

        vm.handleIntent(TodoContract.Intent.ToggleDone(parent))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.ToggleExpand("p1"))
        vm.handleIntent(TodoContract.Intent.ToggleSubtask(parent.subtasks.last()))
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
        vm.handleIntent(TodoContract.Intent.OpenDateSheet("p1"))
        vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS + 1)

        val state = vm.uiState.value
        assertThat((state.home as TodoHomeUiState.Success).completingIds).isEmpty()
        assertThat(state.edit).isNull()
        assertThat(state.swipeOpenId).isNull()
        assertThat(state.dateSheetTodoId).isNull()
        assertThat(vm.collapsedIds()).containsExactly("p1")
        assertThat(analytics.events).isEmpty()
        coVerify(exactly = 0) { todoRepository.delete(any()) }
    }

    @Test
    fun `선택 모드에서 카드를 누르면 선택이 켜지고 꺼진다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"))))
        vm.handleIntent(TodoContract.Intent.ToggleSelected("p1"))
        assertThat(vm.uiState.value.selectedIds).isNull()

        vm.select("p1", "p2")
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1", "p2")

        vm.handleIntent(TodoContract.Intent.ToggleSelected("p1"))
        vm.handleIntent(TodoContract.Intent.ToggleSelected("missing"))
        assertThat(vm.uiState.value.selectedIds).containsExactly("p2")
    }

    @Test
    fun `모두 선택은 보이는 카드를 모두 고르고, 모두 골라져 있으면 모두 해제한다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))))
        vm.select("p1")

        vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1", "p2", "d1")

        vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
        assertThat(vm.uiState.value.selectedIds).isEmpty()
    }

    @Test
    fun `완료한 할 일을 숨기면 모두 선택은 보이는 카드만 고르고 지우기도 그것만 지운다`() = runTest {
        val vm = viewModel(
            home = flowOf(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))),
            doneHidden = flowOf(true),
        )
        vm.select("p1")

        vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1", "p2")
        vm.handleIntent(TodoContract.Intent.ToggleSelected("d1"))
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1", "p2")

        vm.handleIntent(TodoContract.Intent.DeleteSelected)
        coVerify(exactly = 1) { todoRepository.deleteAll(listOf("p1", "p2")) }
    }

    @Test
    fun `선택 중 고른 할 일이 숨김 중 완료되거나 숨김이 켜지면 선택에서 빠진다`() = runTest {
        val home = MutableStateFlow(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE)))
        val hidden = MutableStateFlow(false)
        val vm = viewModel(home, doneHidden = hidden)
        vm.select("p1", "d1")

        hidden.value = true
        yield()
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1")

        home.value = listOf(todo(id = "p1", status = TaskStatus.DONE), todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))
        yield()
        assertThat(vm.uiState.value.selectedIds).isEmpty()

        home.value = listOf(todo(id = "p1", status = TaskStatus.DONE), todo(id = "d1", status = TaskStatus.DONE))
        yield()
        assertThat(vm.uiState.value.selectedIds).isNull()
    }

    @Test
    fun `목록에서 빠진 할 일은 선택에서도 빠진다`() = runTest {
        val home = MutableStateFlow(listOf(parent, todo(id = "p2"), todo(id = "p3")))
        val vm = viewModel(home)
        vm.select("p1", "p2")

        home.value = listOf(todo(id = "p2"), todo(id = "p3"))
        yield()

        assertThat(vm.uiState.value.selectedIds).containsExactly("p2")
    }

    @Test
    fun `선택 중 목록이 비면 선택 모드와 한 번에 옮기기 시트가 닫힌다`() = runTest {
        val home = MutableStateFlow(listOf(parent))
        val vm = viewModel(home)
        vm.select("p1")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isTrue()

        home.value = emptyList()
        yield()

        assertThat(vm.uiState.value.selectedIds).isNull()
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
    }

    @Test
    fun `고른 행이 모두 빠지면 한 번에 옮기기 시트가 닫힌다`() = runTest {
        val home = MutableStateFlow(listOf(parent, todo(id = "p2")))
        val vm = viewModel(home)
        vm.select("p1")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isTrue()

        home.value = listOf(todo(id = "p2"))
        yield()

        assertThat(vm.uiState.value.selectedIds).isEmpty()
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
    }

    @Test
    fun `추가 시트 열기·시트 닫기는 쓰기 없이 선택 모드를 끝낸다`() = runTest {
        val vm = viewModel()
        fun selectWithDateSheet() {
            vm.select("p1")
            vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        }
        fun assertSelectionEnded() {
            assertThat(vm.uiState.value.selectedIds).isNull()
            assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
        }

        selectWithDateSheet()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)
        assertSelectionEnded()
        vm.handleIntent(TodoContract.Intent.DismissSheets)

        selectWithDateSheet()
        vm.handleIntent(TodoContract.Intent.DismissSheets)
        assertSelectionEnded()

        coVerify(exactly = 0) { todoRepository.setSchedules(any(), any(), any()) }
        coVerify(exactly = 0) { todoRepository.delete(any()) }
        coVerify(exactly = 0) { todoRepository.deleteAll(any()) }
    }

    @Test
    fun `고른 것이 없으면 한 번에 옮기기 시트와 지우기는 아무것도 하지 않는다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.StartSelection)
            awaitDismissUndo()

            vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
            vm.handleIntent(TodoContract.Intent.DeleteSelected)

            assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
            assertThat(vm.uiState.value.selectedIds).isEmpty()
            coVerify(exactly = 0) { todoRepository.deleteAll(any()) }
            expectNoEvents()
        }
    }

    @Test
    fun `한 번에 옮기기는 고른 할 일을 쓰기 한 번에 옮기고 선택 모드를 끝낸 뒤 실행 취소를 띄운다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"), todo(id = "p3"))))
        var selectedAtWrite: Set<String>? = setOf("unset")
        coEvery { todoRepository.setSchedules(any(), any(), any()) } coAnswers {
            selectedAtWrite = vm.uiState.value.selectedIds
            emptySet()
        }
        vm.sideEffect.test {
            vm.select("p1", "p3")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
            assertThat(vm.uiState.value.isSelectionDateSheetVisible).isTrue()

            vm.handleIntent(TodoContract.Intent.ConfirmDateSheet(day, start, 10))

            val remindAt = day.atWallClock(start).minus(Duration.ofMinutes(10))
            coVerify(exactly = 1) { todoRepository.setSchedules(any(), any(), any()) }
            coVerify { todoRepository.setSchedules(day, start, mapOf("p1" to remindAt, "p3" to remindAt)) }
            assertThat(selectedAtWrite).isNull()
            assertThat(vm.uiState.value.selectedIds).isNull()
            assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Moved(day, isReminderRejected = false, count = 2))
        }
    }

    @Test
    fun `한 번에 옮기기는 시작 시각이 없으면 할 일마다 지금 알림을, 있으면 같은 알림 시각을 넘긴다`() = runTest {
        val other = Instant.parse("2026-10-06T05:00:00Z")
        val vm = viewModel(home = flowOf(listOf(parent.copy(remindAt = remindedAt), todo(id = "p2", remindAt = other))))

        vm.select("p1", "p2")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        vm.handleIntent(TodoContract.Intent.ConfirmDateSheet(day, null, 10))
        coVerify(exactly = 1) { todoRepository.setSchedules(day, null, mapOf("p1" to remindedAt, "p2" to other)) }

        vm.select("p1", "p2")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        vm.handleIntent(TodoContract.Intent.ConfirmDateSheet(day, start, 10))
        val remindAt = day.atWallClock(start).minus(Duration.ofMinutes(10))
        coVerify(exactly = 1) { todoRepository.setSchedules(day, start, mapOf("p1" to remindAt, "p2" to remindAt)) }
    }

    @Test
    fun `한 번에 지우기는 고른 할 일을 쓰기 한 번에 지우고 선택 모드를 끝낸 뒤 실행 취소를 띄운다`() = runTest {
        val vm = viewModel(home = flowOf(listOf(parent, todo(id = "p2"), todo(id = "p3"))))
        var selectedAtWrite: Set<String>? = setOf("unset")
        coEvery { todoRepository.deleteAll(any()) } coAnswers {
            selectedAtWrite = vm.uiState.value.selectedIds
            deletedAt
        }
        vm.sideEffect.test {
            vm.select("p1", "p3")
            awaitDismissUndo()

            vm.handleIntent(TodoContract.Intent.DeleteSelected)

            coVerify(exactly = 1) { todoRepository.deleteAll(listOf("p1", "p3")) }
            coVerify(exactly = 0) { todoRepository.delete(any()) }
            assertThat(selectedAtWrite).isNull()
            assertThat(vm.uiState.value.selectedIds).isNull()
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Deleted(count = 2))
        }
    }

    @Test
    fun `하나만 골라 옮기거나 지우면 개수 1로 알려 단건 문구가 나간다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.select("p1")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
            vm.handleIntent(TodoContract.Intent.ConfirmDateSheet(day, null, null))
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Moved(day, isReminderRejected = false, count = 1))

            vm.select("p1")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.DeleteSelected)
            assertThat(awaitUndo().message).isEqualTo(TodoContract.UndoMessage.Deleted(count = 1))
        }
    }

    @Test
    fun `한 번에 옮기기·지우기 되돌리기는 고른 할 일 전부를 쓰기 한 번에 되돌린다`() = runTest {
        val other = Instant.parse("2026-10-06T05:00:00Z")
        val vm = viewModel(home = flowOf(listOf(parent.copy(remindAt = remindedAt), todo(id = "p2", remindAt = other))))
        vm.sideEffect.test {
            vm.select("p1", "p2")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
            vm.handleIntent(TodoContract.Intent.ConfirmDateSheet(day, start, null))
            vm.handleIntent(TodoContract.Intent.Undo(awaitUndo().actionId))

            coVerify(exactly = 1) { todoRepository.setSchedules(null, null, mapOf("p1" to remindedAt, "p2" to other)) }
            coVerify(exactly = 2) { todoRepository.setSchedules(any(), any(), any()) }

            vm.select("p1", "p2")
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.DeleteSelected)
            vm.handleIntent(TodoContract.Intent.Undo(awaitUndo().actionId))

            coVerify(exactly = 1) { todoRepository.restoreAll(listOf("p1", "p2"), deletedAt) }
        }
    }

    @Test
    fun `모두 지워 목록이 비어도 실행 취소 스낵바 동안 챗을 자동으로 열지 않는다`() = runTest {
        val home = MutableStateFlow(listOf(parent, todo(id = "p2")))
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(home)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.StartSelection)
            awaitDismissUndo()
            vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
            vm.handleIntent(TodoContract.Intent.DeleteSelected)
            awaitUndo()
            home.value = emptyList()
            yield()

            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

            expectNoEvents()
            coVerify(exactly = 0) { todoRepository.hasTodayTodos() }
        }
    }

    @Test
    fun `선택 모드 중에는 피드백 시트를 띄우지 않는다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.StartSelection)

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        assertThat(vm.uiState.value.feedbackStage).isNull()

        vm.handleIntent(TodoContract.Intent.EndSelection)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        assertThat(vm.uiState.value.feedbackStage).isEqualTo(FeedbackStageUiState.Ask)
    }

    @Test
    fun `권한 판정 전과 응답 전에는 빈 홈 Chat과 피드백 판정을 미룬다`() = runTest {
        val request = CompletableDeferred<Boolean>()
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } coAnswers { request.await() }
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        coEvery { todoRepository.hasTodayTodos() } returns false
        val vm = viewModel(
            home = flowOf(emptyList()), checkFeedbackDue = feedbackDue,
            notificationPermissionRepository = permissionRepository, resolvePermission = false,
        )
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
            expectNoEvents()
            coVerify(exactly = 0) { feedbackDue() }
            coVerify(exactly = 0) { todoRepository.hasTodayTodos() }

            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            assertThat(vm.uiState.value.isNotificationPermissionResolved).isFalse()
            request.complete(true)
            assertThat(vm.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
            expectNoEvents()
            assertThat(vm.uiState.value.feedbackStage).isNull()

            vm.handleIntent(TodoContract.Intent.NotificationPermissionResult(false))
            vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
            assertThat(vm.uiState.value.feedbackStage).isEqualTo(FeedbackStageUiState.Ask)
            vm.handleIntent(TodoContract.Intent.CloseFeedbackSheet)
            vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
            coVerify(exactly = 1) { permissionRepository.tryRecordRequest() }
        }
    }

    @Test
    fun `요청하지 않는 판정도 완료될 때까지 피드백을 막는다`() = runTest {
        val decision = CompletableDeferred<Boolean>()
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } coAnswers { decision.await() }
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue,
            notificationPermissionRepository = permissionRepository, resolvePermission = false)
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        coVerify(exactly = 0) { feedbackDue() }
        decision.complete(false)
        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
        assertThat(vm.uiState.value.feedbackStage).isEqualTo(FeedbackStageUiState.Ask)
        vm.sideEffect.test { expectNoEvents() }
    }

    @Test
    fun `이미 허용되거나 Android 13 미만이면 횟수를 읽거나 늘리지 않는다`() = runTest {
        val permissionRepository = mockk<NotificationPermissionRepository>()
        listOf(true, null).forEach { granted ->
            val vm = viewModel(notificationPermissionRepository = permissionRepository, resolvePermission = false)
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(granted))
            assertThat(vm.uiState.value.isNotificationPermissionResolved).isTrue()
            vm.sideEffect.test { expectNoEvents() }
        }
        coVerify(exactly = 0) { permissionRepository.tryRecordRequest() }
    }

    @Test
    fun `거절 뒤 재진입과 새 ViewModel도 같은 프로세스에서는 요청하지 않는다`() = runTest {
        val gate = NotificationPermissionRequestGate()
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } returns true
        val vm = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            assertThat(vm.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
            vm.handleIntent(TodoContract.Intent.NotificationPermissionResult(false))
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            expectNoEvents()
        }
        val next = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        next.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(next.uiState.value.isNotificationPermissionResolved).isTrue()
        next.sideEffect.test { expectNoEvents() }
        coVerify(exactly = 1) { permissionRepository.tryRecordRequest() }

        val freshProcess = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = NotificationPermissionRequestGate(), resolvePermission = false)
        freshProcess.sideEffect.test {
            freshProcess.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            assertThat(freshProcess.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
        }
        coVerify(exactly = 2) { permissionRepository.tryRecordRequest() }
    }

    @Test
    fun `동시에 생긴 할 일 진입도 누적 횟수와 프로세스 요청을 한 번만 소비한다`() = runTest {
        val gate = NotificationPermissionRequestGate()
        val recorded = CompletableDeferred<Boolean>()
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } coAnswers { recorded.await() }
        val first = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        val second = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        first.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        second.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        recorded.complete(true)
        first.sideEffect.test {
            assertThat(first.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
        }
        second.sideEffect.test { expectNoEvents() }
        coVerify(exactly = 1) { permissionRepository.tryRecordRequest() }
    }

    @Test
    fun `누적 횟수 저장 실패는 보고하고 후속 판정을 풀며 프로세스 요청을 소비하지 않는다`() = runTest {
        val gate = NotificationPermissionRequestGate()
        val failure = java.io.IOException("write failed")
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } throws failure
        val vm = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(vm.uiState.value.isNotificationPermissionResolved).isTrue()
        vm.sideEffect.test { expectNoEvents() }
        verify(exactly = 1) { crashReporter.recordException(match { it is java.io.IOException && it.message == "write failed" }) }

        coEvery { permissionRepository.tryRecordRequest() } returns true
        val next = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        next.sideEffect.test {
            next.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            assertThat(next.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
        }
    }

    @Test
    fun `할 일 탭 복귀의 권한 갱신은 property만 기록한다`() = runTest {
        val helper = mockk<AnalyticsHelper>(relaxed = true)
        val vm = viewModel(analyticsHelper = helper)
        listOf(false, true, null).forEach { granted ->
            vm.handleIntent(TodoContract.Intent.NotificationPermissionChanged(granted))
        }
        verify(exactly = 1) { helper.setUserProperty("notif_permission", "denied") }
        verify(exactly = 1) { helper.setUserProperty("notif_permission", "granted") }
        verify(exactly = 1) { helper.setUserProperty("notif_permission", "n_a") }
        verify(exactly = 0) { helper.logEvent(any(), any()) }
    }

    @Test
    fun `권한 응답은 granted와 startup 출처를 한 번 기록하고 property를 갱신한다`() = runTest {
        listOf(false, true).forEach { granted ->
            val helper = mockk<AnalyticsHelper>(relaxed = true)
            val vm = viewModel(analyticsHelper = helper)
            vm.handleIntent(TodoContract.Intent.NotificationPermissionResult(granted))
            verify(exactly = 1) {
                helper.logEvent("notification_permission_result", mapOf("granted" to granted, "source" to "startup"))
            }
            verify(exactly = 1) { helper.setUserProperty("notif_permission", if (granted) "granted" else "denied") }
            assertThat(vm.uiState.value.isNotificationPermissionResolved).isTrue()
        }
    }

    @Test
    fun `회전으로 launcher가 아직 실행되지 않아도 준비 상태를 다시 전달하며 횟수는 유지한다`() = runTest {
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } returns true
        val vm = viewModel(notificationPermissionRepository = permissionRepository, resolvePermission = false)
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(vm.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)

        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(vm.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.ReadyToRequest)
        vm.handleIntent(TodoContract.Intent.NotificationPermissionLaunched)
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(vm.uiState.value.notificationPermissionStage).isEqualTo(TodoContract.NotificationPermissionStage.AwaitingResult)
        assertThat(vm.uiState.value.isNotificationPermissionResolved).isFalse()
        coVerify(exactly = 1) { permissionRepository.tryRecordRequest() }
    }

    @Test
    fun `저장 도중 ViewModel이 종료돼도 저장과 프로세스 소비가 함께 끝난다`() = runTest {
        val gate = NotificationPermissionRequestGate()
        val written = CompletableDeferred<Boolean>()
        val permissionRepository = mockk<NotificationPermissionRepository>()
        coEvery { permissionRepository.tryRecordRequest() } coAnswers { written.await() }
        val first = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        val store = ViewModelStore()
        store.put("todo", first)
        first.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        store.clear()
        written.complete(true)

        val next = viewModel(notificationPermissionRepository = permissionRepository,
            notificationPermissionRequestGate = gate, resolvePermission = false)
        next.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(next.uiState.value.isNotificationPermissionResolved).isTrue()
        coVerify(exactly = 1) { permissionRepository.tryRecordRequest() }
    }
}
