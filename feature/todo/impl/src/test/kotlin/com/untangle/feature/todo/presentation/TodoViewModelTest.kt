package com.untangle.feature.todo.presentation

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.atWallClock
import com.untangle.core.deeplink.Source
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.api.TodoRequest
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.ReportRepository
import com.untangle.feature.todo.domain.repository.EditingActivityRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.ClaimReviewPromptUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.SubtaskProgress
import com.untangle.feature.todo.presentation.contract.state.SubtaskUiState
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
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
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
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
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class TodoViewModelTest {

    private val todoRepository: TodoRepository = mockk(relaxed = true)
    private val editingActivityRepository: EditingActivityRepository = mockk(relaxed = true)
    private val addTodo: AddTodoUseCase = mockk()
    private val saveTodoEdit = SaveTodoEditUseCase(todoRepository)
    private val analytics = RecordingAnalyticsHelper()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val pushEnabled = MutableStateFlow<Boolean?>(true)
    private val settingsPreferences: SettingsPreferencesDataSource = mockk {
        every { pushEnabled } returns this@TodoViewModelTest.pushEnabled
        coEvery { setPushEnabled(any()) } coAnswers { this@TodoViewModelTest.pushEnabled.value = firstArg() }
    }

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
        inbox: Flow<List<Todo>> = flowOf(listOf(parent)),
        doneHidden: Flow<Boolean> = flowOf(false),
        checkFeedbackDue: CheckFeedbackDueUseCase = mockk(relaxed = true),
        claimReviewPrompt: ClaimReviewPromptUseCase = mockk(relaxed = true),
        reportRepository: ReportRepository = mockk(relaxed = true),
        analyticsHelper: AnalyticsHelper = analytics,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): TodoViewModel {
        every { todoRepository.observeInboxTasks(any()) } returns inbox
        every { todoRepository.observeDoneHidden() } returns doneHidden
        return TodoViewModel(
            addTodoUseCase = addTodo,
            toggleTodoUseCase = ToggleTodoUseCase(todoRepository),
            saveTodoEditUseCase = saveTodoEdit,
            todoRepository = todoRepository,
            editingActivityRepository = editingActivityRepository,
            checkFeedbackDueUseCase = checkFeedbackDue,
            claimReviewPromptUseCase = claimReviewPrompt,
            reportRepository = reportRepository,
            analyticsHelper = analyticsHelper,
            crashReporter = crashReporter,
            settingsPreferences = settingsPreferences,
            savedStateHandle = savedStateHandle,
        )
    }

    @Test
    fun `Inbox에서 추가하면 반환된 id로 task_created가 manual로 한 번 나간다`() = runTest {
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
    fun `추가 시트를 열면 editing을 켜고 닫으면 끈다`() = runTest {
        val vm = viewModel(MutableStateFlow(listOf(parent)))

        vm.handleIntent(TodoContract.Intent.OpenAddSheet)
        coVerify { editingActivityRepository.setEditing(true) }

        vm.handleIntent(TodoContract.Intent.CloseAddSheet)
        coVerify { editingActivityRepository.setEditing(false) }
    }

    @Test
    fun `새 할 일은 Room 방출에 나타난 뒤 추가 시트를 닫는다`() = runTest {
        val inbox = MutableStateFlow(listOf(parent))
        coEvery { addTodo(any(), any(), any()) } returns "new-id"
        val vm = viewModel(inbox)
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.SubmitNewTodo(title = "우유 사기", estimatedMinutes = 15, memo = null))

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()

        inbox.value = listOf(parent, todo(id = "new-id"))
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
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(isSample = true))))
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
            false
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
    fun `수정 시트에서 날짜·시작 시각·알림을 정해 저장하면 한 번에 쓰고 새 알림을 남긴다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftScheduleChanged(day, start, 10))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        val remindAt = day.atWallClock(start).minus(Duration.ofMinutes(10))
        coVerify(exactly = 1) { todoRepository.setSchedules(day, start, mapOf("p1" to remindAt)) }
        assertThat(analytics.ofType("reminder_set")).hasSize(1)
    }

    @Test
    fun `날짜 없는 초안은 알림을 골라도 알림이 생기지 않고 저장해도 쓰지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderBeforeChanged(10))

        assertThat(vm.uiState.value.edit?.draft?.remindAt).isNull()

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 0) { todoRepository.setSchedules(any(), any(), any()) }
    }

    @Test
    fun `날짜 없이 알림이 걸린 할 일은 알림을 끄고 저장하면 알림만 지운다`() = runTest {
        val vm = viewModel(flowOf(listOf(parent.copy(remindAt = remindedAt))))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderBeforeChanged(null))
        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 1) { todoRepository.setSchedules(null, null, mapOf("p1" to null)) }
        assertThat(analytics.ofType("reminder_cancelled")).hasSize(1)
    }

    @Test
    fun `정한 날짜를 없음으로 비우면 연 시점 그대로라 저장해도 쓰지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))

        vm.handleIntent(TodoContract.Intent.DraftScheduleChanged(day, start, 10))
        vm.handleIntent(TodoContract.Intent.DraftScheduleChanged(null, null, null))

        assertThat(vm.uiState.value.edit?.isDirty).isFalse()

        vm.handleIntent(TodoContract.Intent.SaveEdit)

        coVerify(exactly = 0) { todoRepository.setSchedules(any(), any(), any()) }
    }

    @Test
    fun `수정 시트의 알림이 거절되면 지난 알림 문구를 띄운다`() = runTest {
        coEvery { todoRepository.setSchedules(any(), any(), any()) } returns setOf("p1")
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.DraftScheduleChanged(day, start, 10))

        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SaveEdit)

            assertThat(awaitItem()).isInstanceOf(TodoContract.SideEffect.ShowMessage::class.java)
        }
    }

    @Test
    fun `피드백 성공은 시트를 닫아도 기록하며 길이는 실제 전송 입력 기준이다`() = runTest {
        val sent = CompletableDeferred<Unit>()
        val feedback = mockk<ReportRepository>()
        coEvery { feedback.send(any()) } coAnswers { sent.await() }
        val vm = viewModel(reportRepository = feedback)
        val text = "가".repeat(ReportRepository.MAX_INPUT_LENGTH + 10)

        vm.handleIntent(TodoContract.Intent.SendFeedback("  $text  "))
        assertThat(analytics.ofType("feedback_sent")).isEmpty()
        vm.handleIntent(TodoContract.Intent.CloseFeedbackSheet)
        sent.complete(Unit)
        yield()

        assertThat(analytics.single("feedback_sent")).containsExactly(
            "source", "home_prompt",
            "type", "other",
            "text_length", ReportRepository.MAX_INPUT_LENGTH,
        )
        assertThat(vm.uiState.value.feedbackStage).isNull()
    }

    @Test
    fun `피드백 전송 실패에는 성공 이벤트가 없다`() = runTest {
        val feedback = mockk<ReportRepository>()
        coEvery { feedback.send(any()) } throws IOException()
        val vm = viewModel(reportRepository = feedback)

        vm.handleIntent(TodoContract.Intent.SendFeedback("의견"))

        assertThat(analytics.ofType("feedback_sent")).isEmpty()
    }

    @Test
    fun `부모 체크 전이는 쓰기 성공 후 변경 전 스냅샷으로 기록한다`() = runTest {
        val written = CompletableDeferred<Unit>()
        val inbox = MutableStateFlow(listOf(parent))
        coEvery { todoRepository.setStatus("p1", TaskStatus.DONE) } coAnswers {
            written.await()
            inbox.value = listOf(parent.copy(status = TaskStatus.DONE))
            false
        }
        val vm = viewModel(inbox)

        vm.handleIntent(TodoContract.Intent.ToggleDone(parent.id))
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
                vm.handleIntent(TodoContract.Intent.ToggleSubtask(parent.subtasks.last().id))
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
        val inbox = MutableStateFlow(listOf(lastStepParent))
        coEvery { todoRepository.setStatus("s1", TaskStatus.DONE) } coAnswers {
            inbox.value = listOf(
                lastStepParent.copy(
                    status = TaskStatus.DONE,
                    subtasks = lastStepParent.subtasks.map { it.copy(isDone = true) },
                ),
            )
            yield()
            true
        }
        val vm = viewModel(inbox)

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(lastStepParent.subtasks.single().id))
        advanceUntilIdle()

        val events = analytics.ofType("task_status_changed")
        assertThat(events.map { it["task_id"] }).containsExactly("s1", "p1")
        val parentEvent = events.first { it["task_id"] == "p1" }
        assertThat(parentEvent["from"]).isEqualTo("active")
        assertThat(parentEvent["to"]).isEqualTo("done")
        assertThat(parentEvent["subtask_count"]).isEqualTo(1)
    }

    @Test
    fun `상세 챗은 실제 버튼 문구를 정한 초안의 하위 유무로 출처를 나눈다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.NavigateToChat.SplitTask(taskId = "p1", source = "detail_split_more"),
            )

            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s1"))
            vm.handleIntent(TodoContract.Intent.DraftDeleteSubtask("s2"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.NavigateToChat.SplitTask(taskId = "p1", source = "detail_split"),
            )
        }
    }

    @Test
    fun `빈 상태의 버튼은 요청 출처 empty_state로 챗을 연다`() = runTest {
        val vm = viewModel(inbox = flowOf(emptyList()))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.OpenChat)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.NavigateToChat.Open(source = "empty_state"))
        }
    }

    @Test
    fun `설명용 할 일의 쪼개기는 시트를 닫지 않고 챗도 열지 않는다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(isSample = true))))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
            vm.handleIntent(TodoContract.Intent.SplitTodo)
            assertThat(vm.uiState.value.edit?.origin?.id).isEqualTo("p1")
            expectNoEvents()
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
    fun `진입하면 로딩이 끝난 첫 상태에서 task_list_viewed를 진입당 한 번 찍는다`() = runTest {
        val inbox = MutableSharedFlow<List<Todo>>()
        val vm = viewModel(inbox)

        vm.handleIntent(TodoContract.Intent.Enter)
        assertThat(analytics.events).isEmpty()

        inbox.emit(listOf(parent, todo(id = "d1", status = TaskStatus.DONE)))
        assertThat(analytics.single("task_list_viewed")).containsExactly(
            "visible_count", 2,
            "active_count", 1,
            "subtask_visible_count", 1,
        )

        inbox.emit(emptyList())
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
            inbox = flowOf(listOf(parent, todo(id = "d1", status = TaskStatus.DONE))),
            doneHidden = flowOf(true),
        )

        vm.handleIntent(TodoContract.Intent.Enter)

        assertThat(analytics.single("task_list_viewed")["visible_count"]).isEqualTo(2)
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
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(remindAt = remindedAt))))

        vm.confirmDateSheet("p1", startTime = null, remindBeforeMinutes = 10)

        coVerify(exactly = 1) { todoRepository.setSchedules(day, null, mapOf("p1" to remindedAt)) }
    }

    @Test
    fun `시작 시각을 고르고 알림을 고르지 않으면 알림을 지운다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(remindAt = remindedAt))))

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
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(remindAt = remindedAt))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
    fun `목록에서 사라진 할 일의 밀기와 날짜 시트는 닫힌다`() = runTest {
        val inbox = MutableStateFlow(listOf(parent, todo(id = "p2")))
        val vm = viewModel(inbox)
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
        vm.handleIntent(TodoContract.Intent.OpenDateSheet("p2"))

        inbox.value = emptyList()
        yield()

        assertThat(vm.uiState.value.swipeOpenId).isNull()
        assertThat(vm.uiState.value.dateSheetTodoId).isNull()
    }

    @Test
    fun `다른 카드의 수정 시트를 열면 열린 밀기가 닫힌다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        (uiState.value.inbox as TodoInboxUiState.Success).collapsedIds

    @Test
    fun `선택 모드에 들어가면 메뉴와 밀기를 닫고 펼친 카드를 접으며, 끝나도 다시 펴지 않는다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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

        vm.handleIntent(TodoContract.Intent.ToggleDone(parent.id))
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.ToggleExpand("p1"))
        vm.handleIntent(TodoContract.Intent.ToggleSubtask(parent.subtasks.last().id))
        vm.handleIntent(TodoContract.Intent.OpenSwipe("p1"))
        vm.handleIntent(TodoContract.Intent.OpenDateSheet("p1"))
        vm.handleIntent(TodoContract.Intent.SwipeDelete("p1"))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS + 1)

        val state = vm.uiState.value
        assertThat((state.inbox as TodoInboxUiState.Success).completingIds).isEmpty()
        assertThat(state.edit).isNull()
        assertThat(state.swipeOpenId).isNull()
        assertThat(state.dateSheetTodoId).isNull()
        assertThat(vm.collapsedIds()).containsExactly("p1")
        assertThat(analytics.events).isEmpty()
        coVerify(exactly = 0) { todoRepository.delete(any()) }
    }

    @Test
    fun `선택 모드에서 카드를 누르면 선택이 켜지고 꺼진다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))))
        vm.select("p1")

        vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1", "p2", "d1")

        vm.handleIntent(TodoContract.Intent.ToggleSelectAll)
        assertThat(vm.uiState.value.selectedIds).isEmpty()
    }

    @Test
    fun `완료한 할 일을 숨기면 모두 선택은 보이는 카드만 고르고 지우기도 그것만 지운다`() = runTest {
        val vm = viewModel(
            inbox = flowOf(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))),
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
        val inbox = MutableStateFlow(listOf(parent, todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE)))
        val hidden = MutableStateFlow(false)
        val vm = viewModel(inbox, doneHidden = hidden)
        vm.select("p1", "d1")

        hidden.value = true
        yield()
        assertThat(vm.uiState.value.selectedIds).containsExactly("p1")

        inbox.value = listOf(todo(id = "p1", status = TaskStatus.DONE), todo(id = "p2"), todo(id = "d1", status = TaskStatus.DONE))
        yield()
        assertThat(vm.uiState.value.selectedIds).isEmpty()

        inbox.value = listOf(todo(id = "p1", status = TaskStatus.DONE), todo(id = "d1", status = TaskStatus.DONE))
        yield()
        assertThat(vm.uiState.value.selectedIds).isNull()
    }

    @Test
    fun `목록에서 빠진 할 일은 선택에서도 빠진다`() = runTest {
        val inbox = MutableStateFlow(listOf(parent, todo(id = "p2"), todo(id = "p3")))
        val vm = viewModel(inbox)
        vm.select("p1", "p2")

        inbox.value = listOf(todo(id = "p2"), todo(id = "p3"))
        yield()

        assertThat(vm.uiState.value.selectedIds).containsExactly("p2")
    }

    @Test
    fun `선택 중 목록이 비면 선택 모드와 한 번에 옮기기 시트가 닫힌다`() = runTest {
        val inbox = MutableStateFlow(listOf(parent))
        val vm = viewModel(inbox)
        vm.select("p1")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isTrue()

        inbox.value = emptyList()
        yield()

        assertThat(vm.uiState.value.selectedIds).isNull()
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isFalse()
    }

    @Test
    fun `고른 행이 모두 빠지면 한 번에 옮기기 시트가 닫힌다`() = runTest {
        val inbox = MutableStateFlow(listOf(parent, todo(id = "p2")))
        val vm = viewModel(inbox)
        vm.select("p1")
        vm.handleIntent(TodoContract.Intent.OpenSelectionDateSheet)
        assertThat(vm.uiState.value.isSelectionDateSheetVisible).isTrue()

        inbox.value = listOf(todo(id = "p2"))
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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"), todo(id = "p3"))))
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
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(remindAt = remindedAt), todo(id = "p2", remindAt = other))))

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
        val vm = viewModel(inbox = flowOf(listOf(parent, todo(id = "p2"), todo(id = "p3"))))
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
    fun `채팅은 고른 순서와 무관하게 목록 순서로 샘플 없이 넘기고 선택 모드를 먼저 끝낸다`() = runTest {
        val done = todo(id = "d", status = TaskStatus.DONE, completedAt = remindedAt)
        val vm = viewModel(inbox = flowOf(listOf(todo(id = "a"), todo(id = "s", isSample = true), todo(id = "b"), done)))
        vm.sideEffect.test {
            vm.select("d", "b", "s", "a")
            awaitDismissUndo()

            vm.handleIntent(TodoContract.Intent.SendSelectedToChat)

            assertThat(vm.uiState.value.selectedIds).isNull()
            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.NavigateToChat.AttachTasks(taskIds = listOf("a", "b", "d"), source = "todo_select"),
            )
            expectNoEvents()
        }
    }

    @Test
    fun `채팅은 10개를 넘으면 목록 순서로 앞의 10개만 넘긴다`() = runTest {
        val ids = (1..11).map { "t%02d".format(it) }
        val vm = viewModel(inbox = flowOf(listOf(todo(id = "s", isSample = true)) + ids.map { todo(id = it) }))
        vm.sideEffect.test {
            vm.select(*(ids + "s").reversed().toTypedArray())
            awaitDismissUndo()

            vm.handleIntent(TodoContract.Intent.SendSelectedToChat)

            assertThat(awaitItem()).isEqualTo(
                TodoContract.SideEffect.NavigateToChat.AttachTasks(taskIds = ids.take(10), source = "todo_select"),
            )
            expectNoEvents()
        }
    }

    @Test
    fun `넘길 할 일이 없으면 채팅을 누를 수 없고 눌러도 선택 모드에 머문다`() = runTest {
        val vm = viewModel(inbox = flowOf(listOf(todo(id = "s", isSample = true), todo(id = "p2"))))
        vm.sideEffect.test {
            vm.select()
            awaitDismissUndo()
            assertThat(vm.uiState.value.selectionChatIds).isEmpty()

            vm.handleIntent(TodoContract.Intent.ToggleSelected("s"))
            assertThat(vm.uiState.value.selectionChatIds).isEmpty()
            vm.handleIntent(TodoContract.Intent.SendSelectedToChat)

            assertThat(vm.uiState.value.selectedIds).containsExactly("s")
            expectNoEvents()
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
        val vm = viewModel(inbox = flowOf(listOf(parent.copy(remindAt = remindedAt), todo(id = "p2", remindAt = other))))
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
    fun `NavigateToNotice는 메뉴를 닫고 소식 목록으로 이동한다`() = runTest {
        val viewModel = viewModel()
        viewModel.handleIntent(TodoContract.Intent.OpenMenu)

        viewModel.sideEffect.test {
            viewModel.handleIntent(TodoContract.Intent.NavigateToNotice)

            assertThat(viewModel.uiState.value.isMenuVisible).isFalse()
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.NavigateToNotice)
            cancelAndIgnoreRemainingEvents()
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
    fun `동의에 답한 적이 있으면 시트도 OS 권한도 묻지 않는다`() = runTest {
        listOf(true, false).forEach { answered ->
            pushEnabled.value = answered
            val vm = viewModel()
            vm.sideEffect.test {
                vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
                expectNoEvents()
            }
            assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
        }
    }

    @Test
    fun `묻기 전이면 OS 권한 대신 동의 시트를 띄우고 답한 뒤에는 다시 띄우지 않는다`() = runTest {
        pushEnabled.value = null
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            expectNoEvents()
        }
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isTrue()

        vm.handleIntent(TodoContract.Intent.DeclinePushPermission)
        vm.handleIntent(TodoContract.Intent.NotificationPermissionChanged(false))
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
    }

    @Test
    fun `동의하면 저장하고 권한이 허용되지 않았을 때만 권한 요청을 보낸다`() = runTest {
        listOf(false to true, true to false, null to true).forEach { (granted, asks) ->
            pushEnabled.value = null
            val vm = viewModel()
            vm.sideEffect.test {
                vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(granted))
                vm.handleIntent(TodoContract.Intent.AcceptPushPermission)
                if (asks) {
                    assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.RequestNotificationPermission)
                } else {
                    expectNoEvents()
                }
            }
            assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
            assertThat(pushEnabled.value).isTrue()
        }
    }

    @Test
    fun `다음에 할게요는 거절로 저장하고 OS 권한을 묻지 않는다`() = runTest {
        pushEnabled.value = null
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
            vm.handleIntent(TodoContract.Intent.DeclinePushPermission)
            expectNoEvents()
        }
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
        assertThat(pushEnabled.value).isFalse()
    }

    @Test
    fun `다른 시트가 떠 있으면 동의 시트를 미루고 화면 복귀에서 띄운다`() = runTest {
        pushEnabled.value = null
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()

        vm.handleIntent(TodoContract.Intent.DismissSheets)
        vm.handleIntent(TodoContract.Intent.NotificationPermissionChanged(false))
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isTrue()
    }

    @Test
    fun `답하지 않고 탭을 떠나 닫힌 동의 시트는 거절로 저장되고 다시 뜨지 않는다`() = runTest {
        pushEnabled.value = null
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))

        vm.handleIntent(TodoContract.Intent.DismissSheets)
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
        assertThat(pushEnabled.value).isFalse()

        vm.handleIntent(TodoContract.Intent.NotificationPermissionChanged(false))
        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isFalse()
    }

    @Test
    fun `동의 저장이 실패하면 시트를 남기고 권한을 묻지 않는다`() = runTest {
        pushEnabled.value = null
        val failure = IOException("write failed")
        coEvery { settingsPreferences.setPushEnabled(any()) } throws failure
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))

        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.AcceptPushPermission)
            expectNoEvents()
        }

        assertThat(vm.uiState.value.isPushPermissionSheetVisible).isTrue()
        verify { crashReporter.recordException(failure) }
    }

    @Test
    fun `동의 시트가 떠 있으면 피드백 시트를 띄우지 않는다`() = runTest {
        pushEnabled.value = null
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val vm = viewModel(checkFeedbackDue = feedbackDue)
        vm.handleIntent(TodoContract.Intent.CheckNotificationPermission(false))

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        assertThat(vm.uiState.value.feedbackStage).isNull()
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
        }
    }

    @Test
    fun `Inbox 카드는 남은 시간·진행도·미완료 하위와 커밋 전 완료를 담는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.ToggleSubtask("s2"))

        val card = (vm.uiState.value.inbox as TodoInboxUiState.Success).visibleCards(doneHidden = false).single()
        assertThat(card.minutes).isEqualTo(35)
        assertThat(card.progress).isEqualTo(SubtaskProgress(done = 1, total = 2))
        assertThat(card.pendingSubtasks).containsExactly(SubtaskUiState(id = "s2", title = "Step", completing = true))
        assertThat(card.completing).isFalse()
    }

    private val inbox = Source.Widget(remainingCount = 4, kind = "inbox")

    @Test
    fun `추가 요청은 추가 시트를 열고 widget_add_opened를 inbox로 한 번 남긴다`() = runTest {
        coEvery { addTodo(any(), any(), any()) } returns "new-id"
        val vm = viewModel()

        vm.onExternalRequest(TodoRequest.Add(id = "r1", source = inbox))
        vm.onExternalRequest(TodoRequest.Add(id = "r1", source = inbox))

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.single("widget_add_opened"))
            .containsExactly("remaining_count", 4, "widget_kind", "inbox", "add_target", "inbox").inOrder()

        vm.handleIntent(TodoContract.Intent.SubmitNewTodo(title = "우유", estimatedMinutes = null, memo = null))
        assertThat(analytics.single("task_created")["source"]).isEqualTo("manual")
    }

    @Test
    fun `탭 열기 요청은 시트를 열지 않고 widget_opened를 home으로 남긴다`() = runTest {
        val vm = viewModel()

        vm.onExternalRequest(TodoRequest.ShowInbox(id = "r1", source = inbox))

        assertThat(vm.uiState.value.isAddSheetVisible).isFalse()
        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.single("widget_opened"))
            .containsExactly("target", "home", "remaining_count", 4, "widget_kind", "inbox").inOrder()
        assertThat(analytics.ofType("widget_add_opened")).isEmpty()
    }

    @Test
    fun `복원된 ViewModel은 이미 처리한 요청 id를 다시 처리하지 않는다`() = runTest {
        val savedStateHandle = SavedStateHandle()
        viewModel(savedStateHandle = savedStateHandle).onExternalRequest(TodoRequest.Add(id = "r1", source = inbox))

        val restored = viewModel(savedStateHandle = savedStateHandle)
        restored.onExternalRequest(TodoRequest.Add(id = "r1", source = inbox))

        assertThat(restored.uiState.value.isAddSheetVisible).isFalse()
        assertThat(analytics.ofType("widget_add_opened")).hasSize(1)
    }

    @Test
    fun `열린 수정 시트는 새 요청이 저장 없이 닫는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(TodoContract.Intent.EditTodo("p1"))
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("바뀐 제목"))

        vm.onExternalRequest(TodoRequest.ShowInbox(id = "r1"))

        assertThat(vm.uiState.value.edit).isNull()
        coVerify(exactly = 0) { todoRepository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun `출처 없는 요청은 같은 화면을 열되 진입 이벤트를 남기지 않는다`() = runTest {
        val vm = viewModel()

        vm.onExternalRequest(TodoRequest.ShowInbox(id = "r1"))
        vm.onExternalRequest(TodoRequest.Add(id = "r2"))

        assertThat(vm.uiState.value.isAddSheetVisible).isTrue()
        assertThat(analytics.ofType("widget_opened") + analytics.ofType("widget_add_opened")).isEmpty()
    }

    @Test
    fun `피드백을 청하지 않은 탭 진입에서 리뷰 대상이면 인앱 리뷰를 청한다`() = runTest {
        val claim = mockk<ClaimReviewPromptUseCase>()
        coEvery { claim() } returns true
        val vm = viewModel(claimReviewPrompt = claim)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.RequestInAppReview)
        }
    }

    @Test
    fun `피드백 시트를 띄우는 진입에서는 리뷰를 판정하지 않는다`() = runTest {
        val feedbackDue = mockk<CheckFeedbackDueUseCase>()
        coEvery { feedbackDue() } returns true
        val claim = mockk<ClaimReviewPromptUseCase>(relaxed = true)
        val vm = viewModel(checkFeedbackDue = feedbackDue, claimReviewPrompt = claim)

        vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)

        assertThat(vm.uiState.value.feedbackStage).isEqualTo(FeedbackStageUiState.Ask)
        coVerify(exactly = 0) { claim() }
    }

    @Test
    fun `리뷰 판정이 실패하면 리뷰를 청하지 않고 넘어간다`() = runTest {
        val claim = mockk<ClaimReviewPromptUseCase>()
        coEvery { claim() } throws IllegalStateException("db")
        val vm = viewModel(claimReviewPrompt = claim)
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.CheckFeedbackDue)
            expectNoEvents()
        }
    }
}
