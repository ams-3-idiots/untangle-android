package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ConsiderFeedbackPromptUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.SetTodoReminderUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** `Dispatchers.setMain(UnconfinedTestDispatcher())`가 모든 `viewModelScope.launch`를 동기적으로 끝까지 돌린다. */
class TodoViewModelTest {

    private val repository: TodoRepository = mockk(relaxUnitFun = true)
    private val considerFeedbackPrompt: ConsiderFeedbackPromptUseCase = mockk()
    private val feedback: FeedbackRepository = mockk(relaxed = true)
    private val analytics = RecordingAnalyticsHelper()

    /** 시계를 고정해야 "지난 시각"이 달력이 아니라 이 값 기준으로 결정된다. */
    private val clock = Clock.fixed(
        LocalDateTime.of(2026, 9, 9, 10, 0).atZone(ZoneId.systemDefault()).toInstant(),
        ZoneId.systemDefault(),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // 빈 스트림 2종이라도 combine은 한 번 방출한다(isLoading -> false).
        every { repository.observeHomeTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())
        coEvery { considerFeedbackPrompt(any()) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * [gate]를 인자로 받는 이유: 챗 자동 오픈은 **프로세스당 1회**라 그 규칙을 검증하려면 여러
     * ViewModel 인스턴스가 하나의 게이트를 공유하는 상황(홈 엔트리 재생성)을 만들 수 있어야 한다.
     */
    private fun vm(gate: ChatAutoOpenGate = ChatAutoOpenGate()) = TodoViewModel(
        observeHomeTodos = ObserveHomeTodosUseCase(repository),
        addTodo = AddTodoUseCase(repository),
        toggleTodo = ToggleTodoUseCase(repository),
        saveTodoEdit = SaveTodoEditUseCase(
            repository = repository,
            updateTodo = UpdateTodoUseCase(repository),
            toggleTodo = ToggleTodoUseCase(repository),
            setReminder = SetTodoReminderUseCase(repository, clock),
        ),
        setReminder = SetTodoReminderUseCase(repository, clock),
        repository = repository,
        considerFeedbackPrompt = considerFeedbackPrompt,
        feedback = feedback,
        chatAutoOpenGate = gate,
        analytics = analytics,
    )

    private fun TodoViewModel.openEdit(id: String) = handleIntent(TodoContract.Intent.EditTodo(id))

    /** 초안은 **목록에 있는** 카드를 열 때만 생긴다 — 스냅샷 없이는 시트가 그릴 값이 없다. */
    private fun openedVm(target: Todo = activeTodo("t1")): TodoViewModel {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(target))
        return vm().also { it.openEdit(target.id) }
    }

    // 수정 시트의 편집은 초안이다 — Room에 닿는 것은 ✓(SaveEdit)와 쪼개기뿐이다.

    @Test
    fun draftEdits_touchNothingInRoom() = runTest {
        val vm = openedVm()

        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("새 제목"))
        vm.handleIntent(TodoContract.Intent.DraftMemoChanged("메모"))
        vm.handleIntent(TodoContract.Intent.DraftMinutesChanged(30))
        vm.handleIntent(TodoContract.Intent.DraftAddSubtask("1단계"))
        vm.handleIntent(TodoContract.Intent.DraftToggleDone)
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.add(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
        val draft = requireNotNull(vm.uiState.value.editDraft)
        assertThat(draft.title).isEqualTo("새 제목")
        assertThat(draft.isDone).isTrue()
        assertThat(draft.subtasks.single().remoteId).isNull()
    }

    @Test
    fun draftReminder_setsAndClears() = runTest {
        val vm = openedVm()

        vm.handleIntent(TodoContract.Intent.DraftReminderChanged(LocalTime.of(19, 0)))
        assertThat(vm.uiState.value.editDraft?.remindAt).isEqualTo(LocalTime.of(19, 0))

        vm.handleIntent(TodoContract.Intent.DraftReminderChanged(null))
        assertThat(vm.uiState.value.editDraft?.remindAt).isNull()
    }

    @Test
    fun draftToggleSubtask_skipsTheDeferredCommitPathOfHomeCards() = runTest {
        // 시트 안의 체크는 쓰기가 없으니 유예할 것도 없다 — 표시만 즉시 바뀐다.
        every { repository.observeSubtasks() } returns flowOf(listOf(step("sub-1")))
        val vm = openedVm()
        val localKey = requireNotNull(vm.uiState.value.editDraft).subtasks.single().localKey

        vm.handleIntent(TodoContract.Intent.DraftToggleSubtask(localKey))
        advanceUntilIdle()

        assertThat(vm.uiState.value.completingIds).isEmpty()
        assertThat(requireNotNull(vm.uiState.value.editDraft).subtasks.single().isDone).isTrue()
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
    }

    @Test
    fun saveEdit_commitsTheChangedFields_andClosesTheSheet() = runTest {
        val vm = openedVm()
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("새 제목"))

        vm.handleIntent(TodoContract.Intent.SaveEdit)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = null, estimatedMinutes = null)
        }
        assertThat(vm.uiState.value.editDraft).isNull()
        assertThat(vm.uiState.value.editTargetId).isNull()
    }

    @Test
    fun requestCloseEdit_withAnUntouchedDraft_closesWithoutAsking() = runTest {
        val vm = openedVm()

        vm.handleIntent(TodoContract.Intent.RequestCloseEdit)

        assertThat(vm.uiState.value.isDiscardPromptOpen).isFalse()
        assertThat(vm.uiState.value.editDraft).isNull()
    }

    @Test
    fun requestCloseEdit_withChanges_asksFirst_andDiscardWritesNothing() = runTest {
        val vm = openedVm()
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("새 제목"))

        vm.handleIntent(TodoContract.Intent.RequestCloseEdit)

        assertThat(vm.uiState.value.isDiscardPromptOpen).isTrue()
        assertThat(vm.uiState.value.editDraft).isNotNull()

        vm.handleIntent(TodoContract.Intent.ConfirmDiscard)
        advanceUntilIdle()

        assertThat(vm.uiState.value.editDraft).isNull()
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun dismissDiscardPrompt_keepsTheSheetOpenWithItsDraft() = runTest {
        val vm = openedVm()
        vm.handleIntent(TodoContract.Intent.DraftMemoChanged("메모"))
        vm.handleIntent(TodoContract.Intent.RequestCloseEdit)

        vm.handleIntent(TodoContract.Intent.DismissDiscardPrompt)

        assertThat(vm.uiState.value.isDiscardPromptOpen).isFalse()
        assertThat(requireNotNull(vm.uiState.value.editDraft).memo).isEqualTo("메모")
    }

    @Test
    fun splitTodo_commitsTheDraftBeforeHandingOverToChat() = runTest {
        // AI가 하위작업을 붙이는 동안 초안이 남아 있으면 그 편집이 통째로 사라진다.
        val vm = openedVm()
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("새 제목"))

        vm.handleIntent(TodoContract.Intent.SplitTodo)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = null, estimatedMinutes = null)
        }
        assertThat(vm.uiState.value.editDraft).isNull()
        vm.sideEffect.test {
            assertThat(awaitItem())
                .isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute(itemId = "t1")))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deleteFromEdit_staysOutsideTheDraft_andDeletesImmediately() = runTest {
        val vm = openedVm()
        vm.handleIntent(TodoContract.Intent.DraftTitleChanged("버릴 제목"))

        vm.handleIntent(TodoContract.Intent.DeleteFromEdit)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.delete("t1") }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        assertThat(vm.uiState.value.editDraft).isNull()
    }

    // 대상 id만 남으면 화면에 없는 시트가 "열린 채"로 래치된다 — 홈이 다시 컴포즈되는 순간(다른
    // 목적지에서 뒤로가기) 그 시트가 되살아난다.

    @Test
    fun editTarget_thatLeavesTheHomeList_isDropped_soTheSheetCannotComeBack() = runTest {
        val home = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeHomeTasks(any()) } returns home
        val vm = vm()
        vm.openEdit("t1")
        assertThat(vm.uiState.value.editDraft).isNotNull()

        home.value = emptyList()
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isNull()
        assertThat(vm.uiState.value.editDraft).isNull()
    }

    @Test
    fun editTarget_movedToDone_keepsTheSheetOpen() = runTest {
        // 프룬 범위는 활성 ∪ 완료다 — 지연 커밋 마크처럼 "미완료"로 좁히면
        // 시트 안에서 완료된 할 일이 시트를 스스로 닫는다. 전이는 한 스트림의 한 방출로 온다.
        val home = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeHomeTasks(any()) } returns home
        val vm = vm()
        vm.openEdit("t1")

        home.value = listOf(activeTodo("t1").copy(status = TaskStatus.DONE))
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
        assertThat(vm.uiState.value.editDraft).isNotNull()
    }

    @Test
    fun editTodo_openedForAListedCard_isNotUndoneByTheNextEmission() = runTest {
        // 시트를 여는 유일한 경로가 **목록에 있는 카드 탭**이라는 것이 프룬의 안전 근거다 — 대상이
        // 이미 방출 안에 있으므로 방금 연 시트가 닫힐 수 없다. 여는 쪽이 방출보다 앞서게 되면
        // (insert 직후 그 항목의 시트로 직행하는 경로 등) 이 계약이 깨지므로 함께 고정한다.
        val home = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeHomeTasks(any()) } returns home
        val vm = vm()

        vm.openEdit("t1")
        home.value = listOf(activeTodo("t1").copy(memo = "메모"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
    }

    @Test
    fun submitNewTodo_closesSheet_andInsertsWithoutAnImportanceArgument() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"
        val vm = vm()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(
                title = "우유 사기",
                estimatedMinutes = 25,
                memo = "메모",
                remindAt = null,
            ),
        )

        assertThat(vm.uiState.value.isAddSheetOpen).isFalse()
        coVerify(exactly = 1) {
            repository.add(title = "우유 사기", estimatedMinutes = 25, parentId = null, memo = "메모")
        }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    @Test
    fun submitNewTodo_withAPastReminder_stillCreatesTheTodo_andWarns() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"
        val vm = vm()

        vm.sideEffect.test {
            vm.handleIntent(
                TodoContract.Intent.SubmitNewTodo(
                    title = "우유 사기",
                    estimatedMinutes = null,
                    memo = null,
                    remindAt = LocalTime.of(9, 0),
                ),
            )
            advanceUntilIdle()

            assertThat(awaitItem()).isInstanceOf(TodoContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 1) { repository.add(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    // 저장 경로의 거부 = "값이 안 바뀌고 안내가 뜬다" — 초안은 시트와 함께 이미 사라졌다.

    @Test
    fun saveEdit_withAPastReminder_writesNothing_andWarns() = runTest {
        val vm = openedVm(activeTodo("t1"))

        vm.handleIntent(TodoContract.Intent.DraftReminderChanged(LocalTime.of(9, 0)))
        vm.sideEffect.test {
            vm.handleIntent(TodoContract.Intent.SaveEdit)
            advanceUntilIdle()

            assertThat(awaitItem()).isInstanceOf(TodoContract.SideEffect.ShowMessage::class.java)
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    @Test
    fun saveEdit_withAClearedReminder_writesNull() = runTest {
        val saved = LocalDateTime.of(2026, 9, 9, 19, 0).atZone(ZoneId.systemDefault()).toInstant()
        val vm = openedVm(activeTodo("t1").copy(remindAt = saved))
        assertThat(vm.uiState.value.editDraft?.remindAt).isEqualTo(LocalTime.of(19, 0))

        vm.handleIntent(TodoContract.Intent.DraftReminderChanged(null))
        vm.handleIntent(TodoContract.Intent.SaveEdit)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.setRemindAt("t1", null) }
    }

    @Test
    fun considerAutoOpenChat_onEmptyHome_opensAChatWithNoArguments() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        vm.sideEffect.test {
            // 인자 없는 ChatRoute — 어떤 플로우로 시작할지는 chat이 스스로 판정한다.
            assertThat(awaitItem())
                .isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute()))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun considerAutoOpenChat_firesOnlyOnce_evenIfAskedAgain() = runTest {
        val vm = vm()

        // 호스트는 홈 상태가 바뀔 때마다 다시 물어본다.
        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)
        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        vm.sideEffect.test {
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute()))
            expectNoEvents()
        }
    }

    @Test
    fun considerAutoOpenChat_isProcessWide_notPerViewModel() = runTest {
        // 홈 엔트리가 폐기됐다 다시 만들어져도(보관함 왕복 등) 사용자가 방금 닫은 챗이 되돌아오면
        // 안 된다 — 그래서 가드는 ViewModel이 아니라 @Singleton 홀더에 있다.
        val gate = ChatAutoOpenGate()
        vm(gate).handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        val recreated = vm(gate)
        recreated.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        recreated.sideEffect.test { expectNoEvents() }
    }

    @Test
    fun considerAutoOpenChat_whenHomeIsNotEmpty_doesNothing() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(todo(id = "a1")))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        vm.sideEffect.test { expectNoEvents() }
    }

    @Test
    fun considerAutoOpenChat_whileStillLoading_doesNothing_andKeepsTheGateUnused() = runTest {
        // 로딩 중의 빈 목록은 "오늘 0개"가 아니라 "아직 모른다"라 띄우면 안 된다.
        every { repository.observeSubtasks() } returns emptyFlow()
        val gate = ChatAutoOpenGate()
        val loading = vm(gate)

        loading.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        assertThat(loading.uiState.value.isLoading).isTrue()
        loading.sideEffect.test { expectNoEvents() }

        // 실패한 시도가 게이트를 태우지 않아야 방출이 도착한 뒤에 띄울 수 있다.
        every { repository.observeSubtasks() } returns flowOf(emptyList())
        val loaded = vm(gate)
        loaded.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        loaded.sideEffect.test {
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute()))
            cancelAndIgnoreRemainingEvents()
        }
    }

    // 유예 창의 요지는 쓰기가 아직 일어나지 않는다는 것이다 — 카드는 `active`에 남아 제자리에서
    // 체크로 그려지고, 카드를 눈에 띄게 옮기는 것은 그 뒤의 Room 방출이다.

    @Test
    fun toggleDone_marksTheCardCompleting_andDefersTheWrite() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))

        assertThat(vm.uiState.value.completingIds).containsExactly("t1")
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS - 1)
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }

        advanceUntilIdle()
        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.DONE) }
    }

    @Test
    fun toggleDone_tappedAgainInsideTheWindow_cancelsWithoutWriting() = runTest {
        val vm = vm()
        val todo = activeTodo("t1")

        vm.handleIntent(TodoContract.Intent.ToggleDone(todo))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS / 2)
        vm.handleIntent(TodoContract.Intent.ToggleDone(todo))

        assertThat(vm.uiState.value.completingIds).isEmpty()
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
    }

    @Test
    fun toggleDone_onADoneTodo_uncheckImmediately_withNoHold() = runTest {
        val vm = vm()

        vm.handleIntent(
            TodoContract.Intent.ToggleDone(activeTodo("t1").copy(status = TaskStatus.DONE)),
        )

        // 오탭 정정은 기다리게 하지 않는다 — advance 전에 이미 쓰기가 나가 있다.
        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ACTIVE) }
        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    @Test
    fun completingMark_isDroppedWhenTheCommitLeavesTheActiveList() = runTest {
        // 커밋은 settle 이벤트가 아니라 SSOT Flow로 관찰한다 — id가 활성에서 빠지는 그 방출이
        // reduce의 프룬 시점이자 카드가 움직이는 시점이다.
        val committed = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeHomeTasks(any()) } returns committed
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))
        advanceUntilIdle()
        assertThat(vm.uiState.value.completingIds).containsExactly("t1")

        committed.value = listOf(activeTodo("t1").copy(status = TaskStatus.DONE))
        advanceUntilIdle()

        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    @Test
    fun toggleSubtask_isDeferredLikeAParentCard() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step("sub-1")))

        // 홈은 미완료 행만 나열해, 유예가 없으면 행이 손가락 아래에서 사라진다.
        assertThat(vm.uiState.value.completingIds).containsExactly("sub-1")
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS - 1)
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }

        advanceUntilIdle()
        coVerify(exactly = 1) { repository.setStatus("sub-1", TaskStatus.DONE) }
    }

    @Test
    fun toggleSubtask_tappedAgainInsideTheWindow_cancelsWithoutWriting() = runTest {
        val vm = vm()
        val step = step("sub-1")

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS / 2)
        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step))

        assertThat(vm.uiState.value.completingIds).isEmpty()
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
    }

    @Test
    fun toggleSubtask_uncheckingADoneStep_isImmediate() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step("sub-1", done = true)))

        coVerify(exactly = 1) { repository.setStatus("sub-1", TaskStatus.ACTIVE) }
        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    @Test
    fun pendingSubtaskMark_survivesEmissionsUntilItsOwnCommit() = runTest {
        // 프룬 기준이 "아직 미완료"라, 무관한 Room 방출은 대기 중인 하위 마크를 지우면 안 된다 —
        // 그 행이 done으로 바뀌는 방출만 지울 수 있다.
        val step = step("sub-1")
        val parents = MutableStateFlow(listOf(activeTodo("t1")))
        val steps = MutableStateFlow(listOf(step))
        every { repository.observeHomeTasks(any()) } returns parents
        every { repository.observeSubtasks() } returns steps
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step))
        advanceUntilIdle()
        parents.value = listOf(activeTodo("t1").copy(memo = "메모"))
        advanceUntilIdle()
        assertThat(vm.uiState.value.completingIds).containsExactly("sub-1")

        steps.value = listOf(step.copy(isDone = true))
        advanceUntilIdle()

        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    // 홈은 offline-only라 서버에 사본이 없고, DB에도 상태 이력이 없다(`updated_at` 하나가 덮인다) —
    // 여기서 내보내지 않으면 "며칠 미루다 끝냈다"는 사실이 어디에도 남지 않는다.

    @Test
    fun toggleDone_committed_logsTheTransitionWithCountsTakenBeforeTheWrite() = runTest {
        every { repository.observeHomeTasks(any()) } returns
            flowOf(listOf(activeTodo("t1").copy(estimatedMinutes = 60)))
        every { repository.observeSubtasks() } returns
            flowOf(listOf(step("sub-1"), step("sub-2", done = true)))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS - 1)
        assertThat(analytics.events).isEmpty()

        advanceUntilIdle()

        val params = analytics.single("task_status_changed")
        assertThat(params["task_id"]).isEqualTo("t1")
        assertThat(params["from"]).isEqualTo("active")
        assertThat(params["to"]).isEqualTo("done")
        // 크기는 인텐트가 실어 온 값이 아니라 홈 스냅샷의 DB 원본이다(카드가 그리는 남은 시간이 아니다).
        assertThat(params["size_at_creation"]).isEqualTo(60)
        assertThat(params["subtask_count"]).isEqualTo(2)
        assertThat(params["completed_subtasks"]).isEqualTo(1)
        assertThat(params["is_split"]).isEqualTo(true)
        assertThat(params["reset_date"]).isNull() // 사용자가 직접 끝낸 것 — 하루 리셋이 아니다.
    }

    @Test
    fun toggleDone_cancelledInsideTheWindow_logsNothing() = runTest {
        val vm = vm()
        val todo = activeTodo("t1")

        vm.handleIntent(TodoContract.Intent.ToggleDone(todo))
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS / 2)
        vm.handleIntent(TodoContract.Intent.ToggleDone(todo))
        advanceUntilIdle()

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun toggleSubtask_logsAboutTheChildRowItself_notItsParent() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
        every { repository.observeSubtasks() } returns
            flowOf(listOf(step("sub-1").copy(estimatedMinutes = 15), step("sub-2")))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step("sub-1")))
        advanceUntilIdle()

        val params = analytics.single("task_status_changed")
        assertThat(params["task_id"]).isEqualTo("sub-1")
        assertThat(params["parent_id"]).isEqualTo("t1")
        assertThat(params["size_at_creation"]).isEqualTo(15)
        // 하위 행은 자기 자식이 없다 — 부모의 2를 빌려 오면 같은 컬럼이 행 종류마다 다른 뜻이 된다.
        assertThat(params["subtask_count"]).isEqualTo(0)
        assertThat(params["is_split"]).isEqualTo(false)
    }

    @Test
    fun editTodo_logsDetailViewed_flaggingWhetherTheTaskIsSplit() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
        every { repository.observeSubtasks() } returns flowOf(listOf(step("sub-1")))
        val vm = vm()

        vm.openEdit("t1")

        val params = analytics.single("task_detail_viewed")
        assertThat(params["task_id"]).isEqualTo("t1")
        assertThat(params["is_split"]).isEqualTo(true)
    }

    @Test
    fun editTodo_onATaskOutsideTheSnapshot_leavesIsSplitUnknown() = runTest {
        vm().openEdit("gone")

        assertThat(analytics.single("task_detail_viewed")["is_split"]).isNull()
    }

    @Test
    fun openFromReminder_opensTheEditSheet() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("t1"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
        assertThat(vm.uiState.value.editDraft).isNotNull()
    }

    @Test
    fun openFromReminder_onATaskThatIsGone_opensNothing() = runTest {
        every { repository.observeHomeTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("gone"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isNull()
        assertThat(analytics.ofType("task_detail_viewed")).isEmpty()
    }

    @Test
    fun openFromReminder_whileLoading_waitsForTheList() = runTest {
        val home = MutableSharedFlow<List<Todo>>(replay = 1)
        every { repository.observeHomeTasks(any()) } returns home
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.OpenFromReminder("t1"))
        advanceUntilIdle()
        assertThat(vm.uiState.value.editTargetId).isNull()

        home.emit(listOf(activeTodo("t1")))
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
    }

    private fun step(id: String, done: Boolean = false) =
        Subtask(id = id, parentId = "t1", title = "단계 $id", isDone = done)

    private fun activeTodo(id: String) = Todo(
        id = id,
        title = "할 일 $id",
        importance = Importance.LOW,
        status = TaskStatus.ACTIVE,
    )
}
