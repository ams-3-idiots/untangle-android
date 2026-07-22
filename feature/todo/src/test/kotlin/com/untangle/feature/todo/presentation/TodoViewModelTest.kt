package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.navigation.ChatRoute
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
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * (#148) 오늘 0개일 때의 챗 자동 오픈도 여기서 고정한다 — 빈 홈에서 인자 없는 `ChatRoute()` 한 번,
 * 두 번째 요청·다른 ViewModel 인스턴스에서는 무발화([ChatAutoOpenGate]), 로딩 중·비어 있지 않을
 * 때는 무발화하되 **게이트를 태우지 않는다**. "지금 띄워도 되는 상황인가"는 호스트 신호라
 * (`TodoRoute(autoOpenChatEnabled)`) 그 경우엔 인텐트 자체가 오지 않으며, 여기 범위 밖이다.
 */
class TodoViewModelTest {

    private val repository: TodoRepository = mockk(relaxUnitFun = true)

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
    fun restoreTodo_putsTheTaskBackToActive() = runTest {
        vm().handleIntent(TodoContract.Intent.RestoreTodo("t1"))

        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ACTIVE) }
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
            assertThat(undoNotice.message).isEqualTo("보관함으로 옮겼어요")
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
        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.ACTIVE) }
    }

    @Test
    fun archiveFromEdit_withNoOpenSheet_doesNothing() = runTest {
        val vm = vm()

        vm.handleIntent(TodoContract.Intent.ArchiveFromEdit)

        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
        vm.sideEffect.test { expectNoEvents() }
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
}
