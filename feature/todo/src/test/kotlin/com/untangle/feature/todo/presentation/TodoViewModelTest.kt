package com.untangle.feature.todo.presentation

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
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

    private fun vm() = TodoViewModel(
        observeHomeTodos = ObserveHomeTodosUseCase(repository),
        addTodo = AddTodoUseCase(repository),
        addSubtask = AddSubtaskUseCase(repository),
        toggleTodo = ToggleTodoUseCase(repository),
        updateTodo = UpdateTodoUseCase(repository),
        repository = repository,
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
}
