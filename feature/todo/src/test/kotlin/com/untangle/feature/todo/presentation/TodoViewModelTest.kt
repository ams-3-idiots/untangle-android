package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ChatRoute
import com.untangle.feature.todo.R
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import com.untangle.feature.todo.todo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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

/**
 * Tier 3 — [TodoViewModel]'s intent routing, driven exclusively through the public surface
 * ([TodoViewModel.handleIntent] → `uiState` / `sideEffect`; `reduce`/`dispatch` are protected, #122).
 * Only [TodoRepository] is faked: the five use cases are the real (thin) ones built over that same
 * mock, so a `coVerify` on the repository proves the whole write path. `Dispatchers.setMain(
 * UnconfinedTestDispatcher())` makes every `viewModelScope.launch` run to completion synchronously.
 *
 * Pinned behaviours (#138): the three new write intents ([TodoContract.Intent.UpdateSubtaskTitle] —
 * including the blank-title no-op — [TodoContract.Intent.DeleteSubtask] and
 * [TodoContract.Intent.RestoreTodo]) and the undoable archive notice
 * ([TodoContract.SideEffect.ShowUndoMessage] carrying the reverse intent the Route fires back).
 *
 * (#147) the deferred completion: the hold window, the second-tap cancel, the immediate un-check,
 * and the fact that the pending mark is cleared by the SSOT emission rather than by a timer.
 *
 * (#148) 오늘 0개일 때의 챗 자동 오픈도 여기서 고정한다 — 빈 홈에서 인자 없는 `ChatRoute()` 한 번,
 * 두 번째 요청·다른 ViewModel 인스턴스에서는 무발화([ChatAutoOpenGate]), 로딩 중·비어 있지 않을
 * 때는 무발화하되 **게이트를 태우지 않는다**. "지금 띄워도 되는 상황인가"는 호스트 신호라
 * (`TodoRoute(autoOpenChatEnabled)`) 그 경우엔 인텐트 자체가 오지 않으며, 여기 범위 밖이다.
 */
class TodoViewModelTest {

    private val repository: TodoRepository = mockk(relaxUnitFun = true)
    private val analytics = RecordingAnalyticsHelper()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // The home aggregate is not under test here: three empty streams still let the combine
        // emit once (isLoading -> false) without any fixture noise. 부모 스트림 2종은 #141에서
        // 논리적 날짜(`planned_for`) 인자를 받게 됐는데, 여기서는 어느 날짜로 조회하든 결과가
        // 같아야 하므로 `any()`로 열어 둔다.
        every { repository.observeActiveTasks(any()) } returns flowOf(emptyList())
        every { repository.observeDoneTasks(any()) } returns flowOf(emptyList())
        every { repository.observeSubtasks() } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * [gate]를 인자로 받는 이유: 챗 자동 오픈은 **프로세스당 1회**라 그 규칙을 검증하려면 여러
     * ViewModel 인스턴스가 하나의 게이트를 공유하는 상황(홈 엔트리 재생성)을 만들 수 있어야 한다.
     * 기본값은 매번 새 게이트라 다른 테스트끼리는 서로 영향을 주지 않는다.
     */
    private fun vm(gate: ChatAutoOpenGate = ChatAutoOpenGate()) = TodoViewModel(
        observeHomeTodos = ObserveHomeTodosUseCase(repository),
        addTodo = AddTodoUseCase(repository),
        addSubtask = AddSubtaskUseCase(repository),
        toggleTodo = ToggleTodoUseCase(repository),
        updateTodo = UpdateTodoUseCase(repository),
        repository = repository,
        chatAutoOpenGate = gate,
        analytics = analytics,
    )

    /** Opens the edit sheet on [id] so intents that read `editTargetId` have a target. */
    private fun TodoViewModel.openEdit(id: String) = handleIntent(TodoContract.Intent.EditTodo(id))

    // ---- 하위작업 인라인 제목 편집 (#138) ------------------------------------------------------

    @Test
    fun updateSubtaskTitle_trims_andWritesThroughTheNarrowSeam() = runTest {
        vm().handleIntent(TodoContract.Intent.UpdateSubtaskTitle(id = "sub-1", title = "  1단계 다시  "))

        coVerify(exactly = 1) { repository.updateTitle("sub-1", "1단계 다시") }
        // The narrow seam only — never the wider detail update.
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun updateSubtaskTitle_blankTitle_isIgnored() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.UpdateSubtaskTitle(id = "sub-1", title = "   "))
        vm.handleIntent(TodoContract.Intent.UpdateSubtaskTitle(id = "sub-1", title = ""))

        // A row keeps its last real name while the field is cleared mid-edit.
        coVerify(exactly = 0) { repository.updateTitle(any(), any()) }
    }

    // ---- 하위 행 삭제 (#138) --------------------------------------------------------------------

    @Test
    fun deleteSubtask_softDeletesThatRowOnly() = runTest {
        vm().handleIntent(TodoContract.Intent.DeleteSubtask("sub-1"))

        // No confirmation gate for a subtask (#138) — straight to the soft delete.
        coVerify(exactly = 1) { repository.delete("sub-1") }
    }

    // ---- 보관 실행취소 (#138) -------------------------------------------------------------------

    @Test
    fun restoreTodo_goesThroughTheRestoreSeam_soTheTaskLandsOnToday() = runTest {
        vm().handleIntent(TodoContract.Intent.RestoreTodo("t1"))

        // 상태만 뒤집으면 배정일이 지난 날짜에 묶여 홈(오늘 정확 일치)에도 보관함(더 이상 archived
        // 아님)에도 없는 미아가 된다 — 실행취소 스낵바가 새벽 4시 경계를 걸치면 실제로 갈린다.
        coVerify(exactly = 1) { repository.restore("t1") }
        coVerify(exactly = 0) { repository.setStatus("t1", TaskStatus.ACTIVE) }
    }

    @Test
    fun archiveFromEdit_archivesTarget_closesSheet_andEmitsUndoNotice() = runTest {
        val vm = vm()
        vm.openEdit("t1")

        vm.handleIntent(TodoContract.Intent.ArchiveFromEdit)

        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ARCHIVED) }
        assertThat(vm.uiState.value.editTargetId).isNull()
        vm.sideEffect.test {
            val effect = awaitItem()
            assertThat(effect).isInstanceOf(TodoContract.SideEffect.ShowUndoMessage::class.java)
            val undoNotice = effect as TodoContract.SideEffect.ShowUndoMessage
            // 문구는 리소스 참조로만 실려 나간다(#229) — 라이브러리 유닛 테스트에서는 모든
            // `R.string.*`이 `0`이라 "어느 문구인가"까지는 여기서 고정되지 않는다. 이 단언이
            // 지키는 것은 ViewModel이 문장을 직접 만들어(`UiText.Raw`) 보내지 않는다는 사실이다.
            assertThat(undoNotice.message).isEqualTo(uiText(R.string.todo_snackbar_archived))
            // The notice carries its own reverse operation, targeting the archived todo.
            assertThat(undoNotice.undo).isEqualTo(TodoContract.Intent.RestoreTodo("t1"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun archiveUndoIntent_firedBackByTheRoute_restoresTheSameTask() = runTest {
        val vm = vm()
        vm.openEdit("t1")
        vm.handleIntent(TodoContract.Intent.ArchiveFromEdit)

        // Exactly what TodoRoute does when the snackbar's "실행취소" is tapped.
        val undo = (vm.sideEffect.first() as TodoContract.SideEffect.ShowUndoMessage).undo
        vm.handleIntent(undo)

        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ARCHIVED) }
        coVerify(exactly = 1) { repository.restore("t1") }
    }

    @Test
    fun archiveFromEdit_withNoOpenSheet_doesNothing() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ArchiveFromEdit)

        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
        vm.sideEffect.test { expectNoEvents() }
    }

    // ---- 편집 시트 열림 플래그 --------------------------------------------------------------------
    //
    // 파생 `editTarget`은 대상이 목록에 없으면 null이라, id만 남으면 화면에 없는 시트가 "열린 채"로
    // 래치된다 — 홈이 다시 컴포즈되는 순간(다른 목적지에서 뒤로가기) 그 시트가 되살아난다.

    @Test
    fun editTarget_thatLeavesTheHomeList_isDropped_soTheSheetCannotComeBack() = runTest {
        val active = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeActiveTasks(any()) } returns active
        val vm = vm()
        vm.openEdit("t1")
        assertThat(vm.uiState.value.editTarget).isNotNull()

        active.value = emptyList() // 보관/삭제로 홈에서 빠진다.
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isNull()
    }

    @Test
    fun editTarget_movedToDone_keepsTheSheetOpen() = runTest {
        // 프룬 범위는 파생 `editTarget`과 같은 활성 ∪ 완료다 — 지연 커밋 마크처럼 "미완료"로 좁히면
        // 시트 안에서 완료된 할 일이 시트를 스스로 닫는다. (두 스트림이 각각 방출하므로 행이 어느
        // 한쪽에는 늘 있도록 done을 먼저 채운다 — 둘 다 없는 방출에서는 시트도 이미 화면에 없다.)
        val active = MutableStateFlow(listOf(activeTodo("t1")))
        val done = MutableStateFlow(emptyList<Todo>())
        every { repository.observeActiveTasks(any()) } returns active
        every { repository.observeDoneTasks(any()) } returns done
        val vm = vm()
        vm.openEdit("t1")

        done.value = listOf(activeTodo("t1").copy(status = TaskStatus.DONE))
        active.value = emptyList()
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
        assertThat(vm.uiState.value.editTarget).isNotNull()
    }

    @Test
    fun editTodo_openedForAListedCard_isNotUndoneByTheNextEmission() = runTest {
        // 시트를 여는 유일한 경로가 **목록에 있는 카드 탭**이라는 것이 프룬의 안전 근거다 — 대상이
        // 이미 방출 안에 있으므로 방금 연 시트가 닫힐 수 없다. 여는 쪽이 방출보다 앞서게 되면
        // (insert 직후 그 항목의 시트로 직행하는 경로 등) 이 계약이 깨지므로 함께 고정한다.
        val active = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeActiveTasks(any()) } returns active
        val vm = vm()

        vm.openEdit("t1")
        active.value = listOf(activeTodo("t1").copy(memo = "메모")) // 무관한 재방출
        advanceUntilIdle()

        assertThat(vm.uiState.value.editTargetId).isEqualTo("t1")
    }

    // ---- 우선순위 없는 add / update 경로 (#138) --------------------------------------------------

    @Test
    fun submitNewTodo_closesSheet_andInsertsWithoutAnImportanceArgument() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "new-id"
        val vm = vm()
        vm.handleIntent(TodoContract.Intent.OpenAddSheet)

        vm.handleIntent(
            TodoContract.Intent.SubmitNewTodo(title = "우유 사기", estimatedMinutes = 25, memo = "메모"),
        )

        assertThat(vm.uiState.value.isAddSheetOpen).isFalse()
        coVerify(exactly = 1) {
            repository.add(title = "우유 사기", estimatedMinutes = 25, parentId = null, memo = "메모")
        }
    }

    @Test
    fun updateDetails_persistsTitleMemoEstimate_leavingImportanceAlone() = runTest {
        vm().handleIntent(
            TodoContract.Intent.UpdateDetails(
                id = "t1",
                title = "새 제목",
                memo = "메모",
                estimatedMinutes = 30,
            ),
        )

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = "메모", estimatedMinutes = 30)
        }
    }

    // ---- 오늘 0개면 챗 자동 오픈 (#148) ---------------------------------------------------------

    @Test
    fun considerAutoOpenChat_onEmptyHome_opensAChatWithNoArguments() = runTest {
        // setUp의 빈 스트림 3종 = 첫 방출 완료 + 오늘 0개.
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        vm.sideEffect.test {
            // 인자 없는 ChatRoute — 어떤 플로우로 시작할지는 chat이 스스로 판정한다(startMode 미지정).
            assertThat(awaitItem())
                .isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute()))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun considerAutoOpenChat_firesOnlyOnce_evenIfAskedAgain() = runTest {
        val vm = vm()

        // 호스트는 홈 상태가 바뀔 때마다 다시 물어본다 — 게이트가 두 번째부터를 흡수해야 한다.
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
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(todo(id = "a1")))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        vm.sideEffect.test { expectNoEvents() }
    }

    @Test
    fun considerAutoOpenChat_whileStillLoading_doesNothing_andKeepsTheGateUnused() = runTest {
        // 스트림 하나가 아직 방출하지 않으면 combine도 방출하지 않는다 = 첫 Room 방출 전(isLoading).
        // 로딩 중의 빈 목록은 "오늘 0개"가 아니라 "아직 모른다"라 띄우면 안 된다.
        every { repository.observeSubtasks() } returns emptyFlow()
        val gate = ChatAutoOpenGate()
        val loading = vm(gate)

        loading.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        assertThat(loading.uiState.value.isLoading).isTrue()
        loading.sideEffect.test { expectNoEvents() }

        // 핵심: 실패한 시도가 게이트를 태우지 않아야 방출이 도착한 뒤에 띄울 수 있다.
        every { repository.observeSubtasks() } returns flowOf(emptyList())
        val loaded = vm(gate)
        loaded.handleIntent(TodoContract.Intent.ConsiderAutoOpenChat)

        loaded.sideEffect.test {
            assertThat(awaitItem()).isEqualTo(TodoContract.SideEffect.Navigate(ChatRoute()))
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ---- 완료 지연 커밋 (#147) ------------------------------------------------------------------
    //
    // The point of the hold window is that the write does NOT happen yet: the card must stay in
    // `active` and render checked in place, so that the Room emission is what visibly moves it.

    @Test
    fun toggleDone_marksTheCardCompleting_andDefersTheWrite() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))

        // Immediately: checked on screen…
        assertThat(vm.uiState.value.completingIds).containsExactly("t1")
        // …but nothing written yet, right up to the last moment of the window.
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

        // Un-marked at once, and the deferred write never lands — no rollback needed because
        // nothing was ever persisted.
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

        // Correcting a mis-tap must not wait — the write is already in flight before any advance.
        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ACTIVE) }
        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    @Test
    fun completingMark_isDroppedWhenTheCommitLeavesTheActiveList() = runTest {
        // The commit is observed through the SSOT Flow, not through a settle event: once the id
        // stops being active, reduce prunes it (that emission is what moves the card).
        val committed = MutableStateFlow(listOf(activeTodo("t1")))
        every { repository.observeActiveTasks(any()) } returns committed
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))
        advanceUntilIdle()
        assertThat(vm.uiState.value.completingIds).containsExactly("t1")

        committed.value = emptyList() // Room re-emits with the todo now done.
        advanceUntilIdle()

        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    @Test
    fun toggleSubtask_isDeferredLikeAParentCard() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step("sub-1")))

        // Home only lists 미완료 rows, so without the hold the row would vanish under the finger.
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
        // The prune keys off "still incomplete", so an unrelated Room emission must not clear a
        // pending subtask — only the emission where that row turns done may.
        val step = step("sub-1")
        val parents = MutableStateFlow(listOf(activeTodo("t1")))
        val steps = MutableStateFlow(listOf(step))
        every { repository.observeActiveTasks(any()) } returns parents
        every { repository.observeSubtasks() } returns steps
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleSubtask(step))
        advanceUntilIdle()
        // An unrelated re-emission (e.g. the parent's memo changed) leaves the mark alone.
        parents.value = listOf(activeTodo("t1").copy(memo = "메모"))
        advanceUntilIdle()
        assertThat(vm.uiState.value.completingIds).containsExactly("sub-1")

        steps.value = listOf(step.copy(isDone = true)) // the commit lands
        advanceUntilIdle()

        assertThat(vm.uiState.value.completingIds).isEmpty()
    }

    // ---- 상태 전이·상세 조회 계측 (#191) ---------------------------------------------------------
    //
    // 홈은 offline-only(#92)라 서버에 사본이 없고, DB에도 상태 이력이 없다(`updated_at` 하나가
    // 덮인다) — 여기서 내보내지 않으면 "며칠 미루다 끝냈다"는 사실이 어디에도 남지 않는다.

    @Test
    fun toggleDone_committed_logsTheTransitionWithCountsTakenBeforeTheWrite() = runTest {
        every { repository.observeActiveTasks(any()) } returns
            flowOf(listOf(activeTodo("t1").copy(estimatedMinutes = 60)))
        every { repository.observeSubtasks() } returns
            flowOf(listOf(step("sub-1"), step("sub-2", done = true)))
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ToggleDone(activeTodo("t1")))
        // 유예 창이 끝나기 전에는 쓰기도 이벤트도 없다.
        advanceTimeBy(TodoViewModel.COMPLETION_HOLD_MS - 1)
        assertThat(analytics.events).isEmpty()

        advanceUntilIdle()

        val params = analytics.single("task_status_changed")
        assertThat(params["task_id"]).isEqualTo("t1")
        assertThat(params["from"]).isEqualTo("active")
        assertThat(params["to"]).isEqualTo("done")
        // 크기는 인텐트가 실어 온 값이 아니라 홈 스냅샷의 DB 원본이다(남은 시간 #189이 아니다).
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

        // 취소된 완료는 일어나지 않은 일이다 — 쓰기가 없으므로 이벤트도 없어야 한다.
        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun toggleSubtask_logsAboutTheChildRowItself_notItsParent() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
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
    fun restoreTodo_logsArchivedToActive_leavingUnknownFactsOut() = runTest {
        // 방금 보관한 행이라 홈 스냅샷 밖이다.
        vm().handleIntent(TodoContract.Intent.RestoreTodo("t1"))

        val params = analytics.single("task_status_changed")
        assertThat(params["from"]).isEqualTo("archived")
        assertThat(params["to"]).isEqualTo("active")
        // 모르는 값은 0이 아니라 미기재 — 0이면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
        assertThat(params["subtask_count"]).isNull()
        assertThat(params["is_split"]).isNull()
    }

    @Test
    fun archiveFromEdit_logsTheActualCurrentStatusAsFrom() = runTest {
        // 시트는 활성 카드에서만 열리지만 안에서 체크될 수 있다 — 스냅샷의 실제 상태가 이겨야 한다.
        every { repository.observeActiveTasks(any()) } returns flowOf(emptyList())
        every { repository.observeDoneTasks(any()) } returns
            flowOf(listOf(activeTodo("t1").copy(status = TaskStatus.DONE)))
        val vm = vm()
        vm.openEdit("t1")

        vm.handleIntent(TodoContract.Intent.ArchiveFromEdit)

        val params = analytics.single("task_status_changed")
        assertThat(params["from"]).isEqualTo("done")
        assertThat(params["to"]).isEqualTo("archived")
    }

    @Test
    fun editTodo_logsDetailViewed_flaggingWhetherTheTaskIsSplit() = runTest {
        every { repository.observeActiveTasks(any()) } returns flowOf(listOf(activeTodo("t1")))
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

    /** A child row under `t1` — only id/isDone matter to the completion path. */
    private fun step(id: String, done: Boolean = false) =
        Subtask(id = id, parentId = "t1", title = "단계 $id", isDone = done)

    /** A minimal ACTIVE parent — only id/status matter to the completion path. */
    private fun activeTodo(id: String) = Todo(
        id = id,
        title = "할 일 $id",
        importance = Importance.LOW,
        status = TaskStatus.ACTIVE,
    )
}
