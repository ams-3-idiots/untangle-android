package com.untangle.feature.todo.presentation.edit

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class EditTodoViewModelTest {

    private val todoRepository: TodoRepository = mockk(relaxed = true)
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

    private val otherDay = LocalDate.of(2030, 1, 2)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(stored: Todo = parent): EditTodoViewModel {
        coEvery { todoRepository.getTodo(stored.id) } returns stored
        return EditTodoViewModel(
            saveTodoEditUseCase = SaveTodoEditUseCase(todoRepository),
            todoRepository = todoRepository,
            analyticsHelper = analytics,
        )
    }

    private fun EditTodoViewModel.draft(): Todo = checkNotNull(uiState.value.edit).draft

    @Test
    fun `지워진 할 일은 시트를 열지 않고 상세 계측을 보내지 않는다`() = runTest {
        coEvery { todoRepository.getTodo("missing") } returns null
        val vm = viewModel()

        vm.sideEffect.test {
            vm.handleIntent(EditTodoContract.Intent.Open("missing"))
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
        }

        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.ofType("task_detail_viewed")).isEmpty()
        assertThat(analytics.ofType("todo_edit_opened")).isEmpty()
    }

    @Test
    fun `보관된 할 일은 시트를 열지 않고 상세 계측을 보내지 않는다`() = runTest {
        val vm = viewModel(todo(id = "a1", status = TaskStatus.ARCHIVED))

        vm.sideEffect.test {
            vm.handleIntent(EditTodoContract.Intent.Open("a1"))
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
        }

        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.ofType("task_detail_viewed")).isEmpty()
        assertThat(analytics.ofType("todo_edit_opened")).isEmpty()
    }

    @Test
    fun `열린 동안 지워진 할 일에는 저장하지 않고 이벤트와 안내도 없다`() = runTest {
        val vm = viewModel()
        coEvery { todoRepository.getTodo("p1") } returnsMany listOf(parent, null)
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftTitleChanged("고친 제목"))
        analytics.events.clear()

        vm.sideEffect.test {
            vm.handleIntent(EditTodoContract.Intent.SaveEdit)
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
            expectNoEvents()
        }

        coVerify(exactly = 0) { todoRepository.updateDetails(any(), any(), any(), any()) }
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `같은 id로 다시 열면 편집 중인 초안을 지킨다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftTitleChanged("고친 제목"))

        vm.handleIntent(EditTodoContract.Intent.Open("p1"))

        assertThat(vm.draft().title).isEqualTo("고친 제목")
        assertThat(analytics.ofType("task_detail_viewed")).hasSize(1)
    }

    @Test
    fun `다른 할 일을 읽는 중에 원래 할 일로 돌아오면 늦게 온 결과가 초안을 덮지 않는다`() = runTest {
        val slowRead = CompletableDeferred<Todo?>()
        coEvery { todoRepository.getTodo("p2") } coAnswers { slowRead.await() }
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftTitleChanged("고친 제목"))

        vm.handleIntent(EditTodoContract.Intent.Open("p2"))
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        slowRead.complete(todo(id = "p2"))

        assertThat(vm.draft().title).isEqualTo("고친 제목")
    }

    @Test
    fun `읽는 중에 닫으면 늦게 온 결과가 시트를 열지 않는다`() = runTest {
        val slowRead = CompletableDeferred<Todo?>()
        coEvery { todoRepository.getTodo("p2") } coAnswers { slowRead.await() }
        val vm = viewModel()

        vm.handleIntent(EditTodoContract.Intent.Open("p2"))
        vm.handleIntent(EditTodoContract.Intent.Close)
        slowRead.complete(todo(id = "p2"))

        assertThat(vm.uiState.value.edit).isNull()
        assertThat(analytics.ofType("task_detail_viewed")).isEmpty()
    }

    @Test
    fun `다른 날 할 일의 알림은 그 날짜 위의 시각으로 저장한다`() = runTest {
        coEvery { todoRepository.setRemindAt(any(), any()) } returns true
        val vm = viewModel(todo(id = "o1", plannedFor = otherDay))

        listOf(LocalTime.of(15, 0), LocalTime.of(2, 0)).forEach { time ->
            val expected = otherDay.atTime(time).atZone(ZoneId.systemDefault()).toInstant()
            vm.handleIntent(EditTodoContract.Intent.Open("o1"))
            vm.handleIntent(EditTodoContract.Intent.DraftReminderChanged(time))
            assertThat(vm.draft().remindAt).isEqualTo(expected)

            vm.handleIntent(EditTodoContract.Intent.SaveEdit)

            coVerify(exactly = 1) { todoRepository.setRemindAt("o1", expected) }
        }
    }

    @Test
    fun `날짜 없는 할 일의 알림은 논리적 오늘 위에 놓인다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))

        vm.handleIntent(EditTodoContract.Intent.DraftReminderChanged(LocalTime.of(15, 0)))

        val expected = LocalDate.now().atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant()
        assertThat(vm.draft().remindAt).isEqualTo(expected)
    }

    @Test
    fun `다른 날 할 일을 열면 상세 조회가 읽은 할 일의 샘플과 쪼갬 여부를 싣는다`() = runTest {
        val vm = viewModel(parent.copy(id = "o1", isSample = true, plannedFor = otherDay))

        vm.handleIntent(EditTodoContract.Intent.Open("o1"))

        assertThat(analytics.single("task_detail_viewed")).containsExactly(
            "task_id", "o1",
            "is_sample", true,
            "is_split", true,
        )
        assertThat(analytics.single("todo_edit_opened")).containsExactly(
            "task_id", "o1",
            "is_sample", true,
            "is_split", true,
        )
    }

    @Test
    fun `다른 날 할 일의 상태를 시트에서 바꾸면 그 할 일의 값으로 상태 변경을 기록한다`() = runTest {
        val vm = viewModel(parent.copy(id = "o1", isSample = true, plannedFor = otherDay))
        vm.handleIntent(EditTodoContract.Intent.Open("o1"))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.DraftToggleDone)
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

        val params = analytics.single("task_status_changed")
        assertThat(params["task_id"]).isEqualTo("o1")
        assertThat(params["is_sample"]).isEqualTo(true)
        assertThat(params["is_split"]).isEqualTo(true)
        assertThat(params["subtask_count"]).isEqualTo(2)
    }

    @Test
    fun `편집 시트 저장은 부모와 기존 하위의 완료 변경을 전이 전 값으로 찍는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.DraftToggleDone)
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask("s1"))
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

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
            "reset_date", null,
            "source", null,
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
            "reset_date", null,
            "source", null,
        )
    }

    @Test
    fun `샘플 할 일의 편집 이벤트는 부모와 하위 모두 is_sample true를 싣는다`() = runTest {
        val vm = viewModel(parent.copy(isSample = true))
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        assertThat(analytics.single("task_detail_viewed")["is_sample"]).isEqualTo(true)
        assertThat(analytics.single("todo_edit_opened")["is_sample"]).isEqualTo(true)
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.DraftToggleDone)
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask("s1"))
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

        val events = analytics.ofType("task_status_changed")
        assertThat(events).hasSize(2)
        assertThat(events.map { it["is_sample"] }).containsExactly(true, true)
    }

    @Test
    fun `수동 하위작업은 실제 저장 id로 생성과 완료를 기록한다`() = runTest {
        coEvery { todoRepository.add(any(), any(), any(), any()) } returns "persisted-child"
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.DraftAddSubtask("새 단계"))
        val newId = vm.draft().subtasks.last().id
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask(newId))
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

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
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.DraftToggleDone)
        vm.handleIntent(EditTodoContract.Intent.DraftToggleDone)
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask("s2"))
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask("s2"))
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `열린 편집 시트만 기록하며 저장 뒤 경과 시간을 붙인다`() = runTest {
        coEvery { todoRepository.getTodo("missing") } returns null
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("missing"))
        assertThat(analytics.ofType("todo_edit_opened")).isEmpty()

        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        assertThat(analytics.single("todo_edit_opened")).containsExactly("task_id", "p1", "is_sample", false, "is_split", true)
        vm.handleIntent(EditTodoContract.Intent.DraftMemoChanged("  준비물  "))
        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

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
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftAddSubtask("단계"))
        vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask(vm.draft().subtasks.last().id))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.SaveEdit)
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
                vm.handleIntent(EditTodoContract.Intent.Open("p1"))
                vm.handleIntent(EditTodoContract.Intent.DraftAddSubtask("단계"))
                vm.handleIntent(EditTodoContract.Intent.DraftToggleSubtask(vm.draft().subtasks.last().id))
                analytics.events.clear()
                vm.handleIntent(EditTodoContract.Intent.SaveEdit)
                advanceUntilIdle()
            }
        }

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `초안에서 추가 후 지운 하위행과 공백 제목은 수정으로 세지 않는다`() = runTest {
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftAddSubtask("단계"))
        vm.handleIntent(EditTodoContract.Intent.DraftDeleteSubtask(vm.draft().subtasks.last().id))
        vm.handleIntent(EditTodoContract.Intent.DraftTitleChanged("  "))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `거부된 알림 수정은 편집 필드에 없고 함께 저장한 메모만 기록한다`() = runTest {
        coEvery { todoRepository.setRemindAt(any(), any()) } returns false
        val vm = viewModel()
        vm.handleIntent(EditTodoContract.Intent.Open("p1"))
        vm.handleIntent(EditTodoContract.Intent.DraftReminderChanged(LocalTime.NOON))
        vm.handleIntent(EditTodoContract.Intent.DraftMemoChanged("메모"))
        analytics.events.clear()

        vm.handleIntent(EditTodoContract.Intent.SaveEdit)

        assertThat(analytics.single("task_edited")["fields"]).isEqualTo("memo")
        assertThat(analytics.ofType("reminder_set")).isEmpty()
    }

    @Test
    fun `상세 챗은 실제 버튼 문구를 정한 초안의 하위 유무로 출처를 나눈다`() = runTest {
        val vm = viewModel()
        vm.sideEffect.test {
            vm.handleIntent(EditTodoContract.Intent.Open("p1"))
            vm.handleIntent(EditTodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
            assertThat(awaitItem()).isEqualTo(
                EditTodoContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split_more")),
            )

            vm.handleIntent(EditTodoContract.Intent.Open("p1"))
            vm.handleIntent(EditTodoContract.Intent.DraftDeleteSubtask("s1"))
            vm.handleIntent(EditTodoContract.Intent.DraftDeleteSubtask("s2"))
            vm.handleIntent(EditTodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
            assertThat(awaitItem()).isEqualTo(
                EditTodoContract.SideEffect.Navigate(ChatRoute(itemId = "p1", source = "detail_split")),
            )
        }
    }

    @Test
    fun `설명용 할 일의 쪼개기는 id 없이 splitIntro로 챗을 연다`() = runTest {
        val vm = viewModel(parent.copy(isSample = true))
        vm.sideEffect.test {
            vm.handleIntent(EditTodoContract.Intent.Open("p1"))
            vm.handleIntent(EditTodoContract.Intent.DraftDeleteSubtask("s1"))
            vm.handleIntent(EditTodoContract.Intent.DraftDeleteSubtask("s2"))
            vm.handleIntent(EditTodoContract.Intent.SplitTodo)
            assertThat(awaitItem()).isEqualTo(EditTodoContract.SideEffect.Dismissed)
            assertThat(awaitItem()).isEqualTo(
                EditTodoContract.SideEffect.Navigate(ChatRoute(splitIntro = true, source = "detail_split")),
            )
        }
    }
}
